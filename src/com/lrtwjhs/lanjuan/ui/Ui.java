package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.Toast;

/**
 * 通用界面工具：尺寸换算、圆角底板、图标着色、系统栏配色。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class Ui {

    private Ui() {
    }

    public static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    public static GradientDrawable roundRect(Context context, int fill, float radiusDp,
                                             int strokeColor, float strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(dp(context, radiusDp));
        if (strokeDp > 0) {
            d.setStroke(dp(context, strokeDp), strokeColor);
        }
        return d;
    }

    public static void tint(ImageView view, int color) {
        view.setColorFilter(color);
    }

    public static void toast(Context context, String text) {
        Toast.makeText(context.getApplicationContext(), text, Toast.LENGTH_SHORT).show();
    }

    /** 让状态栏与导航栏保持浅色底、深色图标 */
    @SuppressWarnings("deprecation")
    public static void lightBars(Activity activity, int barColor) {
        Window window = activity.getWindow();
        window.setStatusBarColor(barColor);
        window.setNavigationBarColor(barColor);
        View decor = window.getDecorView();
        int flags = decor.getSystemUiVisibility();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
        }
        decor.setSystemUiVisibility(flags);
    }
}
