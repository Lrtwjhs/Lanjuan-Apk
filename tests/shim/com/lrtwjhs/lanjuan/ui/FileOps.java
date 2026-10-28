package com.lrtwjhs.lanjuan.ui;

import java.io.File;

/**
 * 桌面测试桩：deleteTree 与真 FileOps 逐行一致（纯 java.io，无 Android 依赖）。
 * 真 FileOps 其余部分依赖 AlertDialog/Intent/MimeTypeMap，测试不覆盖那些 UI 操作，
 * 因此这里只保留 Trash 用到的这一个方法。若真实现的删除算法变更，需同步这里。
 */
public final class FileOps {

    private FileOps() {
    }

    public static int deleteTree(File file) {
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
}
