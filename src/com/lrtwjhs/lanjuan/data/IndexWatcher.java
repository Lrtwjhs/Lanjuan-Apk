package com.lrtwjhs.lanjuan.data;

import android.content.Context;
import android.os.FileObserver;
import android.os.Handler;
import android.os.HandlerThread;

import com.lrtwjhs.lanjuan.core.WatchBudget;
import com.lrtwjhs.lanjuan.core.WatchOps;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 索引实时监听器（索引升级第一期，2026-10-31 定案）。
 *
 * <p>Linux inotify 的硬约束：非递归、每目录一个 watch、每进程约 8192 个上限、事件队列会溢出。
 * 所以本类只监听<b>浅层热目录</b>——各存储根、根的一级子目录（跳过 Android/data 等私有目录），
 * 以及运行期间新出现的一级目录；深层目录仍靠启动校准与手动重扫兜底。watch 总数设上限护栏，
 * 超出不再扩展，宁可漏事件也不拖垮进程。
 *
 * <p>事件处理三条纪律（业界共识）：观察者必须被强引用（局部变量会被回收导致静默失效）；
 * {@code onEvent} 里只入队不做任何 I/O；批次在后台线程折叠成增量操作（{@link WatchOps}）
 * 后一次性应用并落盘。App 自己的操作也会触发事件，但操作全部幂等，重复应用无副作用。
 * 进程重启后的漏事件由启动校准（ensureReady 快照时效）天然对账，这里不额外处理。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
final class IndexWatcher {

    /** watch 总数护栏：一级目录集合撑不到几百个，超限说明目录结构异常，停止扩展 */
    private static final int MAX_WATCHES = 512;
    /** 批次防抖：事件风暴（解压、批量下载）合并成一次索引更新 */
    private static final long DEBOUNCE_MS = 500;

    /** 折叠后的增量操作落地者（IndexStore 实现） */
    interface Host {
        void applyWatchOps(List<WatchOps.Op> ops);
    }

    private final Host host;
    private final Map<String, Observer> watches = new LinkedHashMap<>();
    /** 预算账本：基础集常驻、浏览集 LRU，真正决定 512 个 watch 给谁 */
    private final WatchBudget budget = new WatchBudget(MAX_WATCHES);
    private HandlerThread thread;
    private Handler handler;
    private final List<WatchOps.Ev> pending = new ArrayList<>();
    private boolean started;

    IndexWatcher(Host host) {
        this.host = host;
    }

    /** 挂载监听：各存储根本身 + 一级子目录（跳过私有与隐藏目录） */
    synchronized void start(Context context, List<StorageRoots.Root> roots) {
        ensureThread();
        for (StorageRoots.Root root : roots) {
            if (root.dir == null || !root.dir.exists()) {
                continue;
            }
            watchDir(root.dir.getAbsolutePath());
            File[] children = root.dir.listFiles();
            if (children == null) {
                continue;
            }
            for (File child : children) {
                if (child.isDirectory() && !FileIndexer.skipDirectory(child.getAbsolutePath())
                        && !child.getName().startsWith(".")) {
                    watchDir(child.getAbsolutePath());
                }
            }
        }
        started = true;
    }

    /** 重扫完成后重建监听集（目录结构可能已变化） */
    synchronized void refresh(Context context, List<StorageRoots.Root> roots) {
        stopAll();
        start(context, roots);
    }

    synchronized void stop() {
        stopAll();
        started = false;
        if (thread != null) {
            thread.quitSafely();
            thread = null;
            handler = null;
        }
    }

    private void stopAll() {
        for (Observer observer : watches.values()) {
            observer.stopWatching();
        }
        watches.clear();
        budget.clear();
        synchronized (pending) {
            pending.clear();
        }
    }

    private void ensureThread() {
        if (thread != null) {
            return;
        }
        thread = new HandlerThread("lanjuan-index-watcher");
        thread.start();
        handler = new Handler(thread.getLooper());
    }

    private synchronized void watchDir(String path) {
        if (watches.containsKey(path)) {
            budget.pin(path);
            return;
        }
        if (watches.size() >= MAX_WATCHES) {
            return;
        }
        watch(path, true);
    }

    /**
     * 浏览目录补挂：只挂该目录本身，超预算时淘汰最久未浏览的一项。
     *
     * <p>只挂当前目录即可——inotify 监听一个目录能收到其直接子项的增删改名，
     * 而文件页显示的正是这些直接子项。挂子目录覆盖更深，但预算成倍消耗、
     * 且那些变化有启动校准与三天兜底，不划算。
     */
    synchronized void watchBrowse(String path) {
        if (path == null || path.isEmpty() || budget.isPinned(path)) {
            return;
        }
        if (watches.containsKey(path)) {
            budget.touchBrowse(path);   // 已挂：只刷新 LRU 位置
            return;
        }
        String victim = budget.touchBrowse(path);
        if (victim == null && !budget.isWatched(path)) {
            return;                      // 预算被基础集占满，放弃挂载
        }
        if (victim != null) {
            unwatchDir(victim);
        }
        watch(path, false);
    }

    /** 真正挂上；pin 表示是否记入常驻基础集。失败时回滚预算账本，避免「记了却没挂」越攒越满 */
    private void watch(String path, boolean pin) {
        try {
            Observer observer = new Observer(path);
            observer.startWatching();
            watches.put(path, observer);
            if (pin) {
                budget.pin(path);
            }
        } catch (Exception ignored) {
            // 单个目录挂不上（权限/竞态）不影响其余监听
            budget.forget(path);
        }
    }

    private synchronized void unwatchDir(String path) {
        Observer observer = watches.remove(path);
        if (observer != null) {
            observer.stopWatching();
        }
        budget.forget(path);
    }

    private void enqueue(int type, String parent, String name) {
        synchronized (pending) {
            pending.add(new WatchOps.Ev(type, parent + "/" + name, false));
        }
        // 防抖：清掉排队的旧 flush，让连续事件合并成一批
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(new Runnable() {
            @Override
            public void run() {
                flush();
            }
        }, DEBOUNCE_MS);
    }

    /** 后台线程：折叠事件 → 应用增量 → 维护 watch 集 → 落盘 */
    private void flush() {
        final List<WatchOps.Ev> batch;
        synchronized (pending) {
            if (pending.isEmpty()) {
                return;
            }
            batch = new ArrayList<>(pending);
            pending.clear();
        }
        // 补 dir 提示：仅「实体当前存在」的事件能查到；删除事件 dir 恒 false，由 removePath 级联兜住
        List<WatchOps.Ev> enriched = new ArrayList<>(batch.size());
        for (WatchOps.Ev ev : batch) {
            File file = new File(ev.path);
            boolean dir = file.exists() && file.isDirectory();
            // 目录事件要先于文件事件应用（先建父目录条目再进子条目），按目录优先稳定排序
            enriched.add(new WatchOps.Ev(ev.type, ev.path, dir));
        }
        final List<WatchOps.Op> ops = WatchOps.map(enriched);
        // 只详列前几条：解压/批量下载时一次可能上千条，全打会刷爆 logcat
        StringBuilder sb = new StringBuilder("flush events=" + batch.size() + " ops=" + ops.size());
        int shown = 0;
        for (WatchOps.Op op : ops) {
            if (shown++ >= 3) {
                sb.append(" ...");
                break;
            }
            sb.append(" [").append(op.op == WatchOps.OP_REMOVE ? "RM"
                            : op.op == WatchOps.OP_ADD ? "ADD" : "SUB")
              .append(op.dir ? " D " : " F ").append(op.path).append(']');
        }
        android.util.Log.i("LanjuanIndex", sb.toString());
        // 目录增删同步维护 watch 集：新目录补挂、被删目录摘除
        for (WatchOps.Op op : ops) {
            if (op.dir) {
                if (op.op == WatchOps.OP_ADD || op.op == WatchOps.OP_ADD_SUBTREE) {
                    watchDir(op.path);
                } else if (op.op == WatchOps.OP_REMOVE) {
                    unwatchDir(op.path);
                }
            }
        }
        host.applyWatchOps(ops);
    }

    private class Observer extends FileObserver {
        private final String parent;

        Observer(String parent) {
            super(parent, FileObserver.CREATE | FileObserver.DELETE
                    | FileObserver.MOVED_FROM | FileObserver.MOVED_TO
                    | FileObserver.CLOSE_WRITE | FileObserver.DELETE_SELF);
            this.parent = parent;
        }

        @Override
        public void onEvent(int event, String path) {
            if (path == null || path.isEmpty()) {
                // DELETE_SELF / MOVE_SELF：监听目录本身没了
                if ((event & FileObserver.DELETE_SELF) != 0
                        || (event & FileObserver.MOVE_SELF) != 0) {
                    unwatchDir(parent);
                    enqueue(WatchOps.EV_DELETE, new File(parent).getParent(), new File(parent).getName());
                }
                return;
            }
            int type;
            if ((event & FileObserver.CREATE) != 0) {
                type = WatchOps.EV_CREATE;
            } else if ((event & FileObserver.DELETE) != 0) {
                type = WatchOps.EV_DELETE;
            } else if ((event & FileObserver.MOVED_FROM) != 0) {
                type = WatchOps.EV_MOVED_FROM;
            } else if ((event & FileObserver.MOVED_TO) != 0) {
                type = WatchOps.EV_MOVED_TO;
            } else if ((event & FileObserver.CLOSE_WRITE) != 0) {
                type = WatchOps.EV_CLOSE_WRITE;
            } else {
                return;
            }
            enqueue(type, parent, path);
        }
    }
}
