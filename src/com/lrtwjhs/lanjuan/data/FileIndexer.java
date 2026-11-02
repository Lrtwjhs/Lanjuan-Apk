package com.lrtwjhs.lanjuan.data;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.lrtwjhs.lanjuan.core.FileEntry;

import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 全盘扫描器：后台线程广度遍历，记录进度，跳过应用私有目录与不可读目录。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class FileIndexer {

    public interface Listener {
        /** 主线程回调，每 400 条左右一次 */
        void onProgress(int scanned, String currentDir);

        /**
         * 渐进式扫描：常用目录（Download/DCIM 等）先扫完时回调一次，
         * 调用方可先装载这批让搜索与分类提前可用，全量结果仍以 onFinished 为准。
         */
        void onPartial(List<FileEntry> partial);

        /**
         * 主线程回调。
         * cancelled 为真表示被用户中断，结果不可用；
         * truncated 为真表示条目数触及上限而提前收尾，结果**可用但不完整**，
         * 两者语义不同，调用方须分别处理（曾因合并成一个标志导致索引永不就绪）。
         */
        void onFinished(boolean cancelled, boolean truncated, List<FileEntry> entries, long costMillis);
    }

    private static final int PROGRESS_STEP = 400;
    private static final long PROGRESS_GAP_MS = 160;
    /** 条目上限：触顶即收尾，结果可用但不完整（IndexStore 按此值还原截断标志） */
    static final int MAX_ENTRIES = 400_000;

    /** 渐进式扫描的第一批：用户最常看的目录（大小写按真名，BFS 时精确匹配） */
    private static final java.util.Set<String> PRIORITY_NAMES = new java.util.HashSet<>(java.util.Arrays.asList(
            "Download", "Documents", "DCIM", "Pictures", "Music", "Movies",
            "WeiXin", "MQQfileReceive"));

    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private final Handler main = new Handler(Looper.getMainLooper());
    private Thread worker;
    private volatile boolean running;
    /** 条目数触顶时置真：结果可用但不完整，需单独向上层标记（不能与 cancelled 混为一谈） */
    private volatile boolean truncated;
    /** 本轮扫描里 listFiles 返回 null / 抛异常的目录数，用于判断结果是否因读取失败而残缺 */
    private volatile int nullDirCount;
    /** 扫描轮次：每 start 一次自增，用于识别「本轮结果是否已经作废」 */
    private volatile int scanSeq;

    public boolean running() {
        return running;
    }

    public void cancel() {
        cancelled.set(true);
        if (worker != null) {
            worker.interrupt();
        }
    }

    public void start(final Context context, final List<StorageRoots.Root> roots, final Listener listener) {
        if (running) {
            return;
        }
        running = true;
        final int myScan = ++scanSeq;
        cancelled.set(false);
        truncated = false;
        nullDirCount = 0;
        final long startedAt = System.currentTimeMillis();
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                List<FileEntry> entries = new ArrayList<>();
                Throwable failure = null;
                try {
                    scan(roots, entries, listener);
                } catch (Throwable t) {
                    // 任何扫描异常都不应导致界面崩溃；但要留证，否则「扫了一半」会被当成扫完了
                    failure = t;
                }
                // 判定本轮结果是否作废。只看 cancelled 是不够的：cancel() 后若紧接一次
                // start()，cancelled 会被复位成 false，而旧线程此时已经因 interrupt 在
                // scan() 里提前 return——那份「扫了一半」的结果就会被误认成「扫完了」，
                // 一路覆盖并落盘成残缺索引（真机实测 1041 项塌成 18 项就是这个原因）。
                // 因此叠加两项：本轮编号是否已被新一轮顶掉、线程是否被中断过。
                final boolean staleRound = myScan != scanSeq;
                final boolean interrupted = Thread.currentThread().isInterrupted();
                final boolean wasCancelled = cancelled.get() || staleRound || interrupted;
                final boolean wasTruncated = truncated;
                final List<FileEntry> result = entries;
                final long cost = System.currentTimeMillis() - startedAt;
                running = false;
                android.util.Log.i("LanjuanIndex", "scan done: n=" + result.size()
                        + " cancelled=" + wasCancelled
                        + " (flag=" + cancelled.get() + " stale=" + staleRound
                        + " interrupted=" + interrupted + ")"
                        + " truncated=" + wasTruncated
                        + " nullDirs=" + nullDirCount
                        + " failure=" + (failure == null ? "none" : failure.toString())
                        + " cost=" + cost + "ms");
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        listener.onFinished(wasCancelled, wasTruncated, result, cost);
                    }
                });
            }
        }, "lanjuan-indexer");
        worker.setPriority(Thread.MIN_PRIORITY);
        worker.start();
    }

    private void scan(List<StorageRoots.Root> roots, List<FileEntry> out, Listener listener) {
        Set<String> visited = new HashSet<>();
        // 阶段一：常用目录子树先扫（Download/DCIM 等），扫完立即回调 onPartial 让界面先用；
        // 阶段二：全盘补扫，visited 天然防重。两阶段共用一个 visited 与输出列表。
        Deque<File> hot = new ArrayDeque<>();
        for (StorageRoots.Root root : roots) {
            if (root.dir == null || !root.dir.exists()) {
                continue;
            }
            File[] children;
            try {
                children = root.dir.listFiles();
            } catch (Exception e) {
                continue;
            }
            if (children == null) {
                continue;
            }
            for (File child : children) {
                if (child.isDirectory() && PRIORITY_NAMES.contains(child.getName())
                        && !skipDirectory(child.getAbsolutePath())
                        && visited.add(child.getAbsolutePath())) {
                    hot.add(child);
                }
            }
        }
        if (!hot.isEmpty()) {
            scanFrom(hot, visited, out, listener);
            android.util.Log.i("LanjuanIndex", "phase1 hot=" + hot.size() + " visited=" + visited.size()
                    + " out=" + out.size() + " cancelled=" + cancelled.get()
                    + " interrupted=" + Thread.currentThread().isInterrupted());
            if (cancelled.get() || Thread.currentThread().isInterrupted()) {
                return;
            }
            final List<FileEntry> partial = out;
            main.post(new Runnable() {
                @Override
                public void run() {
                    listener.onPartial(new ArrayList<>(partial));
                }
            });
        }
        Deque<File> queue = new ArrayDeque<>();
        for (StorageRoots.Root root : roots) {
            if (root.dir != null && root.dir.exists() && visited.add(root.dir.getAbsolutePath())) {
                queue.add(root.dir);
            }
        }
        // 阶段二：全盘补扫（visited 已含阶段一路径，文件也按 path 去重，不会重复入列）
        android.util.Log.i("LanjuanIndex", "phase2 queue=" + queue.size() + " out=" + out.size());
        scanFrom(queue, visited, out, listener);
        android.util.Log.i("LanjuanIndex", "phase2 done out=" + out.size());
    }

    /** 从给定队列起 BFS，直到队列扫空（阶段一/阶段二共用） */
    private void scanFrom(Deque<File> queue, Set<String> visited, List<FileEntry> out, Listener listener) {
        long lastPost = 0;
        String currentDir = "";
        while (!queue.isEmpty()) {
            if (cancelled.get() || Thread.currentThread().isInterrupted()) {
                return;
            }
            File dir = queue.poll();
            if (dir == null) {
                break;
            }
            currentDir = dir.getAbsolutePath();
            File[] children;
            try {
                children = dir.listFiles();
            } catch (Exception e) {
                nullDirCount++;
                continue;
            }
            if (children == null) {
                // 读不到目录内容：权限抖动或系统媒体扫描占用。这类「静默少收」会让整棵
                // 子树凭空消失，必须计数上报，否则与「扫完了」在外部无法区分。
                nullDirCount++;
                if (nullDirCount <= 5) {
                    android.util.Log.w("LanjuanIndex", "listFiles null: " + currentDir);
                }
                continue;
            }
            for (File child : children) {
                if (cancelled.get()) {
                    return;
                }
                String name = child.getName();
                boolean isDir = isDirectory(child);
                if (isDir && name.startsWith(".")) {
                    continue;
                }
                if (isDir) {
                    if (skipDirectory(child.getAbsolutePath())) {
                        continue;
                    }
                    if (visited.add(child.getAbsolutePath())) {
                        queue.add(child);
                    }
                    out.add(new FileEntry(name, child.getAbsolutePath(), true, 0, child.lastModified()));
                } else {
                    if (visited.add(child.getAbsolutePath())) {
                        out.add(new FileEntry(name, child.getAbsolutePath(), false,
                                Math.max(0, child.length()), child.lastModified()));
                    }
                }
                if (out.size() >= MAX_ENTRIES) {
                    truncated = true;
                    return;
                }
                if (out.size() % PROGRESS_STEP == 0) {
                    long now = System.currentTimeMillis();
                    if (now - lastPost >= PROGRESS_GAP_MS) {
                        lastPost = now;
                        postProgress(listener, out.size(), currentDir);
                    }
                }
            }
        }
    }

    private static boolean isDirectory(File file) {
        try {
            return file.isDirectory();
        } catch (Exception e) {
            return false;
        }
    }

    /** 应用私有目录不参与索引（无权限且无意义） */
    static boolean skipDirectory(String path) {
        return path.contains("/Android/data") || path.contains("/Android/obb");
    }

    private void postProgress(final Listener listener, final int scanned, final String dir) {
        main.post(new Runnable() {
            @Override
            public void run() {
                listener.onProgress(scanned, dir);
            }
        });
    }
}
