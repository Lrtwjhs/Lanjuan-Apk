package com.lrtwjhs.lanjuan.core;

import java.util.Comparator;

/**
 * 排序规则：名称、大小、修改时间、类型，可升可降，文件夹可优先。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class SortSpec {

    public enum Field { NAME, SIZE, DATE, TYPE }

    public static final SortSpec DEFAULT = new SortSpec(Field.NAME, true, true);

    public final Field field;
    public final boolean ascending;
    public final boolean foldersFirst;

    public SortSpec(Field field, boolean ascending, boolean foldersFirst) {
        this.field = field;
        this.ascending = ascending;
        this.foldersFirst = foldersFirst;
    }

    public SortSpec withField(Field newField) {
        return new SortSpec(newField, ascending, foldersFirst);
    }

    public SortSpec toggled() {
        return new SortSpec(field, !ascending, foldersFirst);
    }

    public String label() {
        String name;
        switch (field) {
            case SIZE:
                name = "大小";
                break;
            case DATE:
                name = "日期";
                break;
            case TYPE:
                name = "类型";
                break;
            default:
                name = "名称";
                break;
        }
        return name + " · " + (ascending ? "升序" : "降序");
    }

    public Comparator<FileEntry> comparator() {
        final NaturalComparator names = new NaturalComparator();
        final int dir = ascending ? 1 : -1;
        return new Comparator<FileEntry>() {
            @Override
            public int compare(FileEntry a, FileEntry b) {
                if (foldersFirst && a.directory != b.directory) {
                    return a.directory ? -1 : 1;
                }
                int cmp;
                switch (field) {
                    case SIZE:
                        cmp = Long.compare(a.size, b.size);
                        if (!a.directory && !b.directory && cmp == 0) {
                            cmp = names.compare(a.name, b.name);
                        }
                        break;
                    case DATE:
                        cmp = Long.compare(a.modified, b.modified);
                        if (cmp == 0) {
                            cmp = names.compare(a.name, b.name);
                        }
                        break;
                    case TYPE:
                        cmp = Integer.compare(a.kind().ordinal(), b.kind().ordinal());
                        if (cmp == 0) {
                            cmp = names.compare(a.name, b.name);
                        }
                        break;
                    default:
                        cmp = names.compare(a.name, b.name);
                        break;
                }
                return cmp * dir;
            }
        };
    }
}
