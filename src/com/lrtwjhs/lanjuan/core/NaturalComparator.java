package com.lrtwjhs.lanjuan.core;

import java.text.Collator;
import java.util.Comparator;
import java.util.Locale;

/**
 * 自然名排序：数字段按数值比较（文件2 在 文件10 之前），中文按拼音序。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class NaturalComparator implements Comparator<String> {

    private final Collator collator;

    public NaturalComparator() {
        collator = Collator.getInstance(Locale.CHINA);
        collator.setStrength(Collator.PRIMARY);
    }

    public NaturalComparator(Collator collator) {
        this.collator = collator;
        collator.setStrength(Collator.PRIMARY);
    }

    /** 比较两个名字，忽略大小写 */
    public static int compareNames(String a, String b) {
        return new NaturalComparator().compare(a == null ? "" : a, b == null ? "" : b);
    }

    @Override
    public int compare(String left, String right) {
        String a = left == null ? "" : left;
        String b = right == null ? "" : right;
        int i = 0;
        int j = 0;
        while (i < a.length() && j < b.length()) {
            char ca = a.charAt(i);
            char cb = b.charAt(j);
            if (isDigit(ca) && isDigit(cb)) {
                int si = i;
                int sj = j;
                while (i < a.length() && isDigit(a.charAt(i))) {
                    i++;
                }
                while (j < b.length() && isDigit(b.charAt(j))) {
                    j++;
                }
                String na = trimLeadingZeros(a.substring(si, i));
                String nb = trimLeadingZeros(b.substring(sj, j));
                if (na.length() != nb.length()) {
                    return na.length() < nb.length() ? -1 : 1;
                }
                int cmp = na.compareTo(nb);
                if (cmp != 0) {
                    return cmp;
                }
                continue;
            }
            int si = i;
            int sj = j;
            while (i < a.length() && !isDigit(a.charAt(i))) {
                i++;
            }
            while (j < b.length() && !isDigit(b.charAt(j))) {
                j++;
            }
            int cmp = collator.compare(a.substring(si, i), b.substring(sj, j));
            if (cmp != 0) {
                return cmp;
            }
        }
        return Integer.compare(a.length() - i, b.length() - j);
    }

    private static String trimLeadingZeros(String digits) {
        int k = 0;
        while (k < digits.length() - 1 && digits.charAt(k) == '0') {
            k++;
        }
        return digits.substring(k);
    }

    private static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }
}
