package android.os.storage;

import java.io.File;

/** 桌面测试 shim：目录 / 卷名 / 可移除三项由测试注入 */
public class StorageVolume {
    private final File dir;
    private final String description;
    private final boolean removable;

    public StorageVolume(File dir, String description, boolean removable) {
        this.dir = dir;
        this.description = description;
        this.removable = removable;
    }

    public File getDirectory() {
        return dir;
    }

    public String getDescription(android.content.Context context) {
        return description;
    }

    public boolean isRemovable() {
        return removable;
    }
}
