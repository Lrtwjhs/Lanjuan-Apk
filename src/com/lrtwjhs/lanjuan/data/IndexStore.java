package com.lrtwjhs.lanjuan.data;

import android.os.Handler;
import android.os.Looper;

import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.FileFilterSpec;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.SearchEngine;
import com.lrtwjhs.lanjuan.core.SearchHit;
import com.lrtwjhs.lanjuan.core.SearchQuery;
import com.lrtwjhs.lanjuan.core.SortSpec;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * 索引仓：负责快照的载入/落盘、检索入口与分类统计。
 * 单例，所有对外方法均可在主线程调用，耗时工作自行转到后台。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class IndexStore {

    public interface Callback {
        void onReady();

        void onProgress(int scanned, String currentDir);
    }

    private static final long SNAPSHOT_TTL_MS = 6L * 60 * 60 * 1000;
    private static final String SNAPSHOT_NAME = "file-index.bin";

    private static volatile IndexStore instance;

    private final File snapshotFile;
    private final File snapshotTemp;
    private final Object saveLock = new Object();
    private final FileIndexer indexer = new FileIndexer();
    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile List<FileEntry> entries = Collections.emptyList();
    private volatile long snapshotSavedAt = 0;
    private volatile boolean ready = false;
    private volatile boolean loading = false;
    private volatile int scanGeneration = 0;
    private volatile List<FileEntry> statsSource;
    private volatile Map<FileKind, long[]> statsCache;

    private IndexStore(File filesDir) {
        snapshotFile = new File(filesDir, SNAPSHOT_NAME);
        snapshotTemp = new File(filesDir, SNAPSHOT_NAME + ".tmp");
    }

    public static IndexStore get(android.content.Context context) {
        if (instance == null) {
            synchronized (IndexStore.class) {
                if (instance == null) {
                    instance = new IndexStore(context.getApplicationContext().getFilesDir());
                }
            }
        }
        return instance;
    }

    public boolean isReady() {
        return ready;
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
        if (loading) {
            return;
        }
        loading = true;
        if (hasFreshSnapshot()) {
            final int generation = scanGeneration;
            new Thread(new Runnable() {
                @Override
                public void run() {
                    com.lrtwjhs.lanjuan.core.IndexCodec.Snapshot snapshot = loadSnapshot();
                    loading = false;
                    if (snapshot != null) {
                        // 载入期间若已开始重扫，则不覆盖新结果
                        if (generation == scanGeneration) {
                            entries = snapshot.entries;
                            snapshotSavedAt = snapshot.savedAt;
                            ready = true;
                        }
                        main.post(new Runnable() {
                            @Override
                            public void run() {
                                callback.onReady();
                            }
                        });
                        return;
                    }
                    rescan(context, callback);
                }
            }, "lanjuan-index-load").start();
        } else {
            loading = false;
            rescan(context, callback);
        }
    }

    /** 强制全盘重扫 */
    public void rescan(final android.content.Context context, final Callback callback) {
        if (indexer.running()) {
            return;
        }
        scanGeneration++;
        indexer.start(context.getApplicationContext(),
                StorageRoots.list(context.getApplicationContext()), new FileIndexer.Listener() {
                    @Override
                    public void onProgress(int scanned, String currentDir) {
                        callback.onProgress(scanned, currentDir);
                    }

                    @Override
                    public void onFinished(boolean cancelled, List<FileEntry> result, long costMillis) {
                        if (!cancelled) {
                            entries = result;
                            snapshotSavedAt = System.currentTimeMillis();
                            ready = true;
                            saveSnapshotInBackground(result);
                        }
                        callback.onReady();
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

    private void saveSnapshotInBackground(final List<FileEntry> data) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                // 多次操作可能连续触发落盘，串行化避免临时文件互相覆盖
                synchronized (saveLock) {
                    writeSnapshot(data);
                }
            }
        }, "lanjuan-index-save").start();
    }

    private void writeSnapshot(List<FileEntry> data) {
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(snapshotTemp);
            com.lrtwjhs.lanjuan.core.IndexCodec.write(out, data);
            out.flush();
            out.close();
            out = null;
            if (snapshotFile.exists() && !snapshotFile.delete()) {
                return;
            }
            snapshotTemp.renameTo(snapshotFile);
        } catch (IOException ignored) {
            // 落盘失败不影响本次会话使用内存索引
        } finally {
            closeQuietly(out);
        }
    }

    /** 文件操作后立即把内存索引落盘，避免重启后仍读到旧快照 */
    public void persist() {
        final List<FileEntry> data = entries;
        if (!ready || data.isEmpty()) {
            return;
        }
        snapshotSavedAt = System.currentTimeMillis();
        saveSnapshotInBackground(data);
    }

    public void clearSnapshot() {
        snapshotFile.delete();
        snapshotTemp.delete();
        entries = Collections.emptyList();
        ready = false;
        snapshotSavedAt = 0;
    }

    // ---------------- 检索与统计 ----------------

    public List<SearchHit> search(SearchQuery query, FileFilterSpec filter, SortSpec sort,
                                  boolean relevanceFirst, int limit) {
        return SearchEngine.search(entries, query, filter, sort, relevanceFirst, limit);
    }

    public List<FileEntry> byKind(FileKind kind, FileFilterSpec filter, SortSpec sort, int limit) {
        FileFilterSpec spec = filter == null ? new FileFilterSpec() : filter.copy();
        spec.kinds.clear();
        if (kind != null) {
            spec.kinds.add(kind);
        }
        List<FileEntry> result = SearchEngine.filterAndSort(entries, spec, sort);
        if (limit > 0 && result.size() > limit) {
            return new ArrayList<>(result.subList(0, limit));
        }
        return result;
    }

    public List<FileEntry> recentFiles(int limit, long since) {
        FileFilterSpec spec = new FileFilterSpec();
        spec.includeDirs = false;
        spec.dateFrom = since;
        List<FileEntry> all = SearchEngine.filterAndSort(entries, spec,
                new SortSpec(SortSpec.Field.DATE, false, false));
        if (limit > 0 && all.size() > limit) {
            return new ArrayList<>(all.subList(0, limit));
        }
        return all;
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
        synchronized (this) {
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
    }

    /** 删除成功后从索引中摘除对应记录 */
    public void removePath(String path) {
        if (path == null || path.isEmpty()) {
            return;
        }
        synchronized (this) {
            List<FileEntry> source = entries;
            if (source.isEmpty()) {
                return;
            }
            List<FileEntry> updated = new ArrayList<>(source.size());
            boolean changed = false;
            for (FileEntry entry : source) {
                if (entry.path.equals(path) || entry.path.startsWith(path + "/")) {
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
    }

    /** 复制或新建成功后把新的子树补录进索引，规则与全盘扫描保持一致 */
    public void addSubtree(File root) {
        if (root == null || !root.exists()) {
            return;
        }
        List<FileEntry> added = new ArrayList<>();
        java.util.ArrayDeque<File> queue = new java.util.ArrayDeque<>();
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
                String name = child.getName();
                boolean isDir;
                try {
                    isDir = child.isDirectory();
                } catch (Exception e) {
                    isDir = false;
                }
                if (isDir) {
                    if (name.startsWith(".")
                            || FileIndexer.skipDirectory(child.getAbsolutePath())) {
                        continue;
                    }
                    queue.add(child);
                    added.add(new FileEntry(name, child.getAbsolutePath(), true, 0,
                            child.lastModified()));
                } else {
                    added.add(new FileEntry(name, child.getAbsolutePath(), false,
                            Math.max(0, child.length()), child.lastModified()));
                }
            }
        }
        if (added.isEmpty()) {
            return;
        }
        synchronized (this) {
            List<FileEntry> merged = new ArrayList<>(entries.size() + added.size());
            merged.addAll(entries);
            merged.addAll(added);
            entries = merged;
            statsSource = null;
            statsCache = null;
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
