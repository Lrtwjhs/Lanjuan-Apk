package com.lrtwjhs.lanjuan.core;

import java.io.File;

/**
 * 撤销方向的改名：把「已经搬走的项」放回原处，两个坑一起堵。
 *
 * <p>为什么要单独成一个类：{@code File.renameTo} 在撤销场景里有两副面孔，
 * 两个都会被静默接受——
 * <ol>
 *   <li><b>失败只返回 false</b>。旧代码用 {@code //noinspection} 吞掉返回值，
 *       于是 {@link Tx#rollback()} 认为「没抛异常 = 撤销成功」，界面报
 *       「已全部还原」而文件根本没动（2026-10-31 实测：文件仍滞留在回收站）。</li>
 *   <li><b>成功时会覆盖目标</b>。POSIX 的 rename 是原子替换：目标位置若已被别的东西
 *       占住（相机正在写同名文件、同步工具刚落地一个、用户手快新建了一个），
 *       rename 成功返回 true，而那个「别的东西」被静默吃掉，谁也不知道。</li>
 * </ol>
 *
 * <p>本类把两种情况都变成可判定的结果：目标被占一律不动手，交由调用方决定
 * 「算失败、提示手动核对」。{@code Trash.uniqueRestoreTarget} 的注释早就写明了
 * rename 会覆盖这个事实并防住了恢复方向，这里补的是撤销方向。
 *
 * <p>纯 {@code java.io}，不依赖 Android，可被 JVM 测试直接覆盖。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class SafeRename {

    /**
     * 失败原因前缀：目标位置已有别的东西。调用方据此把失败翻译成「重名」而不是
     * 「无写入权限」，也避免依赖整串文案去比字符串。
     */
    public static final String REASON_OCCUPIED = "原位置已被占用";

    private SafeRename() {
    }

    /**
     * 把 {@code from} 放回 {@code to}。
     *
     * <p>三道判定，任一不过就原样返回、<b>一个字节都不动</b>：
     * <ul>
     *   <li>{@code from} 不在了：状态已被别人改过，假装成功只会掩盖问题；</li>
     *   <li>{@code to} 已被占用：绝不覆盖，那是别人的文件；</li>
     *   <li>rename 返回 false：权限 / 占用 / 跨卷，如实算失败。</li>
     * </ul>
     *
     * @return {@code null} 表示已成功放回；否则是失败原因（可直接拼进提示或异常）
     */
    public static String back(File from, File to) {
        if (from == null || to == null) {
            return "路径为空";
        }
        if (from.getAbsolutePath().equals(to.getAbsolutePath())) {
            // 原地不动就是目标状态，没有可撤的事
            return null;
        }
        if (!from.exists()) {
            return "待放回的项已不在：" + from.getAbsolutePath();
        }
        if (to.exists()) {
            // 这里就是「静默覆盖」的闸门：宁可报失败让人去看一眼，也不能吃掉目标
            return REASON_OCCUPIED + "：" + to.getAbsolutePath();
        }
        if (!from.renameTo(to)) {
            return "改名失败：" + from.getAbsolutePath() + " → " + to.getAbsolutePath();
        }
        return null;
    }

    /**
     * {@link #back} 的严格版：失败即抛异常，供 {@link Tx#onRollback} 登记的撤销动作使用。
     *
     * <p>{@link Tx} 只按「有没有抛」判定撤销成败，所以撤销动作里不能只是检查返回值。
     *
     * @throws IllegalStateException 没能放回原处
     */
    public static void backOrThrow(File from, File to) {
        String why = back(from, to);
        if (why != null) {
            throw new IllegalStateException(why);
        }
    }
}
