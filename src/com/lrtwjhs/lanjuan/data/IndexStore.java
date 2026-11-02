package com.lrtwjhs.lanjuan.data;

import android.os.Handler;
import android.os.Looper;

import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.IndexBatch;
import com.lrtwjhs.lanjuan.core.WatchOps;
import com.lrtwjhs.lanjuan.core.FileFilterSpec;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.SearchEngine;
import com.lrtwjhs.lanjuan.core.SearchHit;
import com.lrtwjhs.lanjuan.core.SearchQuery;
import com.lrtwjhs.lanjuan.core.SearchToken;
import com.lrtwjhs.lanjuan.core.SortSpec;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 索引仓：负责快照的载入/落盘、检索入口与分类统计。
 * 单例，所有对外方法均可在主线程调用，耗时工作自行转到后台。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class IndexStore implements IndexWatcher.Host {

    public interface Callback {
        void onReady();

        void onProgress(int scanned, String currentDir);
    }

    private static final long SNAPSHOT_TTL_MS = 6L * 60 * 60 * 1000;
    private static final String SNAPSHOT_NAME = "file-index.bin";
    /**
     * 低于这个条目数的快照视为可疑：正常手机全盘索引远不止这些，
     * 出现这种数量多半是历史版本把阶段一的部分结果落了盘。读到即后台静默重扫。
     */
    private static final int SUSPICIOUS_SNAPSHOT = 100;
    /**
     * 结果骤减保护的启用门槛：旧索引至少这么多条时才怀疑「扫少了」。
     * 小索引可能真的是用户删了大量文件，不该反复重扫。
     */
    private static final int SHRINK_GUARD_MIN = 500;
    /**
     * 单批最多对多少个目录做目录级复核。超过就不做「半份复核」，改挂一次重扫收敛——
     * 一次解压五万个文件会涉及成百上千个目录，逐个 listFiles 会把监听线程拖住。
     */
    private static final int MAX_RECONCILE_DIRS = 200;
    /** 单棵子树补录的目录数上限，超了同样不硬吃，交给重扫 */
    private static final int MAX_SUBTREE_DIRS = 2000;

    /**
     * 检索侧的存活校验：索引里可能残留已删条目——常驻监听只到深度 2，更深的目录被外部
     * 删除时收不到事件；重扫窗口内的事件还可能被 {@code refresh()} 丢掉。
     * 出结果前对命中的候选逐条 stat 一次，判死的摘掉，脏数据留在索引里等重扫收敛。
     *
     * <p>为什么不在 {@link #statistics()} 里也这么做：统计是<b>全库</b>遍历且跑在主线程上，
     * 几万条逐条 stat 会把首屏拖住；而统计只出数字、不出路径，残留一两条的偏差由重扫收敛，
     * 不值得为它付全库 stat 的代价。
     */
    private static final SearchEngine.Live LIVE = new SearchEngine.Live() {
        @Override
        public boolean alive(FileEntry entry) {
            return new File(entry.path).exists();
        }
    };

    private static volatile IndexStore instance;
    private static volatile android.content.Context appContext;

    private final File snapshotFile;
    private final File snapshotTemp;
    private final File snapshotBackup;
    private final Object saveLock = new Object();
    private final Object callbackLock = new Object();
    private final List<Callback> waiting = new ArrayList<>();
    private final FileIndexer indexer = new FileIndexer();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile List<FileEntry> entries = Collections.emptyList();
    private volatile long snapshotSavedAt = 0;
    private volatile boolean ready = false;
    /** 上次扫描是否因条目上限而截断：结果可用但不完整，界面据此提示 */
    private volatile boolean truncated = false;
    /**
     * 当前内存索引是否只是「阶段一热门目录」的部分结果。
     *
     * <p>为什么需要这个标志：{@link FileIndexer} 会先扫 Download/DCIM 等热门目录，
     * 扫完立刻回调 {@code onPartial} 让界面先能用，此时 {@code ready} 已经为真、
     * 索引里却只有那几十条。这份残缺数据一旦落盘成为快照，下次冷启动会直接读回它，
     * 用户会看到「就绪」却搜不出东西，只能手动重建索引。
     *
     * <p>因此部分结果**只服务内存与界面，绝不落盘**：磁盘上始终是上一次完整扫描的快照，
     * 进程半路被杀最多丢掉本次新增，不会把整盘索引换成残缺版本。
     */
    private volatile boolean partialIndex = false;
    /**
     * 上一次「完整扫描」的结果与条数，用作骤减判定的基准。
     *
     * <p>不能拿 {@code entries.size()} 当基准：{@code onPartial} 会先把 entries 换成
     * 阶段一那几十条，再来的 {@code onFinished} 一看「现在才 18 条」，骤减保护就失效了。
     * 基准必须是上次真正扫全时的规模。
     */
    private volatile List<FileEntry> lastComplete = Collections.emptyList();
    private volatile int lastCompleteCount = 0;
    /** 骤减保护是否已经重扫过一次：只重试一次，避免「每次骤减都重扫」的死循环 */
    private boolean shrinkRetryDone = false;
    private volatile boolean loading = false;
    /**
     * 整份替换期间的增量操作缓冲：扫描或快照装载会把 {@code entries} 整体换掉，
     * 换掉那一刻之前做的增删改全部作废。
     *
     * <p>这是真实可复现的：冷启动后索引还在后台扫描（{@code onPartial} 一到 ready 就为真，
     * 界面已经允许删除），用户这时在搜索页删掉一个位于深层目录（未被 inotify 监听的
     * {@code DCIM/Camera} 之类）的文件——{@code removeAll} 摘掉的是当时那份内存索引，
     * 而扫描结果是「删除之前」的磁盘快照，{@code onFinished} 一覆盖，被删文件就回来了：
     * 搜索得到它、分类统计还算它、点开提示「没有可打开此程序的程序」。
     * 重命名同理，会留下旧名字。
     *
     * <p>所以整份替换期间发生的操作一律记在这里，替换完成后按发生顺序重放一遍。
     * 元素结构 {@code {类型, 参数1, 参数2}}，类型见 {@code PENDING_*}。
     */
    private final List<Object[]> pendingOps = new ArrayList<>();
    /** 正在重放：此时不再往 pendingOps 里追加，否则自己写的自己记，永不收敛 */
    private boolean replaying = false;
    private static final int PENDING_REMOVE = 1;
    private static final int PENDING_RENAME = 2;
    private static final int PENDING_ADD = 3;
    /** 缓冲上限：超过说明扫描异常漫长或事件风暴，丢弃并交给重扫收敛，不让它无限吃内存 */
    private static final int MAX_PENDING = 4096;
    private volatile int scanGeneration = 0;
    private volatile boolean rescanQueued = false;
    private volatile List<FileEntry> statsSource;
    private volatile Map<FileKind, long[]> statsCache;
    /** 落盘序号：只允许较新的快照覆盖较旧的快照，均受 saveLock 保护 */
    private int saveSeq = 0;
    private int writtenSeq = 0;

    private IndexStore(File filesDir) {
        snapshotFile = new File(filesDir, SNAPSHOT_NAME);
        snapshotTemp = new File(filesDir, SNAPSHOT_NAME + ".tmp");
        snapshotBackup = new File(filesDir, SNAPSHOT_NAME + ".bak");
    }

    public static IndexStore get(android.content.Context context) {
        if (appContext == null) {
            appContext = context.getApplicationContext();
        }
        if (instance == null) {
            synchronized (IndexStore.class) {
                if (instance == null) {
                    instance = new IndexStore(context.getApplicationContext().getFilesDir());
                }
            }
        }
        return instance;
    }

    /** 索引实时监听器（第一期）：App 存活期间感知外部文件变化，增量更新内存索引 */
    private IndexWatcher watcher;
    private boolean watcherStarted;
    /** 媒体库观察者（第三期）：系统 MediaStore 变化 → 媒体目录局部对齐 */
    private MediaObserver mediaObserver;

    public boolean isReady() {
        return ready;
    }

    /** 索引是否不完整（条目数触及上限，仅收录了前 MAX_ENTRIES 项） */
    public boolean isTruncated() {
        return truncated;
    }

    public int size() {
        return entries.size();
    }

    public long sizeBytes() {
        return entries.isEmpty() ? 0 : snapshotFile.length();
    }

    public List<FileEntry> entries() {
        return entries;
    }

    /** 有可用快照先上屏，再决定是否重新扫描 */
    public void ensureReady(final android.content.Context context, final Callback callback) {
        if (ready) {
            callback.onReady();
            return;
        }
        register(callback);
        if (loading || indexer.running()) {
            return;
        }
        loading = true;
        if (hasFreshSnapshot()) {
            final int generation = scanGeneration;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    com.lrtwjhs.lanjuan.core.IndexCodec.Snapshot snapshot = loadSnapshot();
                    android.util.Log.i("LanjuanIndex", "load snapshot n="
                            + (snapshot == null ? -1 : snapshot.entries.size()));
                    if (snapshot != null && generation == scanGeneration) {
                        // 载入期间若已开始重扫，则不覆盖新结果
                        entries = snapshot.entries;
                        // 快照只由完整扫描写出（部分结果不落盘），读回即为完整索引
                        partialIndex = false;
                        snapshotSavedAt = snapshot.savedAt;
                        // 快照不记录截断标志，按条目数还原，保证冷启动后界面提示一致
                        truncated = entries.size() >= FileIndexer.MAX_ENTRIES;
                        // 快照即上一次完整扫描的成果，作为骤减判定基准
                        lastComplete = entries;
                        lastCompleteCount = entries.size();
                        ready = true;
                        loading = false;
                        ensureWatcher(context);
                        // 装载期间发生的增删改同样要在快照落地后重放（快照最多 6 小时旧）
                        replayAsync();
                        // 自愈：历史版本曾把「阶段一热门目录」的部分结果落盘成快照，
                        // 表现为几十条却显示「就绪」、搜什么都是空。这种快照先上屏不耽误
                        // 用户点击，随后静默重扫一次换成完整结果。
                        final boolean suspicious = !truncated && entries.size() < SUSPICIOUS_SNAPSHOT;
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                notifyReady();
                                if (suspicious) {
                                    startScan(context);
                                }
                            }
                        });
                        return;
                    }
                    loading = false;
                    if (ready) {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                notifyReady();
                            }
                        });
                    } else {
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                startScan(context);
                            }
                        });
                    }
                }
            }, "lanjuan-index-load").start();
        } else {
            loading = false;
            startScan(context);
        }
    }

    /** 强制全盘重扫 */
    public void rescan(final android.content.Context context, final Callback callback) {
        register(callback);
        if (indexer.running()) {
            rescanQueued = true;
            return;
        }
        startScan(context);
    }

    private void register(Callback callback) {
        if (callback == null) {
            return;
        }
        synchronized (callbackLock) {
            if (!waiting.contains(callback)) {
                waiting.add(callback);
            }
        }
    }

    /** 主线程：把所有等待者一次性唤醒，避免重复登记的回调丢失 */
    private void notifyReady() {
        if (!ready) {
            return;
        }
        List<Callback> batch;
        synchronized (callbackLock) {
            if (waiting.isEmpty()) {
                return;
            }
            batch = new ArrayList<>(waiting);
            waiting.clear();
        }
        for (Callback callback : batch) {
            callback.onReady();
        }
    }

    /** 主线程调用：启动一次扫描，结束后广播就绪并支持排队中的重扫 */
    private void startScan(final android.content.Context context) {
        if (indexer.running()) {
            rescanQueued = true;
            return;
        }
        final android.content.Context app = context.getApplicationContext();
        final int generation = ++scanGeneration;
        loading = false;
        indexer.start(app, StorageRoots.list(app), new FileIndexer.Listener() {
            @Override
            public void onProgress(int scanned, String currentDir) {
                List<Callback> batch;
                synchronized (callbackLock) {
                    batch = new ArrayList<>(waiting);
                }
                for (Callback callback : batch) {
                    callback.onProgress(scanned, currentDir);
                }
            }

            @Override
            public void onPartial(List<FileEntry> partial) {
                // 渐进式扫描：常用目录（Download/DCIM 等）先扫完，先让搜索和分类可用，
                // 不等全盘。只生效一次——之后的全量结果会整体替换它。
                if (partial == null || partial.isEmpty() || ready) {
                    return;
                }
                synchronized (this) {
                    if (ready || scanGeneration != generation) {
                        return;
                    }
                    android.util.Log.i("LanjuanIndex", "onPartial n=" + partial.size());
                    entries = new ArrayList<>(partial);
                    // 先上屏可用，但标记「不完整」：落盘路径据此拒绝把部分结果写成快照
                    partialIndex = true;
                    ready = true;
                }
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        notifyReady();
                    }
                });
            }

            @Override
            public void onFinished(boolean cancelled, boolean truncated, List<FileEntry> result, long costMillis) {
                android.util.Log.i("LanjuanIndex", "onFinished n=" + (result == null ? -1 : result.size())
                        + " baseline=" + lastCompleteCount + " live=" + entries.size()
                        + " cancelled=" + cancelled + " cost=" + costMillis);
                // 旧扫描的回调晚到时不作数，别拿过期结果覆盖新扫描
                if (scanGeneration != generation) {
                    android.util.Log.i("LanjuanIndex", "onFinished ignored: stale generation");
                    return;
                }
                if (!cancelled) {
                    // 结果骤减保护：目录读取偶发失败（系统媒体扫描、权限抖动）时 listFiles 会返回
                    // null，扫描静默少收一大截却仍以「未取消」收尾，一次就把可用索引换成残缺版。
                    // 这种数量级的缩水不可能是用户真的删了文件，保留旧索引并重扫一次。
                    final int prev = lastCompleteCount;
                    final boolean shrank = prev >= SHRINK_GUARD_MIN
                            && (result == null || result.size() < prev / 3);
                    if (shrank && !shrinkRetryDone) {
                        shrinkRetryDone = true;
                        android.util.Log.w("LanjuanIndex", "shrink guard: keep " + prev
                                + ", drop scan result " + (result == null ? -1 : result.size()));
                        // 内存可能已被 onPartial 换成残缺列表，回滚到上一次完整索引，
                        // 否则界面会一直显示那几十条
                        entries = lastComplete;
                        partialIndex = false;
                        startScan(context);
                        return;
                    }
                    shrinkRetryDone = false;
                    // 触顶截断也按完成处理：残缺索引远好过永不就绪。
                    // 若把截断当取消，ready 永远为假，搜索页会永久停在「正在索引编目」。
                    entries = result;
                    lastComplete = result;
                    lastCompleteCount = result == null ? 0 : result.size();
                    // 全盘扫描完成，索引才是完整可落盘的
                    partialIndex = false;
                    snapshotSavedAt = System.currentTimeMillis();
                    ready = true;
                    IndexStore.this.truncated = truncated;
                    persist();
                    ensureWatcher(context);
                    // 扫描期间发生的增删改必须在这个「整份替换」之后重放一遍，
                    // 否则它们会被这份「删除之前拍下的」扫描结果冲掉（详见 pendingOps 注释）
                    replayAsync();
                }
                if (rescanQueued) {
                    rescanQueued = false;
                    startScan(context);
                    return;
                }
                notifyReady();
            }
        });
    }

    public void cancelScan() {
        indexer.cancel();
    }

    public boolean scanning() {
        return indexer.running();
    }

    private boolean hasFreshSnapshot() {
        if (!snapshotFile.exists()) {
            return false;
        }
        long age = System.currentTimeMillis() - snapshotFile.lastModified();
        return age >= 0 && age <= SNAPSHOT_TTL_MS;
    }

    private com.lrtwjhs.lanjuan.core.IndexCodec.Snapshot loadSnapshot() {
        InputStream in = null;
        try {
            in = new java.io.BufferedInputStream(new java.io.FileInputStream(snapshotFile));
            return com.lrtwjhs.lanjuan.core.IndexCodec.read(in);
        } catch (Exception e) {
            return null;
        } finally {
            closeQuietly(in);
        }
    }

    /**
     * 浏览对齐触发的落盘合并窗口：连开几个目录、每个都发现差异时，只写一次整份快照。
     * 快照是整份序列化（几十万条时十几 MB），逐目录各写一次纯属浪费 flash。
     */
    private static final long SNAPSHOT_COALESCE_MS = 1000;

    /** 已有一次合并落盘排队中：后续请求直接并入，不再排新的 */
    private volatile boolean savePending;

    /**
     * 1 秒内的多次落盘请求合并成一次。
     *
     * <p>只用于浏览对齐这类「短时间连续触发」的场景；文件操作后的 {@code persist()}
     * 仍走 {@link #saveSnapshotInBackground()} 立即写，避免进程被杀时丢最新状态。
     */
    private void saveSnapshotSoon() {
        if (partialIndex) {
            return;
        }
        synchronized (saveLock) {
            if (savePending) {
                return;
            }
            savePending = true;
        }
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                synchronized (saveLock) {
                    savePending = false;
                }
                saveSnapshotInBackground();
            }
        }, SNAPSHOT_COALESCE_MS);
    }

    /** 串行落盘当前最新的内存索引，只允许较新的请求覆盖较旧的请求 */
    private void saveSnapshotInBackground() {
        // 部分结果（阶段一热门目录）绝不落盘：它看着「就绪」，实则只有几十条，
        // 一旦写成快照，下次冷启动会把它当完整索引读回，用户搜不出东西只能手动重建。
        if (partialIndex) {
            return;
        }
        final int seq;
        synchronized (saveLock) {
            seq = ++saveSeq;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                synchronized (saveLock) {
                    if (seq <= writtenSeq) {
                        return;
                    }
                    // 排队期间全盘扫描可能还没收尾，写盘前再确认一次
                    if (partialIndex) {
                        return;
                    }
                    // 落盘侧骤减保护：磁盘上已有完整快照时，不允许用「只剩零头」的内存状态覆盖它。
                    // 一旦写坏，下次冷启动读回的也是零头，用户得手动重建索引才能恢复。
                    final List<FileEntry> data = entries;
                    if (lastCompleteCount >= SHRINK_GUARD_MIN
                            && data.size() < lastCompleteCount / 3) {
                        android.util.Log.w("LanjuanIndex", "save skipped: n=" + data.size()
                                + " baseline=" + lastCompleteCount);
                        // 挡住的是「可疑」覆盖，但也可能是用户真的清掉了一大批（清空相册、
                        // 删解压目录）。磁盘上留着更旧的快照就是幽灵数据，安排一次重扫把
                        // 基准和快照都扶正；重扫后基准更新，后续落盘自然放行。
                        scheduleCorrectingRescan();
                        return;
                    }
                    if (writeSnapshot(data)) {
                        writtenSeq = seq;
                    }
                }
            }
        }, "lanjuan-index-save").start();
    }

    /** 落盘被骤减保护挡下后，延迟一次全盘重扫（同一时刻最多挂一个） */
    private volatile boolean correctingRescan;
    private void scheduleCorrectingRescan() {
        final android.content.Context ctx = appContext;
        if (ctx == null || correctingRescan) {
            return;
        }
        correctingRescan = true;
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                correctingRescan = false;
                if (!indexer.running()) {
                    android.util.Log.i("LanjuanIndex", "correcting rescan after blocked save");
                    startScan(ctx);
                }
            }
        }, 3000);
    }

    /** 先写临时文件，旧的正式快照改名为备份，成功后才删备份；失败则回滚 */
    private boolean writeSnapshot(List<FileEntry> data) {
        FileOutputStream out = null;
        android.util.Log.i("LanjuanIndex", "save snapshot n=" + (data == null ? -1 : data.size()));
        try {
            out = new FileOutputStream(snapshotTemp);
            com.lrtwjhs.lanjuan.core.IndexCodec.write(out, data);
            out.flush();
            out.close();
            out = null;
            if (snapshotBackup.exists() && !snapshotBackup.delete()) {
                return false;
            }
            if (snapshotFile.exists() && !snapshotFile.renameTo(snapshotBackup)) {
                return false;
            }
            if (!snapshotTemp.renameTo(snapshotFile)) {
                if (snapshotBackup.exists()) {
                    snapshotBackup.renameTo(snapshotFile);
                }
                return false;
            }
            snapshotBackup.delete();
            return true;
        } catch (IOException ignored) {
            // 落盘失败不影响本次会话使用内存索引
            return false;
        } finally {
            closeQuietly(out);
        }
    }

    /** 媒体类目（图片/视频/音频）条目的父目录集合，供 MediaObserver 局部对齐 */
    java.util.Set<String> mediaDirs(int limit) {
        java.util.Set<String> dirs = new java.util.LinkedHashSet<>();
        synchronized (this) {
            for (FileEntry entry : entries) {
                if (dirs.size() >= limit) {
                    break;
                }
                FileKind kind = entry.kind();
                if (kind == FileKind.IMAGE || kind == FileKind.VIDEO || kind == FileKind.AUDIO) {
                    dirs.add(entry.parentPath());
                }
            }
        }
        return dirs;
    }

    /**
     * 指定目录下（直接子级）的<b>文件</b>路径集合，供媒体目录局部对齐。
     *
     * <p>必须排除目录条目：对齐的对照侧（磁盘实况）只收集非目录子项，若这里把子目录也算进来，
     * 每个子目录都会被判成「索引有、磁盘无」而进 {@code plan.removes}，再经
     * {@link #removePath} 连整棵子树一起删掉。当被对齐的目录正好是存储根
     * （根目录下躺着视频/图片时 {@code mediaDirs} 会返回它），一次对齐就能把
     * Download/DCIM/Documents 等顶级目录连同内容清空，索引从几千条塌成几十条。
     */
    java.util.Set<String> filesUnder(String dir) {
        String prefix = dir.endsWith("/") ? dir : dir + "/";
        java.util.Set<String> paths = new java.util.HashSet<>();
        synchronized (this) {
            for (FileEntry entry : entries) {
                if (entry.directory) {
                    continue;
                }
                String path = entry.path;
                if (path.startsWith(prefix) && path.indexOf('/', prefix.length()) < 0) {
                    paths.add(path);
                }
            }
        }
        return paths;
    }

    /** 监听增量：单条目写入（幂等，已存在同路径则刷新元数据；触顶后不再新增） */
    public void addSingle(java.io.File file) {
        if (file == null) {
            return;
        }
        recordPending(PENDING_ADD, file.getAbsolutePath(), null);
        if (!ready) {
            return;
        }
        FileEntry entry = entryOf(file);
        synchronized (this) {
            List<FileEntry> updated = new ArrayList<>(entries.size() + 1);
            boolean replaced = false;
            for (FileEntry e : entries) {
                if (e.path.equals(entry.path)) {
                    updated.add(entry);
                    replaced = true;
                } else {
                    updated.add(e);
                }
            }
            if (!replaced && updated.size() < FileIndexer.MAX_ENTRIES) {
                updated.add(entry);
            }
            entries = updated;
        }
    }

    private static FileEntry entryOf(java.io.File f) {
        return new FileEntry(f.getName(), f.getAbsolutePath(), f.isDirectory(),
                Math.max(0, f.length()), f.lastModified());
    }

    /**
     * 监听器批次落地：<b>先在锁外把整批算成一份计划，再单趟原子替换</b>。
     *
     * <p>旧实现逐条调 {@link #addSingle}/{@link #removePath}，而这两个方法每次都把整张表
     * 拷一遍，N 条事件就是 O(N × 全表)——解压千文件时为 4×10⁸ 级引用搬移，秒级 CPU 加
     * GC 风暴。改由 {@link IndexBatch#apply} 一趟完成，复杂度降到 O(条目 + 操作)。
     *
     * <p><b>批次一致性</b>：批次分「计划」与「落地」两段。计划段只读磁盘与索引（listFiles /
     * stat / 子树遍历），产出一份完整的删除集合与新增列表；任何一步读不动就把这份计划整体作废，
     * 绝不留半份。落地段只有一次 {@link IndexBatch#apply} 与一次引用替换，落盘再走
     * 「临时文件 → 改名」的原子换名，因此内存与磁盘都不会出现「只改了一半」的中间态。
     * 计划作废或触及上限时退回「只按事件落地」，并挂一次延迟重扫收敛。
     */
    @Override
    public void applyWatchOps(List<WatchOps.Op> ops) {
        if (ops == null || ops.isEmpty()) {
            return;
        }
        // 收录口径必须与全盘扫描一致：隐藏目录、Android/data|obb、回收站与暂存区都不进索引。
        // 监听器只挂了存储根与一级目录，正常收不到这些路径；但口径要由数据层自己守住——
        // 一旦有人给隐藏目录补挂监听（noteBrowsing 是照单全挂的），索引就会被塞进
        // 用户根本不该在搜索结果里看到的东西，而 reconcile 那边却是按口径跳过的。
        List<WatchOps.Op> accepted = new ArrayList<>(ops.size());
        for (WatchOps.Op op : ops) {
            if (op == null || op.path == null) {
                continue;
            }
            if (AppDirs.isInternalPath(op.path)) {
                continue;
            }
            if (op.dir && excludedDir(op.path)) {
                continue;
            }
            accepted.add(op);
        }
        if (accepted.isEmpty()) {
            return;
        }
        ops = accepted;
        // 扫描/装载期间：这批事件此刻落地也会被随后的整份替换冲掉，转成待重放操作。
        // 不做目录级复核——复核读的是磁盘，此刻与扫描线程抢 IO 不划算，重放已能补齐绝大多数。
        if (!replaying && (loading || indexer.running())) {
            List<String> removes = new ArrayList<>();
            List<String> adds = new ArrayList<>();
            for (WatchOps.Op op : ops) {
                if (op == null || op.path == null) {
                    continue;
                }
                if (op.op == WatchOps.OP_REMOVE) {
                    removes.add(op.path);
                } else {
                    adds.add(op.path);
                }
            }
            if (!removes.isEmpty()) {
                recordPending(PENDING_REMOVE, removes, null);
            }
            for (String path : adds) {
                recordPending(PENDING_ADD, path, null);
            }
            return;
        }
        if (!ready) {
            return;
        }
        Set<String> removes = new HashSet<>();
        List<FileEntry> adds = new ArrayList<>();
        // 本批涉及的目录：每条操作的父目录 + 整棵进来的目录自身，用于事后目录级复核
        Set<String> touched = new LinkedHashSet<>();
        boolean needRescan = false;
        for (WatchOps.Op op : ops) {
            if (op.path == null) {
                continue;
            }
            String parent = parentOf(op.path);
            if (parent != null) {
                touched.add(parent);
            }
            if (op.op == WatchOps.OP_REMOVE) {
                removes.add(op.path);
                continue;
            }
            File file = new File(op.path);
            if (!file.exists()) {
                // 同一批里刚建又被删（解压临时文件），最终态就是不存在，交给复核确认
                touched.add(op.path);
                continue;
            }
            // 整棵目录进来（外部移动/解压文件夹）：必须整棵收进同一份计划。
            // 只补目录条目会让里面的文件全部搜不到；逐棵调 addSubtree 则会退化成
            // 「一棵一棵提交」，中途失败就留下半份子树——这里改成先算完再一起落地。
            if (op.op == WatchOps.OP_ADD_SUBTREE && isDirectory(file)) {
                touched.add(op.path);
                List<FileEntry> subtree = new ArrayList<>();
                if (!collectSubtree(file, subtree)) {
                    // 子树读不动或规模超限：整棵丢弃，本批改为靠重扫收敛，不留半棵
                    needRescan = true;
                    continue;
                }
                adds.addAll(subtree);
            } else {
                adds.add(entryOf(file));
            }
        }
        // 目录级复核：把这一批涉及目录的磁盘实况与索引直接对照，补上丢事件漏掉的文件、
        // 摘掉丢事件没删掉的条目。计划要么整份生效，要么整份作废（返回 null）。
        if (!touched.isEmpty()) {
            if (touched.size() > MAX_RECONCILE_DIRS) {
                android.util.Log.w("LanjuanIndex", "reconcile skipped: dirs=" + touched.size()
                        + " > " + MAX_RECONCILE_DIRS);
                needRescan = true;
            } else {
                ReconcilePlan plan = reconcile(touched);
                if (plan == null) {
                    needRescan = true;
                } else {
                    removes.addAll(plan.removes);
                    adds.addAll(plan.adds);
                }
            }
        }
        List<FileEntry> updated;
        synchronized (this) {
            // 单趟落地：一次遍历 + 一次引用替换，要么整批生效要么原样不动
            updated = IndexBatch.apply(entries, removes, adds, FileIndexer.MAX_ENTRIES);
            if (updated != null) {
                entries = updated;
                statsSource = null;
                statsCache = null;
            }
        }
        if (needRescan) {
            scheduleCorrectingRescan();
        }
        if (updated != null) {
            snapshotSavedAt = System.currentTimeMillis();
            saveSnapshotInBackground();
        }
    }

    /** 一次复核的成果：要摘掉的条目与要补录的条目，落地时与其他操作合并成同一批 */
    private static final class ReconcilePlan {
        final Set<String> removes;
        final List<FileEntry> adds;

        ReconcilePlan(Set<String> removes, List<FileEntry> adds) {
            this.removes = removes;
            this.adds = adds;
        }
    }

    /**
     * 对若干目录做目录级复核：磁盘直接子项 vs 索引直接子项，双侧求差。
     *
     * <p>为什么要它：文件系统事件会丢——解压千文件实测只到 932 条，搬进来的目录少收十几个。
     * 事件丢了索引就永远少那几条，只能等重扫。复核以「磁盘为准」直接对齐，成本只有几个
     * {@code listFiles}。
     *
     * <p>安全边界：只补不删目录。漏建/漏删的<b>文件</b>双向对齐；目录条目只补不删——
     * 删目录会级联整棵子树，正是索引塌陷的成因，宁可留一个孤儿目录条目等重扫清掉。
     *
     * @return 完整计划；任一目录读不动就返回 {@code null}，调用方据此整份作废
     */
    private ReconcilePlan reconcile(Set<String> dirs) {
        // 索引侧只遍历一遍，按父目录分桶（逐目录 query 会变成 O(目录数 × 全表)）。
        // entries 只做整份替换、从不原地修改，故读引用放在锁外——一次浏览对齐不该把
        // 主线程的删除/改名顶住；真正要写的仍然是下面那一小段 synchronized。
        Map<String, Set<String>> indexedFiles = new HashMap<>();
        Map<String, Set<String>> indexedDirs = new HashMap<>();
        try {
            List<FileEntry> snapshot = entries;
            if (dirs.size() == 1) {
                // 浏览单目录（最常见）：前缀 + 无中间斜杠即可判定直接子项，不必每条 substring 一次
                String dir = dirs.iterator().next();
                String prefix = dir + "/";
                for (FileEntry entry : snapshot) {
                    if (!directChildOf(entry.path, prefix)) {
                        continue;
                    }
                    bucketAdd(indexedFiles, indexedDirs, dir, entry);
                }
            } else {
                for (FileEntry entry : snapshot) {
                    String parent = parentOf(entry.path);
                    if (parent == null || !dirs.contains(parent)) {
                        continue;
                    }
                    bucketAdd(indexedFiles, indexedDirs, parent, entry);
                }
            }
            Set<String> removes = new HashSet<>();
            List<FileEntry> adds = new ArrayList<>();
            for (String dir : dirs) {
                File folder = new File(dir);
                if (!folder.exists()) {
                    // 目录本身已经没了：它自己的条目交给删除事件级联，这里不猜
                    continue;
                }
                File[] children;
                try {
                    children = folder.listFiles();
                } catch (Exception e) {
                    return null;
                }
                if (children == null) {
                    // 存在却列不出来（权限/IO 抖动）：整份复核作废，不交半份计划
                    return null;
                }
                Set<String> onDisk = new HashSet<>();
                for (File child : children) {
                    String path = child.getAbsolutePath();
                    boolean dirFlag = isDirectory(child);
                    // 收录口径必须与全盘扫描严格一致：隐藏目录与 skipDirectory 的目录都不进索引。
                    // 口径不一致会让复核把扫描器故意跳过的目录补回来，此刻无伤，但每次复核都会
                    // 累加，索引条数只涨不降，与「磁盘为准」直接矛盾。
                    if (dirFlag && (child.getName().startsWith(".")
                            || FileIndexer.skipDirectory(path))) {
                        continue;
                    }
                    if (!dirFlag) {
                        onDisk.add(path);
                    }
                    Map<String, Set<String>> bucket = dirFlag ? indexedDirs : indexedFiles;
                    Set<String> known = bucket.get(dir);
                    if (known == null || !known.contains(path)) {
                        adds.add(entryOf(child, dirFlag));
                    }
                }
                Set<String> knownFiles = indexedFiles.get(dir);
                if (knownFiles != null) {
                    for (String path : knownFiles) {
                        if (!onDisk.contains(path)) {
                            removes.add(path);
                        }
                    }
                }
            }
            return new ReconcilePlan(removes, adds);
        } catch (Throwable t) {
            android.util.Log.w("LanjuanIndex", "reconcile aborted: " + t);
            return null;
        }
    }

    /** 目录路径的父路径；根路径与无斜杠的路径返回 null */
    private static String parentOf(String path) {
        int slash = path.lastIndexOf('/');
        return slash > 0 ? path.substring(0, slash) : null;
    }

    /** 路径是否是该目录的直接子项：以 {@code dir + "/"} 开头且后面再没有斜杠（零分配） */
    private static boolean directChildOf(String path, String prefix) {
        return path.length() > prefix.length()
                && path.startsWith(prefix)
                && path.indexOf('/', prefix.length()) < 0;
    }

    private static void bucketAdd(Map<String, Set<String>> files, Map<String, Set<String>> folders,
                                  String parent, FileEntry entry) {
        Map<String, Set<String>> bucket = entry.directory ? folders : files;
        Set<String> known = bucket.get(parent);
        if (known == null) {
            known = new HashSet<>();
            bucket.put(parent, known);
        }
        known.add(entry.path);
    }

    /** 目录是否属于「扫描器故意跳过」的那一类（点开头、应用私有目录） */
    private static boolean excludedDir(String path) {
        int cut = path.lastIndexOf('/');
        String name = cut < 0 ? path : path.substring(cut + 1);
        return name.startsWith(".") || FileIndexer.skipDirectory(path);
    }

    /**
     * 把一棵目录树收成条目列表（不含锁，纯读磁盘）。
     *
     * @return false 表示某层读不动或目录数超限，调用方必须丢弃已收集的部分
     */
    private boolean collectSubtree(File root, List<FileEntry> out) {
        String rootPath = root.getAbsolutePath();
        if (root.getName().startsWith(".") || FileIndexer.skipDirectory(rootPath)) {
            return true;
        }
        out.add(entryOf(root, true));
        ArrayDeque<File> queue = new ArrayDeque<>();
        queue.add(root);
        int dirs = 0;
        while (!queue.isEmpty()) {
            File dir = queue.poll();
            File[] children;
            try {
                children = dir.listFiles();
            } catch (Exception e) {
                return false;
            }
            if (children == null) {
                return false;
            }
            for (File child : children) {
                boolean dirFlag = isDirectory(child);
                if (dirFlag && (child.getName().startsWith(".")
                        || FileIndexer.skipDirectory(child.getAbsolutePath()))) {
                    continue;
                }
                out.add(entryOf(child, dirFlag));
                if (dirFlag) {
                    queue.add(child);
                }
            }
            if (++dirs > MAX_SUBTREE_DIRS) {
                return false;
            }
        }
        return true;
    }

    /** 启动/重建实时监听（快照装载或重扫完成后调用） */
    private void ensureWatcher(android.content.Context context) {
        if (watcher == null) {
            watcher = new IndexWatcher(this);
        }
        List<StorageRoots.Root> roots = StorageRoots.list(context);
        if (!watcherStarted) {
            watcher.start(context, roots);
            watcherStarted = true;
        } else {
            watcher.refresh(context, roots);
        }
        if (mediaObserver == null) {
            mediaObserver = new MediaObserver(this);
        }
        mediaObserver.start(context);
    }

    static android.content.Context appContext() {
        return appContext;
    }

    /** 浏览到某目录时补挂监听并做一次目录级对齐：只挂该目录本身，其直接子项增删即时进索引 */
    public void noteBrowsing(String dirPath) {
        IndexWatcher current = watcher;
        if (current != null) {
            current.browsing(dirPath);
        }
    }

    /**
     * 目录级对齐：把该目录的磁盘直接子项与索引直接子项求差，补缺、清死链。
     *
     * <p>跑在监听线程上（由 {@link IndexWatcher#browsing(String)} 投递），
     * 复用 {@link #reconcile} 的「只补不删目录」安全口径，落地仍走单趟原子替换。
     */
    @Override
    public void reconcileBrowsing(String dirPath) {
        if (!ready || dirPath == null) {
            return;
        }
        if (AppDirs.isInternalPath(dirPath) || excludedDir(dirPath)) {
            return;
        }
        if (loading || indexer.running()) {
            return;
        }
        ReconcilePlan plan = reconcile(Collections.singleton(dirPath));
        if (plan == null || (plan.removes.isEmpty() && plan.adds.isEmpty())) {
            return;
        }
        List<FileEntry> updated;
        synchronized (this) {
            updated = IndexBatch.apply(entries, plan.removes, plan.adds, FileIndexer.MAX_ENTRIES);
            if (updated != null) {
                entries = updated;
                statsSource = null;
                statsCache = null;
            }
        }
        if (updated != null) {
            snapshotSavedAt = System.currentTimeMillis();
            // 浏览是高频动作：1 秒内的多个目录对齐合并成一次整份写盘
            saveSnapshotSoon();
        }
    }

    /** 进程退出：摘除全部 watch、注销媒体观察者并停线程 */
    public void stopWatcher() {
        if (watcher != null) {
            watcher.stop();
            watcherStarted = false;
        }
        if (mediaObserver != null) {
            mediaObserver.stop();
        }
    }

    /** 文件操作后立即把内存索引落盘，避免重启后仍读到旧快照 */
    public void persist() {
        if (!ready) {
            return;
        }
        snapshotSavedAt = System.currentTimeMillis();
        saveSnapshotInBackground();
    }

    // ---------------- 检索与统计 ----------------

    public List<SearchHit> search(SearchQuery query, FileFilterSpec filter, SortSpec sort,
                                  boolean relevanceFirst, int limit) {
        return SearchEngine.search(entries, query, filter, sort, relevanceFirst, limit,
                null, null, null, LIVE);
    }

    /** 流式检索：sink 在执行线程上回调磁盘序快照，最终返回值仍是排序限量后的全量结果 */
    public List<SearchHit> search(SearchQuery query, FileFilterSpec filter, SortSpec sort,
                                  boolean relevanceFirst, int limit, SearchEngine.StreamSink sink) {
        return SearchEngine.search(entries, query, filter, sort, relevanceFirst, limit,
                sink, null, null, LIVE);
    }

    /**
     * 带取消令牌的流式检索：输入变化时取消旧令牌，旧查询最多再扫几百条就让位，
     * 不再把整库跑完才退场。被取消的返回值是部分结果，调用方按 generation 丢弃。
     */
    public List<SearchHit> search(SearchQuery query, FileFilterSpec filter, SortSpec sort,
                                  boolean relevanceFirst, int limit, SearchEngine.StreamSink sink,
                                  SearchToken token) {
        return SearchEngine.search(entries, query, filter, sort, relevanceFirst, limit,
                sink, token, null, LIVE);
    }

    /** 追加常开权重：只参与相关度同分时的先后，不并入分数 */
    public List<SearchHit> search(SearchQuery query, FileFilterSpec filter, SortSpec sort,
                                  boolean relevanceFirst, int limit, SearchEngine.StreamSink sink,
                                  SearchToken token, SearchEngine.Boost boost) {
        return SearchEngine.search(entries, query, filter, sort, relevanceFirst, limit,
                sink, token, boost, LIVE);
    }

    public List<FileEntry> byKind(FileKind kind, FileFilterSpec filter, SortSpec sort, int limit) {
        FileFilterSpec spec = filter == null ? new FileFilterSpec() : filter.copy();
        spec.kinds.clear();
        if (kind != null) {
            spec.kinds.add(kind);
        }
        // 存活校验与限量一起交给引擎：它在排序后按需确认，攒够 limit 条就停，
        // stat 次数只与「要展示的条数」成正比，不会因为图库大而线性变慢
        return SearchEngine.filterAndSort(entries, spec, sort, LIVE, limit);
    }

    public List<FileEntry> recentFiles(int limit, long since) {
        FileFilterSpec spec = new FileFilterSpec();
        spec.includeDirs = false;
        spec.dateFrom = since;
        return SearchEngine.filterAndSort(entries, spec,
                new SortSpec(SortSpec.Field.DATE, false, false), LIVE, limit);
    }

    /** 各大类的文件数量与占用空间 */
    public Map<FileKind, long[]> statistics() {
        List<FileEntry> source = entries;
        Map<FileKind, long[]> cached = statsCache;
        if (cached != null && statsSource == source) {
            return cached;
        }
        Map<FileKind, long[]> stats = new EnumMap<>(FileKind.class);
        for (FileKind kind : FileKind.values()) {
            stats.put(kind, new long[]{0, 0});
        }
        for (FileEntry entry : source) {
            if (entry.directory) {
                continue;
            }
            long[] slot = stats.get(entry.kind());
            if (slot != null) {
                slot[0]++;
                slot[1] += entry.size;
            }
        }
        statsSource = source;
        statsCache = stats;
        return stats;
    }

    /** 重命名或移动成功后同步索引路径，避免检索结果停留在旧名字 */
    public void renamePath(String oldPath, String newPath) {
        if (oldPath == null || newPath == null || oldPath.equals(newPath)) {
            return;
        }
        recordPending(PENDING_RENAME, oldPath, newPath);
        synchronized (this) {
            applyRename(oldPath, newPath);
        }
    }

    /** 改名落地（调用方持锁，纯内存：重放时会再走一遍） */
    private void applyRename(String oldPath, String newPath) {
        List<FileEntry> source = entries;
        if (source.isEmpty()) {
            return;
        }
        List<FileEntry> updated = new ArrayList<>(source.size());
        boolean changed = false;
        for (FileEntry entry : source) {
            String path = entry.path;
            if (path.equals(oldPath) || path.startsWith(oldPath + "/")) {
                String replaced = newPath + path.substring(oldPath.length());
                int cut = replaced.lastIndexOf('/');
                String name = cut < 0 ? replaced : replaced.substring(cut + 1);
                updated.add(new FileEntry(name, replaced, entry.directory,
                        entry.size, entry.modified));
                changed = true;
            } else {
                updated.add(entry);
            }
        }
        if (changed) {
            entries = updated;
            statsSource = null;
            statsCache = null;
        }
    }

    /** 删除成功后从索引中摘除对应记录 */
    public void removePath(String path) {
        if (path == null || path.isEmpty()) {
            return;
        }
        recordPending(PENDING_REMOVE, Collections.singletonList(path), null);
        synchronized (this) {
            applyRemove(Collections.singleton(path));
        }
    }

    /** 摘除落地（调用方持锁，纯内存）：按路径级联，目录会带走整棵子树 */
    private void applyRemove(Set<String> paths) {
        if (paths == null || paths.isEmpty()) {
            return;
        }
        List<FileEntry> before = entries;
        List<FileEntry> updated = IndexBatch.apply(before, paths, null, FileIndexer.MAX_ENTRIES);
        if (updated == null) {
            return;
        }
        int dropped = before.size() - updated.size();
        // 单次删除吃掉一大片必属异常（目录整棵被误判）：正常删文件只会掉几条
        if (dropped > 100) {
            android.util.Log.w("LanjuanIndex", "remove dropped " + dropped
                    + " entries, at " + paths.iterator().next());
        }
        entries = updated;
        statsSource = null;
        statsCache = null;
    }

    /**
     * 批量摘除（一次替换，供事务级批量删除收尾用）。
     *
     * <p>逐条调 {@link #removePath} 每条都要整表拷一遍，N 项就是 N 次全表复制；
     * 这里合成一批走 {@link IndexBatch#apply}，且与批量文件操作「一起成功」对应——
     * 只在整个事务提交后才动索引。
     */
    public void removeAll(java.util.Collection<String> paths) {
        if (paths == null || paths.isEmpty()) {
            return;
        }
        List<String> copy = new ArrayList<>(paths);
        recordPending(PENDING_REMOVE, copy, null);
        synchronized (this) {
            applyRemove(new HashSet<>(copy));
        }
    }

    /** 复制或新建成功后把新的子树补录进索引，规则与全盘扫描保持一致 */
    public void addSubtree(File root) {
        if (root == null) {
            return;
        }
        recordPending(PENDING_ADD, root.getAbsolutePath(), null);
        addSubtreeNow(root);
    }

    /** 补录落地：读磁盘收条目再合并（重放时会再走一遍，因此不在这里记缓冲） */
    private void addSubtreeNow(File root) {
        if (root == null || !root.exists()) {
            return;
        }
        List<FileEntry> added = new ArrayList<>();
        // 只在本棵内去重。索引里已有的同路径条目<b>也要</b>交给 mergeAdded 走「新条目为准」，
        // 旧实现在这里先把它们过滤掉，于是同一路径的内容/时间变了永远刷新不到索引。
        Set<String> seen = new HashSet<>();
        if (isDirectory(root)) {
            String rootPath = root.getAbsolutePath();
            if (root.getName().startsWith(".") || FileIndexer.skipDirectory(rootPath)) {
                return;
            }
            if (seen.add(rootPath)) {
                added.add(entryOf(root, true));
            }
            ArrayDeque<File> queue = new ArrayDeque<>();
            queue.add(root);
            while (!queue.isEmpty()) {
                File dir = queue.poll();
                File[] children;
                try {
                    children = dir.listFiles();
                } catch (Exception e) {
                    continue;
                }
                if (children == null) {
                    continue;
                }
                for (File child : children) {
                    String path = child.getAbsolutePath();
                    boolean isDir = isDirectory(child);
                    if (isDir && (child.getName().startsWith(".")
                            || FileIndexer.skipDirectory(path))) {
                        continue;
                    }
                    if (!seen.add(path)) {
                        continue;
                    }
                    added.add(entryOf(child, isDir));
                    if (isDir) {
                        queue.add(child);
                    }
                }
            }
        } else if (seen.add(root.getAbsolutePath())) {
            added.add(entryOf(root, false));
        }
        if (added.isEmpty()) {
            return;
        }
        synchronized (this) {
            mergeAdded(added);
        }
    }

    /**
     * 批量补录多棵子树：整批只做一次合并、一次引用替换。
     *
     * <p>逐棵调 {@link #addSubtree} 会成为「一棵一次整表合并」，放回 200 项就是 200 次
     * 全表扫描；批量放回走这里。
     */
    public void addSubtrees(java.util.List<File> roots) {
        if (roots == null || roots.isEmpty()) {
            return;
        }
        for (File root : roots) {
            if (root != null) {
                recordPending(PENDING_ADD, root.getAbsolutePath(), null);
            }
        }
        List<FileEntry> collected = new ArrayList<>();
        for (File root : roots) {
            if (root == null || !root.exists()) {
                continue;
            }
            if (isDirectory(root)) {
                // 单棵读不动就少补这棵，剩下的是磁盘上真实存在的文件，不会制造幽灵条目
                collectSubtree(root, collected);
            } else {
                collected.add(entryOf(root, false));
            }
        }
        if (collected.isEmpty()) {
            return;
        }
        synchronized (this) {
            mergeAdded(collected);
        }
    }

    /**
     * 合并新增条目（调用方须持锁）：<b>同路径以新条目为准</b>——旧实现写反了，
     * 同路径时保留旧条目、丢掉新条目，于是「复制/新建覆盖了同路径文件」这类情形下
     * size 与修改时间永远停在旧值（注释写着以新条目为准，代码反着来）。
     * 条数受 {@link FileIndexer#MAX_ENTRIES} 约束，与全盘扫描一致。
     */
    private void mergeAdded(List<FileEntry> added) {
        java.util.LinkedHashMap<String, FileEntry> fresh = new java.util.LinkedHashMap<>();
        for (FileEntry entry : added) {
            if (entry != null && entry.path != null) {
                fresh.put(entry.path, entry);
            }
        }
        if (fresh.isEmpty()) {
            return;
        }
        int before = entries.size();
        List<FileEntry> merged = new ArrayList<>(before + fresh.size());
        boolean changed = false;
        for (FileEntry entry : entries) {
            FileEntry replaced = fresh.remove(entry.path);
            if (replaced != null) {
                changed = true;
                merged.add(replaced);
            } else {
                merged.add(entry);
            }
        }
        int room = FileIndexer.MAX_ENTRIES - merged.size();
        for (FileEntry entry : fresh.values()) {
            if (room <= 0) {
                break;
            }
            merged.add(entry);
            room--;
            changed = true;
        }
        if (!changed) {
            return;
        }
        entries = merged;
        statsSource = null;
        statsCache = null;
    }

    /**
     * 整份替换期间把增量操作记进缓冲；稳定态不记，避免常驻会话里无限累积。
     *
     * <p>只在「扫描中 / 快照装载中」记录：从未扫过（{@code ready} 为假、也没在扫）时
     * 不必记——之后那次扫描读的是当时最新的磁盘，本来就不含已删项。
     */
    private void recordPending(int type, Object a, Object b) {
        if (replaying) {
            return;
        }
        if (!loading && !indexer.running()) {
            return;
        }
        synchronized (this) {
            if (replaying) {
                return;
            }
            if (pendingOps.size() >= MAX_PENDING) {
                pendingOps.clear();
                android.util.Log.w("LanjuanIndex", "pending overflow, dropped; rescan to converge");
                scheduleCorrectingRescan();
                return;
            }
            pendingOps.add(new Object[]{Integer.valueOf(type), a, b});
        }
    }

    /** 后台线程重放：补录要读磁盘，不能在主线程做 */
    private void replayAsync() {
        synchronized (this) {
            if (pendingOps.isEmpty() || replaying) {
                return;
            }
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                replayPending();
            }
        }, "lanjuan-index-replay").start();
    }

    /**
     * 重放整份替换期间攒下的增量：先摘除与改名（纯内存、一趟持锁），再补录（读磁盘，放锁外）。
     * 最多三轮——重放期间扫描可能又启动、又攒了新操作，留给下一次替换即可，不要在这里死循环。
     */
    private void replayPending() {
        for (int round = 0; round < 3; round++) {
            final List<Object[]> batch;
            synchronized (this) {
                if (replaying || pendingOps.isEmpty()) {
                    return;
                }
                batch = new ArrayList<>(pendingOps);
                pendingOps.clear();
                replaying = true;
            }
            try {
                List<String> adds = new ArrayList<>();
                synchronized (this) {
                    for (Object[] op : batch) {
                        int type = (Integer) op[0];
                        if (type == PENDING_REMOVE) {
                            @SuppressWarnings("unchecked")
                            java.util.Collection<String> paths =
                                    (java.util.Collection<String>) op[1];
                            applyRemove(new HashSet<>(paths));
                        } else if (type == PENDING_RENAME) {
                            applyRename((String) op[1], (String) op[2]);
                        } else if (type == PENDING_ADD) {
                            adds.add((String) op[1]);
                        }
                    }
                }
                for (String path : adds) {
                    addSubtreeNow(new File(path));
                }
                android.util.Log.i("LanjuanIndex", "replayed ops=" + batch.size()
                        + " adds=" + adds.size() + " total=" + entries.size());
            } finally {
                synchronized (this) {
                    replaying = false;
                }
            }
        }
        // 重放后的状态要落盘，否则下次冷启动又读到「删除之前」的快照
        persist();
    }

    private static FileEntry entryOf(File file, boolean directory) {
        return new FileEntry(file.getName(), file.getAbsolutePath(), directory,
                directory ? 0 : Math.max(0, file.length()), file.lastModified());
    }

    private static boolean isDirectory(File file) {
        try {
            return file.isDirectory();
        } catch (Exception e) {
            return false;
        }
    }

    public long scannedAt() {
        return snapshotSavedAt;
    }
    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (IOException ignored) {
            }
        }
    }
}
