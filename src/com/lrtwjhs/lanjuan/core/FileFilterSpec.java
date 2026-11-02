package com.lrtwjhs.lanjuan.core;

import java.util.HashSet;
import java.util.Set;

/**
 * 组合筛选条件：类型、扩展名、大小区间、日期区间、目录范围、隐藏文件。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class FileFilterSpec {

    /** 空集合表示不限类型 */
    public final Set<FileKind> kinds = new HashSet<>();
    /** 空集合表示不限扩展名 */
    public final Set<String> extensions = new HashSet<>();
    /** 字节下限，-1 表示不限 */
    public long minSize = -1;
    /** 字节上限，-1 表示不限 */
    public long maxSize = -1;
    /** 修改时间下限（含），0 表示不限 */
    public long dateFrom = 0;
    /** 修改时间上限（含），Long.MAX_VALUE 表示不限 */
    public long dateTo = Long.MAX_VALUE;
    public boolean includeDirs = true;
    public boolean includeFiles = true;
    public boolean showHidden = false;
    /** 仅在该目录前缀下搜索，null 表示全盘 */
    public String scopePrefix = null;

    public static FileFilterSpec all() {
        FileFilterSpec spec = new FileFilterSpec();
        spec.showHidden = true;
        return spec;
    }

    public FileFilterSpec copy() {
        FileFilterSpec copy = new FileFilterSpec();
        copy.kinds.addAll(kinds);
        copy.extensions.addAll(extensions);
        copy.minSize = minSize;
        copy.maxSize = maxSize;
        copy.dateFrom = dateFrom;
        copy.dateTo = dateTo;
        copy.includeDirs = includeDirs;
        copy.includeFiles = includeFiles;
        copy.showHidden = showHidden;
        copy.scopePrefix = scopePrefix;
        return copy;
    }

    /** 是否偏离默认（用于筛选条是否高亮） */
    public boolean narrowing() {
        return !kinds.isEmpty() || !extensions.isEmpty() || minSize >= 0 || maxSize >= 0
                || dateFrom > 0 || dateTo != Long.MAX_VALUE || !includeDirs
                || !includeFiles || showHidden || scopePrefix != null;
    }

    /**
     * 路径是否真的落在 {@link #scopePrefix} 之内。
     *
     * <p>必须按目录边界比：只写 {@code startsWith} 的话，范围是 {@code /a/DC} 时会把
     * {@code /a/DCIM/...} 也算进来——同名前缀的兄弟目录整片串入，用户看到的是
     * 「只在这个目录里搜，结果却是别处的文件」。索引侧（removePath/renamePath）一直是
     * 按边界比的，筛选这一处漏了。
     */
    private boolean inScope(String path) {
        if (scopePrefix.isEmpty()) {
            return true;
        }
        if (!path.startsWith(scopePrefix)) {
            return false;
        }
        if (path.length() == scopePrefix.length()) {
            return true;
        }
        // 调用方自己带了尾斜杠时，前缀命中即算在内
        return path.charAt(scopePrefix.length()) == '/'
                || scopePrefix.charAt(scopePrefix.length() - 1) == '/';
    }

    public boolean accept(FileEntry entry) {
        if (entry.directory && !includeDirs) {
            return false;
        }
        if (!entry.directory && !includeFiles) {
            return false;
        }
        if (!showHidden && entry.hidden()) {
            return false;
        }
        if (scopePrefix != null && !inScope(entry.path)) {
            return false;
        }
        if (!kinds.isEmpty() && !kinds.contains(entry.kind())) {
            return false;
        }
        if (!extensions.isEmpty() && !entry.directory && !extensions.contains(entry.ext)) {
            return false;
        }
        if (!entry.directory) {
            if (minSize >= 0 && entry.size < minSize) {
                return false;
            }
            if (maxSize >= 0 && entry.size > maxSize) {
                return false;
            }
        }
        // 日期范围只约束文件，目录的时间戳易变，套用后会整片消失
        if (!entry.directory && (entry.modified < dateFrom || entry.modified > dateTo)) {
            return false;
        }
        return true;
    }
}
