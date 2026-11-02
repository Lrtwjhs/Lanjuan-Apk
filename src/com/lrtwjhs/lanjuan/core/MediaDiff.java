package com.lrtwjhs.lanjuan.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * 媒体目录对齐的差异计算（纯 Java，供 JVM 测试）。
 *
 * <p>MediaStore 的 ContentObserver 只会告诉我们「媒体库变了」，不会说增了什么删了什么；
 * 据此对涉及的媒体目录做一次**局部对齐**：磁盘扫描结果与索引条目按路径求差——
 * 磁盘有索引无 → 补录（{@code addSingle}），索引有磁盘无 → 摘除（{@code removePath}）。
 * 只对比路径集合，内容修改（mtime/size 变化）不触发更新：媒体文件改内容不影响
 * 搜索与分类，不值得为此多做 I/O。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class MediaDiff {

    /** 差异结果：两侧各自独有的路径 */
    public static final class Plan {
        public final List<String> adds;
        public final List<String> removes;

        Plan(List<String> adds, List<String> removes) {
            this.adds = adds;
            this.removes = removes;
        }
    }

    private MediaDiff() {
    }

    /** disk=磁盘实况路径集；indexed=索引现有路径集。结果顺序按输入遍历序，稳定可测 */
    public static Plan plan(Set<String> disk, Set<String> indexed) {
        List<String> adds = new ArrayList<>();
        List<String> removes = new ArrayList<>();
        if (disk != null) {
            for (String path : disk) {
                if (!indexed.contains(path)) {
                    adds.add(path);
                }
            }
        }
        if (indexed != null) {
            for (String path : indexed) {
                if (!disk.contains(path)) {
                    removes.add(path);
                }
            }
        }
        return new Plan(adds, removes);
    }
}
