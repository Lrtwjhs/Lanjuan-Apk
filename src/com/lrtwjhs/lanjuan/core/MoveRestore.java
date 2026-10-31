package com.lrtwjhs.lanjuan.core;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * 跨卷移动的撤销：把「副本已拷到目标、源已被删掉（可能只删了一半）」恢复成原样。
 *
 * <p>为什么要单独成一个类：这段逻辑原先在内联的撤销回调里，判断是
 * {@code if (!source.exists()) 拷回}——它假设源「要么完整、要么不存在」，漏了第三种真实状态：
 * 跨卷移动是先 {@code copyTree} 再 {@code deleteTree(source)}，删除中途失败（权限、IO 抖动）
 * 会让源变成<b>残骸</b>。此时 {@code exists()} 为真、拷回被跳过，紧接着删掉完整副本，
 * 用户拿到的就是「半截源、零副本」——数据真的没了。
 *
 * <p>纯 {@code java.io}，不依赖 Android，可被 JVM 测试直接覆盖（见 CoreTests#testMoveRestore）。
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
        deleteTree(source);
        boolean copied = copyTree(dst, source);
        if (copied) {
            deleteTree(dst);
        }
        return copied;
    }

    /** 递归删除，返回实际删掉的条目数（与 FileOps.deleteTree 同算法，失败静默） */
    static int deleteTree(File file) {
        int count = 0;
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

    /** 递归复制，任一层失败立即返回 false（已写出的半成品留给上层清理） */
    static boolean copyTree(File source, File target) {
        if (source.isDirectory()) {
            if (!target.exists() && !target.mkdirs()) {
                return false;
            }
            File[] children = source.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (!copyTree(child, new File(target, child.getName()))) {
                        return false;
                    }
                }
            }
            //noinspection ResultOfMethodCallIgnored
            target.setLastModified(source.lastModified());
            return true;
        }
        return copyFile(source, target);
    }

    private static boolean copyFile(File source, File target) {
        FileInputStream in = null;
        FileOutputStream out = null;
        boolean ok = false;
        try {
            in = new FileInputStream(source);
            out = new FileOutputStream(target);
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.flush();
            // 长度不符 = 只写了半截：恢复出来的东西不能算「源已完整恢复」，
            // 否则上层会把副本当废物删掉，两边都不完整
            if (target.length() != source.length()) {
                return false;
            }
            //noinspection ResultOfMethodCallIgnored
            target.setLastModified(source.lastModified());
            ok = true;
            return true;
        } catch (IOException e) {
            return false;
        } finally {
            closeQuietly(in);
            closeQuietly(out);
            if (!ok) {
                //noinspection ResultOfMethodCallIgnored
                target.delete();
            }
        }
    }

    private static void closeQuietly(java.io.Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (IOException ignored) {
            }
        }
    }
}
