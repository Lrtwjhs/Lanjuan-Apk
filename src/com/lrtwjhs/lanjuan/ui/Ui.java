package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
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

    // ---------------- 过渡 ----------------
    // 全工程统一在这里取时长，避免各处手写导致节奏不一致。
    // 快：局部元素替换；常：整页或整块进出；慢：位置迁移。

    /** 内容替换的淡出，几乎不占用时间，只为吃掉落差 */
    public static final long FAST_MS = 120;
    /** 整页 / 整块进出的标准时长 */
    public static final long NORMAL_MS = 200;
    /** 位置迁移（多选条、目录走势） */
    public static final long SLOW_MS = 240;

    /** 淡入：从透明到实，只用于此前不可见的元素 */
    public static void fadeIn(View view) {
        if (view == null) {
            return;
        }
        view.animate().cancel();
        view.setAlpha(0f);
        view.animate().alpha(1f)
                .setDuration(NORMAL_MS)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    /** 淡入并轻微上浮，用于新内容接手旧内容的位置 */
    public static void riseIn(View view) {
        riseIn(view, 8);
    }

    public static void riseIn(View view, int distanceDp) {
        if (view == null) {
            return;
        }
        view.animate().cancel();
        view.setAlpha(0f);
        view.setTranslationY(dp(view.getContext(), distanceDp));
        view.animate().alpha(1f).translationY(0f)
                .setDuration(NORMAL_MS)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    /** 由下而上滑入，用于底部操作条 */
    public static void slideUpIn(View view) {
        if (view == null) {
            return;
        }
        view.animate().cancel();
        int travel = travelOf(view, 76);
        view.setVisibility(View.VISIBLE);
        view.setAlpha(0f);
        view.setTranslationY(travel);
        view.animate().alpha(1f).translationY(0f)
                .setDuration(SLOW_MS)
                .setInterpolator(new DecelerateInterpolator())
                .start();
    }

    /** 由上而下滑出，动画结束再真正隐藏；重复调用安全 */
    public static void slideDownOut(final View view) {
        if (view == null || view.getVisibility() != View.VISIBLE) {
            return;
        }
        view.animate().cancel();
        final int travel = travelOf(view, 76);
        view.animate().alpha(0f).translationY(travel)
                .setDuration(FAST_MS + 40)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        view.setVisibility(View.GONE);
                        view.setTranslationY(0f);
                        view.setAlpha(1f);
                    }
                })
                .start();
    }

    /** 淡出并在结束后隐藏 */
    public static void fadeOutAndHide(final View view) {
        if (view == null || view.getVisibility() != View.VISIBLE) {
            return;
        }
        view.animate().cancel();
        view.animate().alpha(0f)
                .setDuration(FAST_MS)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        view.setVisibility(View.GONE);
                        view.setAlpha(1f);
                    }
                })
                .start();
    }

    /** 交叉淡出：新内容淡入，旧内容同步淡出后隐藏 */
    public static void crossFade(final View from, final View to) {
        if (to == null) {
            return;
        }
        if (from == null || from == to) {
            to.setVisibility(View.VISIBLE);
            to.setAlpha(1f);
            return;
        }
        to.animate().cancel();
        to.setVisibility(View.VISIBLE);
        to.setAlpha(0f);
        to.animate().alpha(1f)
                .setDuration(NORMAL_MS)
                .setInterpolator(new DecelerateInterpolator())
                .start();
        from.animate().cancel();
        from.animate().alpha(0f)
                .setDuration(FAST_MS)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        from.setVisibility(View.GONE);
                        from.setAlpha(1f);
                    }
                })
                .start();
    }

    /** 元素自身高度，尚未布局时退回给定估值 */
    private static int travelOf(View view, float fallbackDp) {
        int height = view.getHeight();
        return height > 0 ? height : dp(view.getContext(), fallbackDp);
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
