package com.lrtwjhs.lanjuan.data;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 桌面测试桩：只记录 removePath/addSubtree/persist 的调用，供断言
 * 「恢复后索引确实补登、删除后索引确实移除」。
 */
public final class IndexStore {

    private static IndexStore instance = new IndexStore();

    public final List<String> removedPaths =
            Collections.synchronizedList(new ArrayList<String>());
    public final List<String> addedSubtrees =
            Collections.synchronizedList(new ArrayList<String>());
    public volatile int persistCount = 0;

    private IndexStore() {
    }

    public static IndexStore get(android.content.Context context) {
        return instance;
    }

    public static void reset() {
        instance = new IndexStore();
    }

    public void removePath(String path) {
        removedPaths.add(path);
    }

    public void addSubtree(File dir) {
        addedSubtrees.add(dir.getAbsolutePath());
    }

    public void persist() {
        persistCount++;
    }
}
