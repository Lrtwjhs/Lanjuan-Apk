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
 * <p>纯 Java，无 Android 依赖，可直接 JVM 单测。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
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
        if (isPlainAscii(source)) {
            String folded = lowerAscii(source);
            return new SearchFold(folded, source, null, null, true);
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

    /** 整串是否只由 ASCII 可见字符组成：大小写映射一一对应，可直接走快路径 */
    private static boolean isPlainAscii(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 || c > 0x7E) {
                return false;
            }
        }
        return true;
    }

    private static String lowerAscii(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) >= 'A' && s.charAt(i) <= 'Z') {
                return s.toLowerCase(Locale.ROOT);
            }
        }
        return s;
    }

    private static SearchFold foldClusters(String source) {
        StringBuilder sb = new StringBuilder(source.length());
        int[] starts = new int[source.length() + 4];
        int[] ends = new int[source.length() + 4];
        int out = 0;
        int i = 0;
        while (i < source.length()) {
            int clusterStart = i;
            int cp = Character.codePointAt(source, i);
            i += Character.charCount(cp);
            // 组合附标、变体选择符、ZWJ 跟着基字符走，NFC 才有机会把 NFD 合成回来
            while (i < source.length()) {
                int next = Character.codePointAt(source, i);
                if (isJoiner(next)) {
                    i += Character.charCount(next);
                } else {
                    break;
                }
            }
            String cluster = Normalizer.normalize(source.substring(clusterStart, i), Normalizer.Form.NFC);
            for (int k = 0; k < cluster.length(); k++) {
                String mapped = specialFold(widthFold(cluster.charAt(k)));
                for (int m = 0; m < mapped.length(); m++) {
                    if (out == starts.length) {
                        starts = grow(starts, out);
                        ends = grow(ends, out);
                    }
                    starts[out] = clusterStart;
                    ends[out] = i;
                    out++;
                }
                sb.append(mapped);
            }
        }
        return new SearchFold(sb.toString(), source, shrink(starts, out), shrink(ends, out), false);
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
     */
    private static String specialFold(char c) {
        switch (c) {
            case 0x0130:
                return "i";
            case 0x00DF:
            case 0x1E9E:
                return "ss";
            case 0x03C2:
                return "σ";
            default:
                return String.valueOf(Character.toLowerCase(c));
        }
    }

    private static int[] grow(int[] array, int size) {
        int[] bigger = new int[size * 2];
        System.arraycopy(array, 0, bigger, 0, size);
        return bigger;
    }

    private static int[] shrink(int[] array, int size) {
        int[] out = new int[size];
        System.arraycopy(array, 0, out, 0, size);
        return out;
    }
}
