package com.lrtwjhs.lanjuan.core;

import java.text.Normalizer;
import java.util.Locale;

/**
 * 检索用的文本折叠：NFC 正规化 + 全角转半角 + 大小写折叠，并保留到原文的区间映射。
 *
 * <p>为什么需要映射：折叠会改变长度（NFC 合并组合字符、ß→ss、İ→i），
 * 直接在折叠串上取 [start,end) 再拿去高亮原文，区间会整体错位。
 * 这里逐「基字符 + 组合附标」簇折叠，并记下每个折叠字符对应的原文起止位置，
 * 高亮时按簇边界回映，宁可多亮一个附标也不漏亮或错亮。
 *
 * <p>为什么要有快路径：检索会对整盘索引逐条折叠，中文名/中文路径占多数，
 * 若每条都走 {@link Normalizer} 与逐字符 {@code String} 拼接，40 万条要几百毫秒（实测约为
 * 纯 {@code toLowerCase} 的 16 倍）。汉字、假名、谚文音节本来就是 NFC 恒等且没有大小写变化，
 * 这些「不需要改」的字符直接原样返回、下标一一对应，成本降到与小写化同档。
 *
 * <p>纯 Java，无 Android 依赖，可直接 JVM 单测。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class SearchFold {

    /** 折叠结果；{@link #identity} 为真时下标与原文一一对应，无需映射数组 */
    public final String text;
    private final String source;
    private final int[] starts;
    private final int[] ends;
    private final boolean identity;

    private SearchFold(String text, String source, int[] starts, int[] ends, boolean identity) {
        this.text = text;
        this.source = source;
        this.starts = starts;
        this.ends = ends;
        this.identity = identity;
    }

    public static SearchFold of(String source) {
        if (source == null || source.isEmpty()) {
            return new SearchFold(source == null ? "" : source, source == null ? "" : source, null, null, true);
        }
        if (isSimpleFold(source)) {
            return new SearchFold(lowerSimple(source), source, null, null, true);
        }
        return foldClusters(source);
    }

    /** 只要折叠后的文本（查询词、路径这类不需要高亮映射的场景） */
    public static String fold(String source) {
        return of(source).text;
    }

    /** 折叠串下标 i 对应原文的起始字符位置 */
    public int mapStart(int i) {
        if (identity) {
            return i;
        }
        return starts[clamp(i)];
    }

    /** 折叠串下标 i 对应原文的结束（不含）字符位置 */
    public int mapEnd(int i) {
        if (identity) {
            return Math.min(i + 1, source.length());
        }
        return ends[clamp(i)];
    }

    private int clamp(int i) {
        return Math.max(0, Math.min(i, starts.length - 1));
    }

    /**
     * 整串是否可以「原样保留 + 整体小写」：每个字符都不需要宽度转换、不需要 NFC 合成、
     * 大小写映射不会改变长度。
     *
     * <p>收录范围只写确定的几段：ASCII 可见字符、Latin-1、汉字、假名、谚文音节、常用中文标点。
     * 希腊/西里尔等虽然也满足条件，但比例极低，留给慢路径，少一个判断分支。
     */
    private static boolean isSimpleFold(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (!simpleChar(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean simpleChar(char c) {
        if (c < 0x20) {
            return false;
        }
        if (c <= 0x7E) {
            return true;
        }
        if (c < 0xA0) {
            return false;                        // DEL 与 C1 控制符
        }
        if (c <= 0xFF) {
            // Latin-1 的 é/Å 已是 NFC 最终形态、小写一一对应；ß 例外——它要折成 ss
            return c != 0x00DF;
        }
        return (c >= 0x3040 && c <= 0x30FF)      // 平假名 + 片假名
                || (c >= 0x3400 && c <= 0x4DBF)  // 汉字扩展 A
                || (c >= 0x4E00 && c <= 0x9FFF)  // 汉字基本区
                || (c >= 0xAC00 && c <= 0xD7A3)  // 谚文音节
                || (c >= 0x3001 && c <= 0x303E); // 常用中文标点（不含全角空格 U+3000）
    }

    /** 快路径：只在确有 ASCII/拉丁大写时整体小写一次，其余原样返回，避免无谓拷贝 */
    private static String lowerSimple(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'A' && c <= 'Z') {
                return s.toLowerCase(Locale.ROOT);
            }
            if (c >= 0xC0 && c <= 0xDE && c != 0xD7) {
                return s.toLowerCase(Locale.ROOT);
            }
        }
        return s;
    }

    private static SearchFold foldClusters(String source) {
        FoldOut out = new FoldOut(source.length());
        int i = 0;
        while (i < source.length()) {
            int clusterStart = i;
            int cp = Character.codePointAt(source, i);
            i += Character.charCount(cp);
            // 组合附标、变体选择符、ZWJ 跟着基字符走，NFC 才有机会把 NFD 合成回来
            boolean joiner = false;
            while (i < source.length()) {
                int next = Character.codePointAt(source, i);
                if (isJoiner(next)) {
                    joiner = true;
                    i += Character.charCount(next);
                } else {
                    break;
                }
            }
            if (!joiner && cp <= 0xFFFF && nfcStable((char) cp)) {
                // 单码位且 NFC 恒等：省掉 substring + Normalizer 两次分配（占非 ASCII 名的绝大多数）
                out.appendFold((char) cp, clusterStart, i);
                continue;
            }
            String cluster = Normalizer.normalize(source.substring(clusterStart, i), Normalizer.Form.NFC);
            for (int k = 0; k < cluster.length(); k++) {
                out.appendFold(cluster.charAt(k), clusterStart, i);
            }
        }
        return new SearchFold(out.text(), source, out.starts(), out.ends(), false);
    }

    /**
     * 单码位是否可以跳过 NFC：这些字符本身没有规范分解（不会与别的字符合成），
     * 归一化结果就是它自己。范围取常见的几段，宁缺勿滥——不在范围内的一律走正规化。
     */
    private static boolean nfcStable(char c) {
        if (c < 0x20) {
            return false;
        }
        if (c <= 0x7E) {
            return true;
        }
        if (c < 0xA0) {
            return false;
        }
        if (c <= 0xFF) {
            // ß 虽要折叠，但 NFC 不会改变它，仍可跳过正规化
            return true;
        }
        return (c >= 0x3040 && c <= 0x30FF)
                || (c >= 0x3400 && c <= 0x4DBF)
                || (c >= 0x4E00 && c <= 0x9FFF)
                || (c >= 0xAC00 && c <= 0xD7A3)
                || (c >= 0x3001 && c <= 0x303E);
    }

    /** 组合类字符 / 变体选择符 / ZWJ：与前一字符同属一个簇 */
    private static boolean isJoiner(int cp) {
        int type = Character.getType(cp);
        return type == Character.NON_SPACING_MARK
                || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK
                || (cp >= 0xFE00 && cp <= 0xFE0F)
                || (cp >= 0xE0100 && cp <= 0xE01EF)
                || cp == 0x200D;
    }

    /** 全角 ASCII（U+FF01..U+FF5E）与全角空格转半角，其余原样 */
    private static char widthFold(char c) {
        if (c >= 0xFF01 && c <= 0xFF5E) {
            return (char) (c - 0xFEE0);
        }
        if (c == 0x3000) {
            return ' ';
        }
        return c;
    }

    /**
     * 简单大小写折叠：先处理几个「折叠后长度变化」的特例，其余走单字符小写。
     * İ（土耳其大写 I）小写成 i+组合点，必须拍平为 i；ß/ẞ 按 Unicode 折叠为 ss；
     * 希腊词尾 ς 归一到 σ，避免同一单词因位置写法搜不到。
     *
     * <p>常见字符直接 append {@code char}，不再为每个字符造一个 {@code String}。
     */
    private static final class FoldOut {
        private final StringBuilder sb;
        private int[] starts;
        private int[] ends;
        private int n;

        FoldOut(int capacity) {
            sb = new StringBuilder(capacity);
            starts = new int[capacity + 4];
            ends = new int[capacity + 4];
        }

        void appendFold(char c, int start, int end) {
            switch (c) {
                case 0x0130:
                    append('i', start, end);
                    return;
                case 0x00DF:
                case 0x1E9E:
                    append('s', start, end);
                    append('s', start, end);
                    return;
                case 0x03C2:
                    append('σ', start, end);
                    return;
                default:
                    append(Character.toLowerCase(widthFold(c)), start, end);
            }
        }

        private void append(char c, int start, int end) {
            if (n == starts.length) {
                int size = n * 2;
                int[] biggerStarts = new int[size];
                int[] biggerEnds = new int[size];
                System.arraycopy(starts, 0, biggerStarts, 0, n);
                System.arraycopy(ends, 0, biggerEnds, 0, n);
                starts = biggerStarts;
                ends = biggerEnds;
            }
            starts[n] = start;
            ends[n] = end;
            n++;
            sb.append(c);
        }

        String text() {
            return sb.toString();
        }

        int[] starts() {
            int[] out = new int[n];
            System.arraycopy(starts, 0, out, 0, n);
            return out;
        }

        int[] ends() {
            int[] out = new int[n];
            System.arraycopy(ends, 0, out, 0, n);
            return out;
        }
    }
}
