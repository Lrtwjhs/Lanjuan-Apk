package com.lrtwjhs.lanjuan.core;

import java.util.Locale;

/**
 * 一条文件记录（纯 Java，索引与搜索共用）。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class FileEntry {

    public final String name;
    public final String path;
    public final boolean directory;
    public final long size;
    public final long modified;
    public final String ext;

    public FileEntry(String name, String path, boolean directory, long size, long modified) {
        this.name = name == null ? "" : name;
        this.path = path == null ? "" : path;
        this.directory = directory;
        this.size = size;
        this.modified = modified;
        this.ext = directory ? "" : TypeRegistry.extensionOf(this.name);
    }

    public FileKind kind() {
        return directory ? FileKind.FOLDER : TypeRegistry.kindOfExtension(ext);
    }

    /** 以点开头的文件按约定视为隐藏文件 */
    public boolean hidden() {
        return name.startsWith(".");
    }

    public String parentPath() {
        int cut = path.lastIndexOf('/');
        if (cut <= 0) {
            return "/";
        }
        return path.substring(0, cut);
    }

    public String lowerName() {
        return name.toLowerCase(Locale.ROOT);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof FileEntry)) {
            return false;
        }
        return path.equals(((FileEntry) o).path);
    }

    @Override
    public int hashCode() {
        return path.hashCode();
    }

    @Override
    public String toString() {
        return path;
    }
}
