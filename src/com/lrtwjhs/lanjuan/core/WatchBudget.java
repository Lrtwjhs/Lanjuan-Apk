package com.lrtwjhs.lanjuan.core;

import java.util.Iterator;
import java.util.LinkedHashSet;

/**
 * 监听预算（纯 Java，供 JVM 测试）：决定 512 个 inotify watch 该给谁。
 *
 * <p>两类监听：
 * <ul>
 *   <li><b>基础集</b>（存储根 + 一级热目录）——常驻，永不驱逐；</li>
 *   <li><b>浏览集</b>（用户当前打开的目录）——LRU，超预算时淘汰最久没浏览的那个。</li>
 * </ul>
 *
 * <p>只挂「浏览目录本身」不挂子目录：inotify 监听一个目录就能收到<b>其直接子项</b>的
 * 增删改名，而用户在文件页看到的正是当前目录的直接子项——这是唯一能亲眼看见的实时性。
 * 深层变化本来就有启动校准、一级热目录与三天兜底，为它翻倍消耗预算不划算。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class WatchBudget {

    private final int max;
    private final LinkedHashSet<String> pinned = new LinkedHashSet<>();
    private final LinkedHashSet<String> browsed = new LinkedHashSet<>();

    public WatchBudget(int max) {
        this.max = Math.max(1, max);
    }

    /** 登记基础监听，永不驱逐 */
    public synchronized void pin(String path) {
        if (path != null && !path.isEmpty()) {
            pinned.add(path);
        }
    }

    public synchronized boolean isPinned(String path) {
        return path != null && pinned.contains(path);
    }

    public synchronized boolean isWatched(String path) {
        return path != null && (pinned.contains(path) || browsed.contains(path));
    }

    public synchronized int size() {
        return pinned.size() + browsed.size();
    }

    /**
     * 登记一次浏览（同时刷新它的 LRU 位置）。
     *
     * @return 为腾出预算需要摘掉的路径；{@code null} 表示无需腾位。
     *         若容量已被基础集占满、连一个浏览项都放不下，则不登记且返回 {@code null}
     *         （调用方用 {@link #isWatched} 判断是否登记成功）。
     */
    public synchronized String touchBrowse(String path) {
        if (path == null || path.isEmpty() || pinned.contains(path)) {
            return null;
        }
        browsed.remove(path);
        browsed.add(path);
        if (pinned.size() + browsed.size() <= max) {
            return null;
        }
        Iterator<String> it = browsed.iterator();
        while (it.hasNext()) {
            String victim = it.next();
            if (!victim.equals(path)) {
                it.remove();
                return victim;
            }
        }
        // 只剩刚加的这个：基础集已经吃满预算，拒绝登记
        browsed.remove(path);
        return null;
    }

    /** 目录被删或监听失败时清账 */
    public synchronized void forget(String path) {
        if (path == null) {
            return;
        }
        browsed.remove(path);
        pinned.remove(path);
    }

    public synchronized void clear() {
        pinned.clear();
        browsed.clear();
    }
}
