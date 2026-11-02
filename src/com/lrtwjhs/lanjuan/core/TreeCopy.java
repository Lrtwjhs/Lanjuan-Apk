package com.lrtwjhs.lanjuan.core;

import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * 递归复制的单一实现：复制/移动与跨卷移动撤销共用同一套算法。
 *
 * <p>为什么必须只有一份：这段逻辑原先在 {@code FileOps} 与 {@code MoveRestore} 各写了一遍，
 * 两份的失败判定悄悄分了叉——{@code FileOps} 有长度校验和取消检查，{@code MoveRestore} 没有。
 * 修一处漏一处，正是数据安全类缺陷的温床。现在算法只有这里一份，两个调用方各自只提供
 * 可选的进度回调（{@link Step}），行为不可能再分叉。
 *
 * <p>核心约定：<b>{@code listFiles()} 返回 null 一律算失败，绝不当成空目录。</b>
 * 目录读不动（无权限、卷卸载、FUSE 抖动）时 {@code listFiles()} 给 null，而真正的空目录给的是
 * 长度为 0 的数组。旧实现把 null 当空目录，于是：
 * <ul>
 *   <li>复制场景——提示「已复制 1 项」，用户去目标目录只看到一个空文件夹，原文件里有什么
 *       一样都没拷过来；</li>
 *   <li>跨卷移动撤销场景——更糟，撤销流程判定「副本已成功还原」后会删掉目标上的完整副本，
 *       结果两边一个是空壳、一个被删掉，<b>数据真的没了</b>。</li>
 * </ul>
 * 返回 false 时上层会保留副本并如实汇报「需手动核对」，那是唯一安全的结果。
 *
 * <p>纯 {@code java.io}，不依赖 Android，桌面 JVM 测试可直接覆盖。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class TreeCopy {

    /** 进度与取消回调；两个方法都允许被高频调用，实现须轻量。传 null 表示不关心 */
    public interface Step {
        /** 是否已被取消 */
        boolean cancelled();

        /** 完成一个节点 */
        void step(String name);
    }

    private TreeCopy() {
    }

    /**
     * 把 {@code source} 复制到 {@code target}。
     *
     * <p>已存在的目标目录按「合并」处理（沿用旧行为：往里面继续拷），不删除目标里的既有内容。
     *
     * @return false 表示没拷完——调用方必须清理半成品，且绝不能认为复制成功
     */
    public static boolean copy(File source, File target, Step step) {
        if (source == null || target == null) {
            return false;
        }
        if (step != null && step.cancelled()) {
            return false;
        }
        if (source.isDirectory()) {
            if (!target.exists() && !target.mkdirs()) {
                return false;
            }
            File[] children = source.listFiles();
            if (children == null) {
                // 目录在、内容读不出：源本身没问题不代表拷全了，必须算失败
                return false;
            }
            for (File child : children) {
                if (!copy(child, new File(target, child.getName()), step)) {
                    return false;
                }
            }
            //noinspection ResultOfMethodCallIgnored
            target.setLastModified(source.lastModified());
            if (step != null) {
                step.step(source.getName());
            }
            return true;
        }
        if (!copyFile(source, target, step)) {
            return false;
        }
        if (step != null) {
            step.step(source.getName());
        }
        return true;
    }

    /** 单个文件复制：写入后比对长度，只写了半截（配额、短写、IO 抖动）一律算失败 */
    public static boolean copyFile(File source, File target, Step step) {
        FileInputStream in = null;
        FileOutputStream out = null;
        boolean success = false;
        try {
            in = new FileInputStream(source);
            out = new FileOutputStream(target);
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (step != null && step.cancelled()) {
                    return false;
                }
                out.write(buffer, 0, read);
            }
            out.flush();
            if (target.length() != source.length()) {
                return false;
            }
            //noinspection ResultOfMethodCallIgnored
            target.setLastModified(source.lastModified());
            success = true;
            return true;
        } catch (IOException e) {
            return false;
        } finally {
            closeQuietly(in);
            closeQuietly(out);
            if (!success) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
        }
    }

    /**
     * 递归删除，返回实际删掉的条目数。
     *
     * <p>目录读不动时（{@code listFiles()} 为 null）只尝试删掉目录本身——非空目录删不掉，
     * 于是残留下来，调用方凭 {@code exists()} 就能发现没删净。这里不做「读不出就跳过」的
     * 特殊处理：跳过会让上面的 {@code exists()} 判定误以为已经删完。
     */
    public static int deleteTree(File file) {
        int count = 0;
        if (file == null) {
            return 0;
        }
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    count += deleteTree(child);
                }
            }
        }
        return file.delete() ? count + 1 : count;
    }

    private static void closeQuietly(Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (IOException ignored) {
            }
        }
    }
}
