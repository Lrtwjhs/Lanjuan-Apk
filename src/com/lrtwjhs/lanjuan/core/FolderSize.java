package com.lrtwjhs.lanjuan.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 目录体积统计：递归累加整棵子树的文件字节数、文件数与子目录数。
 *
 * <p>只在用户主动打开文件夹的「详细信息」时才算，且分两段：
 * 先带 10ms 预算在 UI 线程当场算（普通目录几毫秒完事，数字随弹窗一起出现），
 * 预算用尽的大目录才转后台低优先级线程接着算。列表、搜索、分类、回收站都不调用它，
 * 所以没有常驻开销、也不会拖慢翻页。递归自身带四重护栏：
 * <ul>
 *   <li>深度上限 {@link #MAX_DEPTH}，防病态深层目录把栈撑爆；</li>
 *   <li>符号链接指向根目录之外的不进（避免统计到别的卷、重复计数）；</li>
 *   <li>分支上做规范路径查重，链接成环时直接剪断，不会转圈烧 CPU；</li>
 *   <li>每处理一项问一次 {@link Probe}，弹窗一关立刻收工，不替用户白算。</li>
 * </ul>
 *
 * <p>纯 Java、不依赖 Android，桌面测试可直接跑。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class FolderSize {

    /** 往下的层数上限；超过就不再下探，只作兜底，正常目录远到不了 */
    private static final int MAX_DEPTH = 64;

    /** 中止探针：返回 true 表示调用方已不需要结果（如详情弹窗已关、或预算用尽） */
    public interface Probe {
        boolean cancelled();
    }

    /**
     * 预算探针：最多给 budgetMillis 毫秒，超时就中止。
     * 每 64 项才查一次表，扫描本身的开销几乎不受影响；中止的粒度是 64 项，
     * 对十万文件的目录也就多跑几十微秒。
     */
    public static Probe deadline(final long budgetMillis) {
        final long end = System.nanoTime() + Math.max(0, budgetMillis) * 1000000L;
        return new Probe() {
            private int tick;

            @Override
            public boolean cancelled() {
                return (++tick & 63) == 0 && System.nanoTime() - end > 0;
            }
        };
    }

    /** 统计结果；{@link #cancelled} 为 true 时数值只是残值，不可当真 */
    public static final class Result {
        public final long bytes;
        public final int files;
        public final int dirs;
        /** 根目录本身读不读得动；false 多是无权限或已卸载，体积无从谈起 */
        public final boolean readable;
        public final boolean cancelled;

        private Result(long bytes, int files, int dirs, boolean readable, boolean cancelled) {
            this.bytes = bytes;
            this.files = files;
            this.dirs = dirs;
            this.readable = readable;
            this.cancelled = cancelled;
        }
    }

    private FolderSize() {
    }

    /**
     * 统计 dir 的体积。probe 可为 null；传了就在每处理一项前问一次是否中止。
     * 目录不存在或读不动时返回 readable=false 的空结果。
     */
    public static Result measure(File dir, Probe probe) {
        if (dir == null || !dir.isDirectory()) {
            return new Result(0, 0, 0, false, false);
        }
        File[] children = dir.listFiles();
        if (children == null) {
            return new Result(0, 0, 0, false, false);
        }
        Acc acc = new Acc();
        String root = canonical(dir);
        List<String> branch = new ArrayList<>();
        if (root != null) {
            branch.add(root);
        }
        walk(children, 1, root, probe, branch, acc);
        return new Result(acc.bytes, acc.files, acc.dirs, true, acc.cancelled);
    }

    private static void walk(File[] children, int depth, String root, Probe probe,
                             List<String> branch, Acc acc) {
        for (int i = 0; i < children.length; i++) {
            if (probe != null && probe.cancelled()) {
                acc.cancelled = true;
                return;
            }
            File child = children[i];
            if (!child.isDirectory()) {
                acc.files++;
                acc.bytes += Math.max(0, child.length());
                continue;
            }
            if (depth >= MAX_DEPTH) {
                continue;
            }
            String canon = canonical(child);
            // 指向根目录之外的链接（挂载点、外链）不跟：跟进去会重复计数，也可能绕到别的卷
            if (canon != null && root != null && !within(canon, root)) {
                continue;
            }
            // 绕回祖先目录的链接不跟：否则一圈一圈转不完
            if (canon != null && branch.contains(canon)) {
                continue;
            }
            File[] grand = child.listFiles();
            if (grand == null) {
                continue;
            }
            acc.dirs++;
            if (canon != null) {
                branch.add(canon);
            }
            walk(grand, depth + 1, root, probe, branch, acc);
            if (canon != null) {
                branch.remove(branch.size() - 1);
            }
            if (acc.cancelled) {
                return;
            }
        }
    }

    /** canon 是否就是 root 或 root 之下（分隔符补齐，防 /a/bc 冒充 /a/b 的子项） */
    private static boolean within(String canon, String root) {
        return canon.equals(root) || canon.startsWith(root + File.separator);
    }

    private static String canonical(File file) {
        try {
            return file.getCanonicalPath();
        } catch (IOException e) {
            return null;
        }
    }

    private static final class Acc {
        long bytes;
        int files;
        int dirs;
        boolean cancelled;
    }
}
