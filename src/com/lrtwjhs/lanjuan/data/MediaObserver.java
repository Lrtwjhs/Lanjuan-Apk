package com.lrtwjhs.lanjuan.data;

import android.content.Context;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.provider.MediaStore;

import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.MediaDiff;

import java.io.File;
import java.util.HashSet;
import java.util.Set;

/**
 * 媒体库观察者（索引升级第三期，2026-10-31 定案）。
 *
 * <p>MediaStore 变化（系统相册、微信/浏览器下载媒体文件等）由系统实时维护，
 * {@code ContentObserver} 事件驱动零轮询。但 onChange 只说「变了」不说变化内容，
 * 所以收到事件后做的是**媒体目录局部对齐**：从索引里取图片/视频/音频条目的父目录
 * 集合（上限 64 个，防极端情况膨胀），逐目录与磁盘求差（{@link MediaDiff}），
 * 增补缺失、摘除已删，一次防抖窗口内合并完成。
 *
 * <p>正文索引仍以文件系统与 FileWatcher 为准；本类只是让**分类页的媒体类目**
 * 在系统媒体库变化时也能及时跟上，而不用等全盘重扫。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
final class MediaObserver {

    /** 参与对齐的媒体目录上限 */
    private static final int MAX_ALIGN_DIRS = 64;
    /** 防抖：媒体库批量导入（相册同步）时合并成一次对齐 */
    private static final long DEBOUNCE_MS = 2000;

    private final IndexStore store;
    private HandlerThread thread;
    private Handler handler;
    private ContentObserver observer;
    private boolean started;

    MediaObserver(IndexStore store) {
        this.store = store;
    }

    synchronized void start(Context context) {
        if (started) {
            return;
        }
        thread = new HandlerThread("lanjuan-media-observer");
        thread.start();
        handler = new Handler(thread.getLooper());
        observer = new ContentObserver(handler) {
            @Override
            public void onChange(boolean selfChange, Uri uri) {
                scheduleAlign();
            }
        };
        for (Uri uri : collections()) {
            try {
                context.getContentResolver().registerContentObserver(uri, true, observer);
            } catch (Exception ignored) {
                // 单个集合注册失败不影响其余
            }
        }
        started = true;
    }

    synchronized void stop() {
        if (!started) {
            return;
        }
        if (handler != null) {
            handler.removeCallbacksAndMessages(null);
        }
        Context app = IndexStore.appContext();
        if (observer != null && app != null) {
            try {
                app.getContentResolver().unregisterContentObserver(observer);
            } catch (Exception ignored) {
                // 已注销的竞态
            }
        }
        observer = null;
        if (thread != null) {
            thread.quitSafely();
            thread = null;
            handler = null;
        }
        started = false;
    }

    /** 监听的媒体集合：Q+ 统一走 Files 外部卷；旧版本分别挂三类 */
    private Uri[] collections() {
        if (Build.VERSION.SDK_INT >= 29) {
            return new Uri[]{MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)};
        }
        return new Uri[]{
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI};
    }

    private void scheduleAlign() {
        if (handler == null) {
            return;
        }
        handler.removeCallbacks(alignTask);
        handler.postDelayed(alignTask, DEBOUNCE_MS);
    }

    private final Runnable alignTask = new Runnable() {
        @Override
        public void run() {
            align();
        }
    };

    /** 后台线程：媒体目录局部对齐 */
    private void align() {
        Set<String> dirs = store.mediaDirs(MAX_ALIGN_DIRS);
        int added = 0;
        int removed = 0;
        for (String dir : dirs) {
            File folder = new File(dir);
            File[] children;
            try {
                children = folder.listFiles();
            } catch (Exception e) {
                continue;
            }
            if (children == null) {
                // 目录存在却列不出来（权限抖动、系统正在做媒体扫描）：这一轮对它一字节都不改。
                // 旧实现把 null 当成「空目录」，disk 集为空 → 该目录下所有媒体条目全进 removes，
                // 一次抖动就能把整目录的图片/视频从索引里抹掉（文件还在，但搜不到、统计不算）。
                continue;
            }
            Set<String> disk = new HashSet<>();
            for (File child : children) {
                if (!child.isDirectory()) {
                    disk.add(child.getAbsolutePath());
                }
            }
            Set<String> indexed = store.filesUnder(dir);
            MediaDiff.Plan plan = MediaDiff.plan(disk, indexed);
            for (String path : plan.adds) {
                store.addSingle(new File(path));
            }
            for (String path : plan.removes) {
                // 保险：对照侧只收文件，正常不会出现目录；万一哪天口径又改歪了，
                // 也绝不能把仍存在于磁盘上的目录摘掉——removePath 会连整棵子树一起删。
                File doomed = new File(path);
                if (doomed.isDirectory() || doomed.exists()) {
                    continue;
                }
                store.removePath(path);
            }
            added += plan.adds.size();
            removed += plan.removes.size();
        }
        android.util.Log.i("LanjuanIndex", "media align dirs=" + dirs.size()
                + " adds=" + added + " removes=" + removed + " total=" + store.size());
        store.persist();
    }
}
