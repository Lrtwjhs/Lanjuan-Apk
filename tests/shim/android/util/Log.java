package android.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 桌面测试桩：把日志记下来而不是打印。
 *
 * <p>为什么要这个桩：{@code android.jar} 里的 {@code android.util.Log} 是空实现，任何一次调用都会抛
 * {@code RuntimeException("Stub!")}——真机上正常，JVM 测试里会把后台线程当场打死，
 * 后续的提示与回调全都到不了，症状是「数据改动对、但提示断言失败」。
 *
 * <p>记录而不打印，避免把生产代码里的诊断日志混进测试输出。
 */
public final class Log {

    public static final List<String> LINES =
            Collections.synchronizedList(new ArrayList<String>());

    private Log() {
    }

    public static void reset() {
        LINES.clear();
    }

    public static int v(String tag, String msg) {
        return add("V", tag, msg);
    }

    public static int d(String tag, String msg) {
        return add("D", tag, msg);
    }

    public static int i(String tag, String msg) {
        return add("I", tag, msg);
    }

    public static int w(String tag, String msg) {
        return add("W", tag, msg);
    }

    public static int e(String tag, String msg) {
        return add("E", tag, msg);
    }

    public static int v(String tag, String msg, Throwable tr) {
        return add("V", tag, msg + " | " + tr);
    }

    public static int d(String tag, String msg, Throwable tr) {
        return add("D", tag, msg + " | " + tr);
    }

    public static int i(String tag, String msg, Throwable tr) {
        return add("I", tag, msg + " | " + tr);
    }

    public static int w(String tag, String msg, Throwable tr) {
        return add("W", tag, msg + " | " + tr);
    }

    public static int e(String tag, String msg, Throwable tr) {
        return add("E", tag, msg + " | " + tr);
    }

    public static boolean isLoggable(String tag, int level) {
        return true;
    }

    private static int add(String level, String tag, String msg) {
        LINES.add(level + "/" + tag + ": " + msg);
        return 0;
    }
}
