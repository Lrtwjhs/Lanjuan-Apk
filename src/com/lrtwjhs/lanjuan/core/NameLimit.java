package com.lrtwjhs.lanjuan.core;

/**
 * 文件名长度上限：Android（Linux）的单段文件名最多 {@link #MAX_BYTES} <b>字节</b>，不是字符。
 *
 * <p>为什么要专门管这件事：App 自己的新建与改名把名字限制在 30 个字符，但用户存储里的
 * 文件不都是 App 建的——电脑拷进来的、浏览器下载的、压缩包解出来的，名字动辄一两百个字符。
 * 而回收站内要存成「13 位时间戳_原名」、暂存区存成「时间戳_序号_原名」，副本名一旦超过
 * 255 字节，{@code renameTo} 直接返回 false，用户看到的就是「删不掉」。
 *
 * <p>中文一个字 3 字节、emoji 4 字节，所以「按字符截断」不解决问题：85 个汉字就已经 255 字节。
 * 这里一律按 UTF-8 字节算，并且截断时不切断一个完整的码点（切一半会留下半个代理对，
 * 名字变成乱码方块）。
 *
 * <p>纯 Java，桌面可直接测。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class NameLimit {

    /** Android / Linux 单段文件名上限（字节） */
    public static final int MAX_BYTES = 255;

    private NameLimit() {
    }

    /** 名字的 UTF-8 字节数（emoji 等增补字符按 4 字节，与文件系统一致） */
    public static int utf8Length(String text) {
        if (text == null) {
            return 0;
        }
        int bytes = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            bytes += utf8Len(cp);
            i += Character.charCount(cp);
        }
        return bytes;
    }

    /**
     * 把名字压到 {@code maxBytes} 字节以内，尽量保住扩展名。
     *
     * <p>扩展名留在末尾：截断后的名字若丢掉 {@code .jpg}，回收站里显示成无类型文件，
     * 恢复按钮就不认它是目录还是文件了。后缀自己就超过一半预算时放弃保留，整体截断。
     */
    public static String fit(String name, int maxBytes) {
        if (name == null) {
            return "";
        }
        if (maxBytes <= 0) {
            return "";
        }
        if (utf8Length(name) <= maxBytes) {
            return name;
        }
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            String candidate = name.substring(dot);
            if (utf8Length(candidate) <= maxBytes / 2) {
                ext = candidate;
            }
        }
        return truncateUtf8(name, maxBytes - utf8Length(ext)) + ext;
    }

    /**
     * 前缀 + 名字，总长不超过 {@code maxBytes}；超了先截名字，名字截没了再截前缀。
     *
     * <p>前缀（时间戳、序号）是回收站用来防重名的，不能随手丢——丢了两个同名文件会撞在一起。
     */
    public static String withPrefix(String prefix, String name, int maxBytes) {
        String head = prefix == null ? "" : prefix;
        String body = name == null ? "" : name;
        int room = maxBytes - utf8Length(head);
        if (room <= 0) {
            return truncateUtf8(head, maxBytes);
        }
        return head + fit(body, room);
    }

    /** 按 UTF-8 字节截断，只截在完整码点边界上 */
    public static String truncateUtf8(String text, int maxBytes) {
        if (text == null || maxBytes <= 0) {
            return "";
        }
        int bytes = 0;
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            int len = utf8Len(cp);
            if (bytes + len > maxBytes) {
                break;
            }
            bytes += len;
            i += Character.charCount(cp);
        }
        return text.substring(0, i);
    }

    private static int utf8Len(int codePoint) {
        if (codePoint < 0x80) {
            return 1;
        }
        if (codePoint < 0x800) {
            return 2;
        }
        if (codePoint < 0x10000) {
            return 3;
        }
        return 4;
    }
}
