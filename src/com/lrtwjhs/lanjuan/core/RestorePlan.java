package com.lrtwjhs.lanjuan.core;

import java.io.File;

/**
 * 「放回原处」的预检分类，回收站单条与批量共用，判定与恢复行为一一对应：
 *
 * <ul>
 *   <li><b>重名</b>（{@link #DUP}）——原位置父目录存在但同名项已占，继续将按 (1)、(2) 递增命名，
 *       不会覆盖已有文件（对应 {@code Trash.restore} 的 {@code uniqueRestoreTarget}）；</li>
 *   <li><b>重建目录</b>（{@link #REBUILD}）——原目录结构已不存在，继续将重新创建原目录结构
 *       （对应 {@code restore} 里的 {@code parent.mkdirs()}）；</li>
 *   <li><b>无原位置</b>（{@link #NO_PLACE}）——孤儿记录或原路径不可解析，继续将放置在所在存储根目录
 *       （对应 {@code restoreOrphan} / {@code parent == null} 分支）。</li>
 * </ul>
 *
 * <p>三类<b>互斥</b>，判定顺序即取值顺序：父目录都不存在时谈不上重名（重建出来的目录必然没有同名），
 * 所以 {@link #REBUILD} 优先于 {@link #DUP}。列表展示也按此值升序稳定排序——
 * 用户定案（2026-10-30）：重 → 创 → 无原位置依次置顶，正常项（{@link #NORMAL}）随后。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class RestorePlan {

    /** 重名：父目录在，同名项已占 */
    public static final int DUP = 0;
    /** 原目录结构不存在，需要重建 */
    public static final int REBUILD = 1;
    /** 无原位置：孤儿记录或路径不可解析 */
    public static final int NO_PLACE = 2;
    /** 正常：可直接放回原处 */
    public static final int NORMAL = 9;

    private RestorePlan() {
    }

    /**
     * 判定一条回收站记录的类别。
     *
     * @param orphan 是否为孤儿记录（查无原始路径元数据）
     * @param target 按原路径构造的目标文件；孤儿或路径为空时传 null
     */
    public static int classify(boolean orphan, File target) {
        if (orphan || target == null) {
            return NO_PLACE;
        }
        File parent = target.getParentFile();
        if (parent == null) {
            // 原路径不可解析：restore 同样无从还原，只能落到存储根目录
            return NO_PLACE;
        }
        // 判据只有一条：能不能直接放回原处。父路径「存在但不是目录」时，那个位置的
        // 「目录」确实已经不在了（占着的是个同名文件），与「目录被整个删掉」是同一件事，
        // 因此同归重建类——不单列一类（用户定案 2026-10-31）。
        //
        // 重建可能失败（mkdirs 建不出来，底层 ENOTDIR），但那是执行结果，和存储满、
        // 卷只读、权限不足一样，不该拿来做分类维度；失败由恢复流程如实告知
        // （「恢复失败，文件仍保留在回收站」，具体原因进 logcat）。
        //
        // 旧写法只看 exists()，于是这种项被标成「正常」，用户点恢复才发现失败，
        // 且事先没有任何提示。
        if (!parent.exists() || !parent.isDirectory()) {
            return REBUILD;
        }
        return target.exists() ? DUP : NORMAL;
    }

    /** 带签（有提示）的项数：重 + 重建 + 无原位置 */
    public static int flagged(int dup, int rebuild, int noPlace) {
        return dup + rebuild + noPlace;
    }

    /**
     * 路径深度 = 段数。{@code /a/b} 是 2，{@code /a} 是 1。
     * 空路径或 null 记 0（排最前，交给上层按「无原位置」处理）。
     */
    public static int depthOf(String path) {
        if (path == null || path.isEmpty()) {
            return 0;
        }
        int depth = 0;
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if ((c == '/' || c == '\\') && i > 0 && path.charAt(i - 1) != c) {
                depth++;
            }
        }
        return depth + 1;
    }

    /**
     * 按原路径深度比较：浅的先放回。
     *
     * <p>为什么必须是这个顺序：同批里既删了父目录、又删了它的子目录时，回收站是扁平的
     * （两条独立记录）。若子目录先回，它的父目录会被 {@code mkdirs} 凭空造出来，
     * 等真正的父目录回来时目标已存在，只能改名成「a (恢复)」——一棵树被打散成两棵。
     * 父目录先回就没有这个问题：子目录的目标位置本就在。
     */
    public static int compareByDepth(String a, String b) {
        return Integer.compare(depthOf(a), depthOf(b));
    }
}
