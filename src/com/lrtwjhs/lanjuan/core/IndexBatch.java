package com.lrtwjhs.lanjuan.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 索引增量批量的单趟应用（纯函数，供 JVM 测试）。
 *
 * <p>为什么要单独抽出来：监听器一次抖动可能带来成百上千条操作（解压压缩包、批量下载、
 * 相机连拍）。旧实现改成逐条调 {@code IndexStore.addSingle / removePath}，而这两个方法
 * 每次都 {@code new ArrayList<>(entries.size())} 把整张表拷一遍——N 条事件就是 N 次整表拷贝，
 * O(事件数 × 全表)。40 万条索引 + 1000 事件 ≈ 4×10⁸ 次引用搬移，外加 1000 个临时数组喂 GC，
 * 表现为秒级卡顿与 GC 风暴。本类把它压成「一次遍历 + 删除集合 + 追加列表」，即 O(条目 + 操作)。
 *
 * <p>语义与原逐条实现严格一致：
 * <ul>
 *   <li>删除按路径级联——命中该路径本身或其任意子孙（{@code path.startsWith(remove + "/")}）；</li>
 *   <li>新增按路径幂等——同路径条目被替换成新条目，不产生重复；</li>
 *   <li>条目数不超过 {@code maxEntries}，超出的新增直接丢弃（与全盘扫描一致）；</li>
 *   <li>删除一条都没命中、也没有新增时返回 {@code null}，调用方据此保持原列表引用不变
 *       （分类统计缓存靠引用相等命中，不乱失效）。</li>
 * </ul>
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class IndexBatch {

    private IndexBatch() {
    }

    /**
     * 单趟应用一批删除与新增。
     *
     * @param source     现有条目，只读，不会被修改
     * @param removes    要删除的路径集合（按子树级联），可为 null 或空
     * @param adds       要写入的条目，可为 null 或空；同路径替换
     * @param maxEntries 条目上限，&lt;= 0 表示不限
     * @return 新的条目列表；与 source 等价（没删到、也没新增）时返回 null
     */
    public static List<FileEntry> apply(List<FileEntry> source, Set<String> removes,
                                        List<FileEntry> adds, int maxEntries) {
        List<FileEntry> base = source == null ? new ArrayList<FileEntry>() : source;
        boolean hasRemoves = removes != null && !removes.isEmpty();
        boolean hasAdds = adds != null && !adds.isEmpty();
        if (!hasRemoves && !hasAdds) {
            return null;
        }

        // 纯删除批次走边扫边建：一条没删到就完全不拷贝，外部大目录整体删除才付一次代价
        if (!hasAdds) {
            List<FileEntry> updated = new ArrayList<>(base.size());
            boolean removed = false;
            for (FileEntry entry : base) {
                if (matches(entry.path, removes)) {
                    removed = true;
                } else {
                    updated.add(entry);
                }
            }
            return removed ? updated : null;
        }

        // 待写入：同路径后到覆盖（WatchOps 已折叠最终态，这里再兜一次幂等）
        // LinkedHashMap：新增条目保持收集顺序，索引内容不随哈希次序漂移
        Map<String, FileEntry> pending = new LinkedHashMap<>();
        for (FileEntry entry : adds) {
            if (entry != null && entry.path != null) {
                pending.put(entry.path, entry);
            }
        }

        List<FileEntry> updated = new ArrayList<>(base.size() + pending.size());
        for (FileEntry entry : base) {
            if (hasRemoves && matches(entry.path, removes)) {
                continue;
            }
            FileEntry fresh = pending.remove(entry.path);
            updated.add(fresh != null ? fresh : entry);
        }
        int room = maxEntries <= 0 ? Integer.MAX_VALUE : maxEntries - updated.size();
        for (FileEntry entry : pending.values()) {
            if (room <= 0) {
                break;
            }
            updated.add(entry);
            room--;
        }
        return updated;
    }

    /**
     * 路径是否落在删除集合内：精确命中，或命中任一父路径（子树级联）。
     *
     * <p>删除集合通常只有个位数（一次抖动删几个文件），此时逐个比对是零分配的最快路径；
     * 集合大（成百上千）才退化为逐级上溯父路径，避免「每条条目遍历整个集合」的
     * O(条目 × 删除数)。
     */
    public static boolean matches(String path, Set<String> removes) {
        if (path == null || removes == null || removes.isEmpty()) {
            return false;
        }
        if (removes.size() <= 8) {
            for (String remove : removes) {
                if (isSameOrChild(path, remove)) {
                    return true;
                }
            }
            return false;
        }
        if (removes.contains(path)) {
            return true;
        }
        int slash = path.lastIndexOf('/');
        while (slash > 0) {
            if (removes.contains(path.substring(0, slash))) {
                return true;
            }
            slash = path.lastIndexOf('/', slash - 1);
        }
        // 上溯只走到「第一段之下」，根 "/" 本身永远轮不到——小集合分支靠
        // isSameOrChild 的「dir 以斜杠结尾」能认出来，这里不补就分叉了：
        // 同一个删除集合，条目多到 9 个以上时根目录删除会失效。
        // 现实中删根不常见，但两套实现给出不同答案是更根本的问题。
        return removes.contains("/") && path.startsWith("/");
    }

    /** path 是否等于 dir 或位于 dir 之下；零分配（不拼 dir + "/" 临时串） */
    private static boolean isSameOrChild(String path, String dir) {
        if (dir == null || dir.isEmpty() || !path.startsWith(dir)) {
            return false;
        }
        if (path.length() == dir.length()) {
            return true;
        }
        // 根目录 "/" 本身已以斜杠结尾，不能再看下一位是不是斜杠
        return dir.charAt(dir.length() - 1) == '/' || path.charAt(dir.length()) == '/';
    }
}
