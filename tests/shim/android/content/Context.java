package android.content;

import java.io.File;

/**
 * 桌面测试 shim：只实现 Trash/StorageRoots 用到的表面。
 * 真机行为以 android.jar 为准；这里跑的是数据层逻辑，不是框架行为。
 */
public class Context {
    public static final int MODE_PRIVATE = 0;
    public static final String STORAGE_SERVICE = "storage";

    public SharedPreferences getSharedPreferences(String name, int mode) {
        return null;
    }

    public Object getSystemService(String name) {
        return null;
    }

    public File[] getExternalFilesDirs(String type) {
        return new File[0];
    }

    public Context getApplicationContext() {
        return this;
    }
}
