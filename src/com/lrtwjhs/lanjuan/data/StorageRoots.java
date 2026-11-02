package com.lrtwjhs.lanjuan.data;

import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 可用存储卷：内部存储与可移除存储卡。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class StorageRoots {

    public static final class Root {
        public final String label;
        public final File dir;
        public final boolean removable;

        public Root(String label, File dir, boolean removable) {
            this.label = label;
            this.dir = dir;
            this.removable = removable;
        }
    }

    private StorageRoots() {
    }

    public static List<Root> list(Context context) {
        Map<String, Root> roots = new LinkedHashMap<>();
        File internal = Environment.getExternalStorageDirectory();
        if (internal != null && internal.exists()) {
            roots.put(internal.getAbsolutePath(), new Root("内部存储", internal, false));
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                StorageManager manager = (StorageManager) context.getSystemService(Context.STORAGE_SERVICE);
                if (manager != null) {
                    for (StorageVolume volume : manager.getStorageVolumes()) {
                        File dir = volume.getDirectory();
                        if (dir == null || !dir.exists()) {
                            continue;
                        }
                        String path = dir.getAbsolutePath();
                        if (roots.containsKey(path)) {
                            continue;
                        }
                        String label = volume.getDescription(context);
                        if (label == null || label.trim().isEmpty()) {
                            label = "存储卡";
                        }
                        roots.put(path, new Root(label, dir, volume.isRemovable()));
                    }
                }
            } else {
                File[] dirs = context.getExternalFilesDirs(null);
                if (dirs != null) {
                    for (File dir : dirs) {
                        if (dir == null) {
                            continue;
                        }
                        File rootDir = stripToRoot(dir);
                        String path = rootDir.getAbsolutePath();
                        if (!roots.containsKey(path)) {
                            roots.put(path, new Root("存储卡", rootDir, true));
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // 个别定制系统读取卷信息会抛异常，忽略即可
        }
        return new ArrayList<>(roots.values());
    }

    /** /storage/xxxx/Android/data/<pkg>/files → /storage/xxxx */
    private static File stripToRoot(File externalFilesDir) {
        String path = externalFilesDir.getAbsolutePath();
        int cut = path.indexOf("/Android/");
        if (cut > 0) {
            return new File(path.substring(0, cut));
        }
        return externalFilesDir;
    }

    public static long totalBytes(File root) {
        try {
            android.os.StatFs stat = new android.os.StatFs(root.getAbsolutePath());
            return stat.getBlockCountLong() * stat.getBlockSizeLong();
        } catch (Exception e) {
            return 0;
        }
    }

    public static long freeBytes(File root) {
        try {
            android.os.StatFs stat = new android.os.StatFs(root.getAbsolutePath());
            return stat.getAvailableBlocksLong() * stat.getBlockSizeLong();
        } catch (Exception e) {
            return 0;
        }
    }
}
