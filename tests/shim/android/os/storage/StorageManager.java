package android.os.storage;

import java.util.List;

/** 桌面测试 shim：卷清单由测试注入 */
public class StorageManager {
    private final List<StorageVolume> volumes;

    public StorageManager(List<StorageVolume> volumes) {
        this.volumes = volumes;
    }

    public List<StorageVolume> getStorageVolumes() {
        return volumes;
    }
}
