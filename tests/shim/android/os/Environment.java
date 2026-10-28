package android.os;

import java.io.File;

/** 桌面测试 shim：存储根可注入 */
public class Environment {
    private static File directory = new File("/storage/emulated/0");

    public static File getExternalStorageDirectory() {
        return directory;
    }

    /** 仅供测试注入 */
    public static void setDirectory(File dir) {
        directory = dir;
    }
}
