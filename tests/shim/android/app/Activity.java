package android.app;

import android.content.Context;

/** 桌面测试 shim：runOnUiThread 同步执行，回调确定性抵达，无需等待主线程 */
public class Activity extends Context {
    public void runOnUiThread(Runnable action) {
        action.run();
    }
}
