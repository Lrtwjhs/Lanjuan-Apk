package com.lrtwjhs.lanjuan.data;

import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.FileFilterSpec;
import com.lrtwjhs.lanjuan.core.SearchEngine;
import com.lrtwjhs.lanjuan.core.SortSpec;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 目录实时浏览：始终以磁盘当前状态为准，不依赖索引。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class LocalBrowser {

    private LocalBrowser() {
    }

    public static FileEntry toEntry(File file) {
        boolean dir = file.isDirectory();
        return new FileEntry(file.getName(), file.getAbsolutePath(), dir,
                dir ? 0 : Math.max(0, file.length()), file.lastModified());
    }

    /** 目录不存在或无权限时返回空列表并附带状态 */
    public static Result list(File dir, FileFilterSpec filter, SortSpec sort) {
        Result result = new Result();
        if (dir == null || !dir.exists()) {
            result.exists = false;
            return result;
        }
        if (!dir.isDirectory()) {
            result.exists = false;
            return result;
        }
        File[] children;
        try {
            children = dir.listFiles();
        } catch (Exception e) {
            children = null;
        }
        if (children == null) {
            result.readable = false;
            return result;
        }
        result.readable = true;
        List<FileEntry> entries = new ArrayList<>(children.length);
        for (File child : children) {
            // 回收站与暂存区是应用内部目录：开了「显示隐藏文件」也不展示。
            // 进去删改会让回收站记录与实际脱节（见 AppDirs 的说明）。
            if (child.isDirectory() && AppDirs.isInternal(child.getName())) {
                continue;
            }
            entries.add(toEntry(child));
        }
        result.entries = SearchEngine.filterAndSort(entries, filter, sort);
        return result;
    }

    /** 父目录；已在根目录时返回 null */
    public static File parent(File dir, List<StorageRoots.Root> roots) {
        if (dir == null) {
            return null;
        }
        String path = dir.getAbsolutePath();
        for (StorageRoots.Root root : roots) {
            if (root.dir.getAbsolutePath().equals(path)) {
                return null;
            }
        }
        return dir.getParentFile();
    }

    public static final class Result {
        public boolean exists = true;
        public boolean readable = true;
        public List<FileEntry> entries = new ArrayList<>();
    }
}
