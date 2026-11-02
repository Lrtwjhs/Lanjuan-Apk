package com.lrtwjhs.lanjuan.core;

import java.util.ArrayDeque;

/**
 * 批量操作的撤销记账本（纯 Java，供 JVM 测试）。
 *
 * <p>为什么需要它：批量操作不是「一堆互不相干的单步」，而是一个事务——选中的 20 项里
 * 第 17 项失败时，前 16 项必须原样退回去，不能留下「成功一半」的中间态。尤其单选一个
 * 文件夹也等于一棵树，中途失败就是半棵树，所以事务语义与「选了几项」无关。
 *
 * <p>用法：每完成一步就 {@link #onRollback} 登记该步的撤销动作；整批成功则什么都不做，
 * 任一步失败就 {@link #rollback}。撤销按登记的<b>逆序</b>执行（最后做的先撤），
 * 单个撤销动作失败不得影响其余撤销——回滚已经是失败路径，不能再抛出去把后面的补救也丢了。
 *
 * <p>本类刻意不碰线程与 UI：调用方在自己的后台线程里跑，回滚完成后由它决定怎么提示。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class Tx {

    private final ArrayDeque<Runnable> undo = new ArrayDeque<>();
    private boolean rolledBack;
    private int failedUndos;

    /**
     * 登记一个撤销动作。整批成功后这些动作被丢弃，不会执行。
     *
     * <p><b>约束：动作失败必须抛异常。</b>{@link #rollback} 只按「有没有抛」判定成败——
     * 因为 {@code File.renameTo} / {@code File.delete} 失败时只是返回 {@code false}，
     * 静默忽略就会被当成撤销成功，界面报「已全部还原」而文件其实没动
     * （2026-10-31 实测：回收站搬回失败仍提示成功，那一项变成无记录的孤儿）。
     */
    public void onRollback(Runnable action) {
        if (action != null) {
            undo.push(action);
        }
    }

    /** 已登记多少步 */
    public int steps() {
        return undo.size();
    }

    public boolean isEmpty() {
        return undo.isEmpty();
    }

    /** 是否已经回滚过（防止重复回滚把已复原的东西再撤一遍） */
    public boolean rolledBack() {
        return rolledBack;
    }

    /** 回滚过程中有几个撤销动作本身失败了（调用方可据此提示「请手动核对」） */
    public int failedUndos() {
        return failedUndos;
    }

    /**
     * 逆序撤销全部已登记的步骤，并清空记账。
     *
     * @return 是否全部撤销成功；false 表示有条目没能复原，需人工核对
     */
    public boolean rollback() {
        if (rolledBack) {
            return failedUndos == 0;
        }
        rolledBack = true;
        failedUndos = 0;
        while (!undo.isEmpty()) {
            Runnable action = undo.pop();
            try {
                action.run();
            } catch (Throwable t) {
                // 回滚是失败路径，吞掉异常继续撤后面的：少撤一步比全不撤更糟
                failedUndos++;
            }
        }
        return failedUndos == 0;
    }
}
