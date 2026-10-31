package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 桌面测试桩：进度框在 JVM 里不显示，只把调用记录下来供断言。
 *
 * <p>真实实现要 {@code new Dialog(activity)}，而 android.jar 里的 Dialog 是空壳，
 * 一碰就抛 {@code RuntimeException("Stub!")}，会把后台线程当场打死。
 */
public final class TransferProgress {

    /** 依次记录：标题、每次刷新的「名称:已完成/总数」 */
    public static final List<String> EVENTS =
            Collections.synchronizedList(new ArrayList<String>());

    public volatile boolean cancelled = false;

    public TransferProgress(Activity activity, String title, boolean countIncludesChildren) {
        this(activity, title, countIncludesChildren, true);
    }

    public TransferProgress(Activity activity, String title, boolean countIncludesChildren,
                            boolean allowCancel) {
        EVENTS.add(title);
    }

    public void show() {
    }

    public void update(String name, int done, int total) {
        EVENTS.add(name + ":" + done + "/" + total);
    }

    void showCancelling() {
    }

    public void close() {
    }

    public void closeOnUi() {
    }

    public static void reset() {
        EVENTS.clear();
    }

    /** 最近一次刷新的入参，形如 "a2.txt:0/4"；没有则返回 null */
    public static String lastUpdate() {
        for (int i = EVENTS.size() - 1; i >= 0; i--) {
            String text = EVENTS.get(i);
            if (text != null && text.indexOf(':') > 0) {
                return text;
            }
        }
        return null;
    }
}
