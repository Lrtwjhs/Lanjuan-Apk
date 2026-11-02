package com.lrtwjhs.lanjuan.core;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 复制 / 移动的预检：哪些项能进流程、哪些会重名。
 *
 * <p>纯 {@code java.io}，不碰 Android，桌面测试（CoreTests）可以直接跑。
 * 界面层只负责把结果画成弹窗，不再自己判重——判重规则只有这一份。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class TransferPlan {

    private TransferPlan() {
    }

    /**
     * 剔除不该进流程的项：
     * 被同批祖先覆盖的子项（父目录先搬走后它会失败）、源本来就在目标目录里（无可复制）、
     * 目标落在源自身内部（会无限嵌套）。
     */
    public static List<File> workable(List<File> sources, File targetDir) {
        List<File> out = new ArrayList<>();
        if (sources == null || targetDir == null) {
            return out;
        }
        String targetPath = targetDir.getAbsolutePath();
        for (File source : dropNested(sources)) {
            if (source == null) {
                continue;
            }
            File parent = source.getParentFile();
            if (parent != null && parent.getAbsolutePath().equals(targetPath)) {
                continue;
            }
            if (source.isDirectory() && isInside(targetDir, source)) {
                continue;
            }
            out.add(source);
        }
        return out;
    }

    /**
     * 会重名的项，两种都算：
     * <ul>
     *   <li>目标目录里已经有同名项（完整名字比较，不区分大小写——内部存储本就不区分）；</li>
     *   <li>选中项彼此同名：第 2 项落地时会变成 {@code name (1)}，用户同样看不到预告。</li>
     * </ul>
     * 注意这里比的是「完整名字」，所以文件夹 {@code abc} 与文件 {@code abc.txt} 不冲突。
     */
    public static List<File> conflicts(List<File> sources, File targetDir) {
        List<File> out = new ArrayList<>();
        if (sources == null || targetDir == null) {
            return out;
        }
        Set<String> seen = new HashSet<>();
        for (File source : sources) {
            if (source == null) {
                continue;
            }
            String key = source.getName().toLowerCase(Locale.US);
            boolean sameNameInBatch = !seen.add(key);
            boolean existsInTarget = new File(targetDir, source.getName()).exists();
            if (sameNameInBatch || existsInTarget) {
                out.add(source);
            }
        }
        return out;
    }

    /**
     * 剔除「被同批祖先覆盖」的项：同时选中 {@code /a} 与 {@code /a/b} 时只留 {@code /a}。
     *
     * <p>为什么必须剔：{@code /a} 先被搬走（移动 / 删进回收站）之后，{@code /a/b} 的源路径
     * 已经不存在，再处理它必然失败——整批事务会因此回滚，用户看到的是「莫名其妙删不掉」
     * （实测提示「删除失败：「b」移动失败，已全部还原」）。而 {@code /a/b} 本来就随
     * {@code /a} 一起走了，不存在「漏掉一项」。
     *
     * <p>只按路径前缀判断，不做 IO；返回保持原有顺序。
     */
    public static List<File> dropNested(List<File> files) {
        List<File> out = new ArrayList<>();
        if (files == null) {
            return out;
        }
        for (File file : files) {
            if (file == null) {
                continue;
            }
            boolean covered = false;
            for (File other : files) {
                if (other == null || other == file) {
                    continue;
                }
                String mine = file.getAbsolutePath();
                String theirs = other.getAbsolutePath();
                // 严格包含才算覆盖：同一路径重复选中不算（去重交给各自的 exists 判断）
                if (mine.length() > theirs.length() && isInside(file, other)) {
                    covered = true;
                    break;
                }
            }
            if (!covered) {
                out.add(file);
            }
        }
        return out;
    }

    /**
     * child 是否等于 parent 或落在 parent 之内（按绝对路径前缀判断）。
     * 同时认 {@code /} 与平台分隔符：Android 只有 {@code /}，兼容 Windows 是为了
     * 桌面 JVM 测试能覆盖到这段判断（同 {@code Trash.dirFor} 的处理）。
     */
    public static boolean isInside(File child, File parent) {
        String childPath = child.getAbsolutePath();
        String parentPath = parent.getAbsolutePath();
        return childPath.equals(parentPath)
                || childPath.startsWith(parentPath + "/")
                || childPath.startsWith(parentPath + "\\");
    }
}
