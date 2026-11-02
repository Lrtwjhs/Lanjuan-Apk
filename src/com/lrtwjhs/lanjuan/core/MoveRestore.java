package com.lrtwjhs.lanjuan.core;

import java.io.File;

/**
 * 跨卷移动的撤销：把「副本已拷到目标、源已被删掉（可能只删了一半）」恢复成原样。
 *
 * <p>为什么要单独成一个类：这段逻辑原先在内联的撤销回调里，判断是
 * {@code if (!source.exists()) 拷回}——它假设源「要么完整、要么不存在」，漏了第三种真实状态：
 * 跨卷移动是先 {@code copyTree} 再 {@code deleteTree(source)}，删除中途失败（权限、IO 抖动）
 * 会让源变成<b>残骸</b>。此时 {@code exists()} 为真、拷回被跳过，紧接着删掉完整副本，
 * 用户拿到的就是「半截源、零副本」——数据真的没了。
 *
 * <p>复制算法本身不在这里：统一走 {@link TreeCopy}，与复制/移动共用一份实现。
 * 早先这里自带一份，比 {@code FileOps} 那份少了长度校验与取消检查，两处行为悄悄分叉；
 * 其中一处的「{@code listFiles()} 返回 null 当空目录」会让本类在撤销时删掉完整副本，
 * 是真正丢数据的路径，所以两份必须合一。
 *
 * <p>纯 {@code java.io}，不依赖 Android，可被 JVM 测试直接覆盖（见 CoreTests#testMoveRestore）。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class MoveRestore {

    private MoveRestore() {
    }

    /**
     * 把 {@code dst} 上的完整副本恢复回 {@code source} 的位置。
     *
     * <p>顺序是「<b>先清残骸 → 再拷回 → 成功后</b>才删副本」：
     * <ul>
     *   <li>不回滚残骸直接拷：新旧文件混在一棵树下，看着成功、内容对不上；</li>
     *   <li>拷回前就删副本：一旦拷回失败就两边都没了。</li>
     * </ul>
     *
     * @return {@code true} 表示源已完整恢复且副本已清掉；
     *         {@code false} 表示恢复不成，此刻<b>副本被刻意保留</b>，调用方必须如实汇报
     *         「需手动核对」，绝不能当成功
     */
    public static boolean restore(File dst, File source) {
        if (dst == null || source == null || !dst.exists()) {
            // 副本都不在（已被人删掉/移走）：无处可恢复
            return false;
        }
        if (dst.getAbsolutePath().equals(source.getAbsolutePath())) {
            return true;
        }
        TreeCopy.deleteTree(source);
        boolean copied = TreeCopy.copy(dst, source, null);
        if (copied) {
            TreeCopy.deleteTree(dst);
        }
        return copied;
    }

    /** 递归删除，与 {@link TreeCopy#deleteTree} 同一实现（保留入口供测试直接调用） */
    static int deleteTree(File file) {
        return TreeCopy.deleteTree(file);
    }

    /** 递归复制，与 {@link TreeCopy#copy} 同一实现（保留入口供测试直接调用） */
    static boolean copyTree(File source, File target) {
        return TreeCopy.copy(source, target, null);
    }
}
