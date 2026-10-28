package com.lrtwjhs.lanjuan.ui;

import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 桌面测试桩：toast 全部记录下来供断言 */
public final class Ui {

    public static final List<String> TOASTS =
            Collections.synchronizedList(new ArrayList<String>());

    private Ui() {
    }

    public static void toast(Context context, String text) {
        TOASTS.add(text);
    }

    public static void resetToasts() {
        TOASTS.clear();
    }

    /** 最近一条 toast 是否包含该片段 */
    public static boolean toasted(String fragment) {
        for (String text : TOASTS) {
            if (text != null && text.contains(fragment)) {
                return true;
            }
        }
        return false;
    }
}
