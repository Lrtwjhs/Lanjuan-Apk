package android.os;

/** 桌面测试 shim：SDK_INT 可注入，用于切换 StorageRoots 的新旧分支 */
public class Build {
    public static class VERSION {
        public static int SDK_INT = 30;
    }

    public static class VERSION_CODES {
        public static final int R = 30;
    }
}
