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
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class FileIndexer {

    public interface Listener {
        /** 主线程回调，每 400 条左右一次 */
        void onProgress(int scanned, String currentDir);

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

    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private final Handler main = new Handler(Looper.getMainLooper());
    private Thread worker;
    private volatile boolean running;
    /** 条目数触顶时置真：结果可用但不完整，需单独向上层标记（不能与 cancelled 混为一谈） */
    private volatile boolean truncated;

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
        cancelled.set(false);
        truncated = false;
        final long startedAt = System.currentTimeMillis();
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                List<FileEntry> entries = new ArrayList<>();
                try {
                    scan(roots, entries, listener);
                } catch (Exception ignored) {
                    // 任何扫描异常都不应导致界面崩溃
                }
                final boolean wasCancelled = cancelled.get();
                final boolean wasTruncated = truncated;
                final List<FileEntry> result = entries;
                final long cost = System.currentTimeMillis() - startedAt;
                running = false;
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
        Deque<File> queue = new ArrayDeque<>();
        Set<String> visited = new HashSet<>();
        for (StorageRoots.Root root : roots) {
            if (root.dir != null && root.dir.exists() && visited.add(root.dir.getAbsolutePath())) {
                queue.add(root.dir);
            }
        }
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
                continue;
            }
            if (children == null) {
                continue;
            }
            for (File child : children) {
                if (cancelled.get()) {
                    return;
                }
                String name = child.getName();
                boolean isDir = isDirectory(child);
                if (isDir && name.startsWith(".")) {
                    // 隐藏目录不扫，避免把缓存与回收站吞进索引；隐藏文件保留，由筛选层决定是否显示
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
                    out.add(new FileEntry(name, child.getAbsolutePath(), false,
                            Math.max(0, child.length()), child.lastModified()));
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
