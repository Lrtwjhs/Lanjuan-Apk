package android.content;

import java.util.Map;

/** 桌面测试 shim：Trash 只用到这几个方法，接口签名与 android.jar 一致 */
public interface SharedPreferences {

    Map<String, ?> getAll();

    interface Editor {
        Editor putString(String key, String value);

        Editor remove(String key);

        boolean commit();

        void apply();
    }

    Editor edit();
}
