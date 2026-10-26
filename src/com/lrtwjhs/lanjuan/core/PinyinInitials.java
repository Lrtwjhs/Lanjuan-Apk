package com.lrtwjhs.lanjuan.core;

import java.io.UnsupportedEncodingException;

/**
 * 拼音首字母：借助 GB2312 一级字库按拼音排序的特性，用 23 个边界字定位声母。
 * 支持「文件」→ wj、「测试」→ cs 这类首字母检索，无需外置词库。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class PinyinInitials {

    private static final String BOUNDARY = "啊芭擦搭蛾发噶哈击喀垃妈拿哦啪期然撒塌挖昔压匝";
    private static final char[] LETTERS = "abcdefghjklmnopqrstwxyz".toCharArray();
    private static final int[] CODES = new int[BOUNDARY.length()];

    static {
        for (int i = 0; i < BOUNDARY.length(); i++) {
            CODES[i] = gbkCode(BOUNDARY.charAt(i));
        }
    }

    private PinyinInitials() {
    }

    private static int gbkCode(char c) {
        try {
            byte[] bytes = String.valueOf(c).getBytes("GBK");
            if (bytes.length == 2) {
                return ((bytes[0] & 0xFF) << 8) | (bytes[1] & 0xFF);
            }
        } catch (UnsupportedEncodingException ignored) {
            // 个别精简系统没有 GBK 时静默降级为不支持拼音匹配
        }
        return -1;
    }

    /** 单字首字母；非中英文数字返回 0 */
    public static char initialOf(char c) {
        if (c >= 'a' && c <= 'z') {
            return c;
        }
        if (c >= 'A' && c <= 'Z') {
            return (char) (c + 32);
        }
        if (c >= '0' && c <= '9') {
            return c;
        }
        int code = gbkCode(c);
        if (code < 0xB0A1 || code > 0xD7F9) {
            return 0;
        }
        int index = -1;
        for (int i = 0; i < CODES.length; i++) {
            if (CODES[i] >= 0 && code >= CODES[i]) {
                index = i;
            } else {
                break;
            }
        }
        return index < 0 ? 0 : LETTERS[index];
    }

    /** 整串首字母，例如「测试文件」→ cs wj 的 cswj */
    public static String of(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = initialOf(text.charAt(i));
            if (c != 0) {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** 查询串只保留小写字母与数字，用作首字母比对 */
    public static String lettersOf(String text) {
        if (text == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = Character.toLowerCase(text.charAt(i));
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
