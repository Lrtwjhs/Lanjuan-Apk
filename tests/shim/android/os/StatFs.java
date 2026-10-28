package android.os;

/** 桌面测试 shim：StorageRoots.totalBytes/freeBytes 会 new 它，给零值即可 */
public class StatFs {
    public StatFs(String path) {
    }

    public long getBlockCountLong() {
        return 0;
    }

    public long getBlockSizeLong() {
        return 0;
    }

    public long getAvailableBlocksLong() {
        return 0;
    }
}
