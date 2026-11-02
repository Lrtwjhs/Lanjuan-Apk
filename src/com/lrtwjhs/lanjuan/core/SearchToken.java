package com.lrtwjhs.lanjuan.core;

/**
 * 检索取消令牌（纯 Java，供 JVM 测试）。
 *
 * <p>输入框每变一次就作废上一条查询：旧线程在扫描循环里每
 * {@link SearchEngine#TOKEN_CHECK_EVERY} 条读一次 {@link #isStale()}，过期立即返回，
 * 不必把几十万条跑完才让位——省的是 CPU 与电量，不是正确性。
 *
 * <p>约定：被取消的检索返回的是<b>部分结果、未排序</b>，调用方必须按自己的
 * generation 丢弃它，不得直接上屏。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class SearchToken {

    private volatile boolean cancelled;

    public void cancel() {
        cancelled = true;
    }

    public boolean isStale() {
        return cancelled;
    }
}
