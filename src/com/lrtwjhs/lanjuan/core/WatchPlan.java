package com.lrtwjhs.lanjuan.core;

import java.util.List;

/**
 * 监听深度与目录剪枝口径（纯 Java，供 JVM 测试）。
 *
 * <p>inotify 不递归：挂一个目录只能收到<b>其直接子项</b>的增删改名。所以「监听哪些目录」
 * 就等于「能感知到哪一层的改动」。
 *
 * <p>本类只回答两个问题，都跟文件系统无关，可脱离 Android 单测：
 * <ul>
 *   <li>{@link #accept(String)}——这个目录值不值得挂（剪掉私有、隐藏、内部目录）；</li>
 *   <li>{@link #depthOf(String, List)}——它相对存储根在第几层，用于卡 {@link #MAX_DEPTH}。</li>
 * </ul>
 *
 * <p>为什么要有深度上限：一次解压就能瞬间造出成千上万个深层目录，若来者皆挂，
 * 预算会被一堆没人看的目录吃光，真正要紧的热目录反而挂不上。上限之外的变化
 * 由启动校准与手动重扫兜底。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class WatchPlan {

    /**
     * 存储根之下最多常驻几层。
     *
     * <p>0 = 存储根本身，1 = 一级热目录（DCIM、Download…），2 = 二级目录（DCIM/Camera 这一层）。
     * 到 2 层才看得见「相机拍完照片」「下载任务落到子文件夹」这类最常见的外部写入；
     * 再往下靠浏览补挂（LRU）与重扫，不值得常驻。
     */
    public static final int MAX_DEPTH = 2;

    /** 白名单热目录允许再下一层（第 3 层），其余目录仍卡在 {@link #MAX_DEPTH} */
    public static final int MAX_HOT_DEPTH = MAX_DEPTH + 1;

    /**
     * 值得多挂一层的一级目录名。
     *
     * <p>DCIM、Download 这类目录的「二级目录」才是真正的写入落点
     * （{@code DCIM/Camera}、{@code Download/微信}），再往下一层是日期/会话子目录，
     * 外部清空相册、清缓存时最常整目录删掉的就是这一层。只对这几个热目录下探，
     * 而不是全局放开：一次解压能造出成千上万个深层目录，全部常驻会把预算吃光。
     */
    private static final String[] HOT_DIRS = {
            "DCIM", "Pictures", "Download", "Documents", "Music", "Movies", "Recordings", "Tencent"
    };

    private WatchPlan() {
    }

    /**
     * 该路径是否允许常驻挂载：深度 ≤ {@link #MAX_DEPTH}，或深度 3 且属于白名单热目录。
     *
     * @return 不在任何存储根之下时返回 {@code false}
     */
    public static boolean allowedDepth(String path, List<String> roots) {
        int depth = depthOf(path, roots);
        if (depth < 0) {
            return false;
        }
        if (depth <= MAX_DEPTH) {
            return true;
        }
        return depth == MAX_HOT_DEPTH && isHot(path, roots);
    }

    /** 路径是否落在白名单热目录（只看存储根之下第一段） */
    public static boolean isHot(String path, List<String> roots) {
        if (roots == null) {
            return false;
        }
        for (String root : roots) {
            if (root == null || root.isEmpty() || !under(path, root)) {
                continue;
            }
            String first = firstSegmentAfter(path, root.length());
            if (first == null) {
                continue;
            }
            for (String hot : HOT_DIRS) {
                if (hot.equalsIgnoreCase(first)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String firstSegmentAfter(String path, int from) {
        int start = from;
        while (start < path.length() && path.charAt(start) == '/') {
            start++;
        }
        int end = path.indexOf('/', start);
        if (end < 0) {
            end = path.length();
        }
        return end > start ? path.substring(start, end) : null;
    }

    /**
     * 该目录是否值得常驻监听。
     *
     * <p>三类目录一律不挂：
     * <ul>
     *   <li>{@code Android/data}、{@code Android/obb}——应用私有，浏览不到也没有索引价值；</li>
     *   <li>任何一段以 {@code .} 开头的隐藏目录——含本应用的 {@code .lanjuan_trash} /
     *       {@code .lanjuan_txn}，挂它们只会让自家删除动作反复触发自己；</li>
     *   <li>空路径与根路径 {@code /}。</li>
     * </ul>
     */
    public static boolean accept(String path) {
        if (path == null || path.isEmpty() || path.equals("/")) {
            return false;
        }
        // 私有目录：用 /路径段 的形式比，避免 "/Android/database" 这种同名前缀被误伤
        if (containsSegmentPair(path, "/Android/data") || containsSegmentPair(path, "/Android/obb")) {
            return false;
        }
        int start = 0;
        int length = path.length();
        while (start <= length) {
            int end = path.indexOf('/', start);
            if (end < 0) {
                end = length;
            }
            if (end > start && path.charAt(start) == '.') {
                return false;
            }
            start = end + 1;
        }
        return true;
    }

    /**
     * 相对存储根的深度：根本身 0、一级子目录 1、二级 2。
     *
     * @return 不在任何根之下时返回 {@code -1}
     */
    public static int depthOf(String path, List<String> roots) {
        if (path == null || roots == null) {
            return -1;
        }
        int best = -1;
        for (String root : roots) {
            if (root == null || root.isEmpty() || !under(path, root)) {
                continue;
            }
            int depth = countSegments(path, root.length());
            if (best < 0 || depth < best) {
                best = depth;
            }
        }
        return best;
    }

    /** path 是否等于 root 或位于 root 之内（按目录边界比，{@code /a/DC} 不算在 {@code /a/DCIM} 内） */
    private static boolean under(String path, String root) {
        if (path.equals(root)) {
            return true;
        }
        return path.length() > root.length()
                && path.startsWith(root)
                && path.charAt(root.length()) == '/';
    }

    /** 数从 {@code from} 起有几段（跳过重复斜杠，末尾斜杠不算段） */
    private static int countSegments(String path, int from) {
        int count = 0;
        boolean inSegment = false;
        for (int i = from; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '/') {
                inSegment = false;
            } else if (!inSegment) {
                inSegment = true;
                count++;
            }
        }
        return count;
    }

    /** 判断 path 是否含有 {@code pair} 这一段相邻的两级（如 /Android/data） */
    private static boolean containsSegmentPair(String path, String pair) {
        int index = path.indexOf(pair);
        while (index >= 0) {
            int end = index + pair.length();
            // 起点必须是 /（本身就是），末尾要么到头、要么是 /
            if (end == path.length() || path.charAt(end) == '/') {
                return true;
            }
            index = path.indexOf(pair, index + 1);
        }
        return false;
    }
}
