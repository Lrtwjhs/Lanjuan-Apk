package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import com.lrtwjhs.lanjuan.R;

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

    /** 两色按比例混合，ratio 为 to 的占比（0–1） */
    public static int blend(int from, int to, float ratio) {
        float r = Math.max(0f, Math.min(1f, ratio));
        int a = (int) (0xFF * (1 - r) + ((to >>> 24) & 0xFF) * r);
        int red = (int) (((from >> 16) & 0xFF) * (1 - r) + ((to >> 16) & 0xFF) * r);
        int green = (int) (((from >> 8) & 0xFF) * (1 - r) + ((to >> 8) & 0xFF) * r);
        int blue = (int) ((from & 0xFF) * (1 - r) + (to & 0xFF) * r);
        return (a << 24) | (red << 16) | (green << 8) | blue;
    }

    /** 筛选芯片的选中态：青玉描边浅底 / 默认浅底 */
    public static void styleChip(TextView view, boolean active) {
        Context context = view.getContext();
        view.setBackgroundResource(active ? R.drawable.bg_chip_active : R.drawable.bg_chip);
        view.setTextColor(context.getResources().getColor(active ? R.color.jade : R.color.ink2));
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
