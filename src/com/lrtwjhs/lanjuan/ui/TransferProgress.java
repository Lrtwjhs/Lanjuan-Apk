package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;

/**
 * 传输类操作的进度框：复制、移动、放回原处共用。
 *
 * <p>版式与全站弹窗同一套语言：标题居中、上下分隔线、朱砂取消。标题下先给
 * 「已完成 / 共 N 项」，再给当前项名，最后是进度条——条只表达比例，
 * 数字才能回答「还剩多少」。
 *
 * <p>数字行的口径分两种，由构造参数 {@code countIncludesChildren} 决定：
 * <ul>
 *   <li><b>复制 / 移动</b>按节点算（每个文件 1、每个目录也 1），复制一个含 3000 个
 *       文件的文件夹总数是 3001——这时文案写「项（总节点项数，含文件夹及其子项）」，
 *       把数的到底是什么说穿。用户拿它和二次确认弹窗里的「1 项」对比时就不会以为算错了；</li>
 *   <li><b>放回原处</b>是整项 {@code renameTo}，一项就是一步，按顶层项数、用「项」。</li>
 * </ul>
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class TransferProgress {

    /** 两次刷新之间的最小间隔：刷得太勤会跟复制线程抢 UI 线程，反而卡 */
    private static final long MIN_GAP_MS = 90;

    private final Activity activity;
    private final Dialog dialog;
    private final ProgressBar bar;
    private final TextView count;
    private final TextView label;
    private final boolean countIncludesChildren;
    private long lastUpdate;

    /** 用户是否点了取消。后台线程只读，UI 线程写 */
    public volatile boolean cancelled = false;

    public TransferProgress(Activity activity, String title, boolean countIncludesChildren) {
        this(activity, title, countIncludesChildren, true);
    }

    /**
     * @param allowCancel 是否给「取消」。放回原处是整项 renameTo、瞬间完成，
     *                    没有可中断的中间态，给它一个按了没反应的取消按钮更糟
     */
    public TransferProgress(Activity activity, String title, boolean countIncludesChildren,
                            boolean allowCancel) {
        this.activity = activity;
        this.countIncludesChildren = countIncludesChildren;
        int pad = Ui.dp(activity, 20);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, Ui.dp(activity, 12), pad, Ui.dp(activity, 6));

        // 数字行：统计还没出结果时先占位，出结果后换成「已完成 / 共 N 项」。
        // 文案较长，宁可在括号处折成两行居中，也不要单行省略号把「项」吃掉
        count = new TextView(activity);
        count.setTextSize(12);
        count.setGravity(Gravity.CENTER);
        count.setTextColor(activity.getResources().getColor(R.color.ink3));
        count.setLineSpacing(Ui.dp(activity, 1), 1f);
        count.setPadding(Ui.dp(activity, 6), 0, Ui.dp(activity, 6), 0);
        count.setText("统计中…");
        box.addView(count, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        label = new TextView(activity);
        label.setTextSize(13);
        label.setSingleLine(true);
        label.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        label.setTextColor(activity.getResources().getColor(R.color.ink2));
        label.setText("正在统计…");
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = Ui.dp(activity, 3);
        box.addView(label, labelParams);

        bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1000);
        bar.setProgressTintList(ColorStateList.valueOf(
                activity.getResources().getColor(R.color.jade)));
        // 轨道默认走主题的浅灰，在宣纸底上偏冷；显式给成 lineSoft，跟分隔线同一族颜色
        bar.setProgressBackgroundTintList(ColorStateList.valueOf(
                activity.getResources().getColor(R.color.lineSoft)));
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 6));
        barParams.topMargin = Ui.dp(activity, 14);
        box.addView(bar, barParams);

        // 宣纸卡片：标题 + 分隔线 + 正文（进度）+ 分隔线 + 取消
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundResource(R.drawable.bg_dialog);
        column.setClipToOutline(true);

        TextView heading = new TextView(activity);
        heading.setText(title);
        heading.setTextSize(15);
        heading.setTextColor(activity.getResources().getColor(R.color.ink));
        heading.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        heading.setGravity(Gravity.CENTER);
        heading.setSingleLine(true);
        heading.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 16),
                Ui.dp(activity, 22), Ui.dp(activity, 16));
        column.addView(heading, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View lineTop = new View(activity);
        lineTop.setBackgroundColor(activity.getResources().getColor(R.color.lineSoft));
        column.addView(lineTop, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 1)));
        column.addView(box, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        View lineBottom = new View(activity);
        lineBottom.setBackgroundColor(activity.getResources().getColor(R.color.lineSoft));

        TextView cancel = new TextView(activity);
        cancel.setText("取消");
        cancel.setTextSize(14);
        cancel.setTextColor(activity.getResources().getColor(R.color.vermilion));
        cancel.setGravity(Gravity.CENTER);
        cancel.setSingleLine(true);
        Dialogs.pressable(cancel, activity);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (cancelled) {
                    // 连点：已经在撤了，别把提示再刷一遍
                    return;
                }
                cancelled = true;
                // 不在这里 dismiss：后台线程收到取消后要先把已落地的项整批撤销，
                // 几千个文件实测十几到二十秒。框一关用户就以为操作结束了，
                // 转手去做别的操作。关框交给线程收尾时的 close()
                showCancelling();
            }
        });
        if (allowCancel) {
            column.addView(lineBottom, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 1)));
            column.addView(cancel, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 47)));
        }

        dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams attrs = window.getAttributes();
            attrs.dimAmount = 0.45f;
            window.setAttributes(attrs);
        }
        dialog.setContentView(column, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** 与 Dialogs.show 同一道闸：Activity 已在收尾时再 show 会抛 BadTokenException */
    public void show() {
        if (activity.isFinishing()
                || (android.os.Build.VERSION.SDK_INT >= 17 && activity.isDestroyed())) {
            return;
        }
        try {
            dialog.show();
        } catch (Exception ignored) {
            return;
        }
        // 宽度必须 show 之后再设：窗口还没建起来时设的会被平台的默认值顶掉。
        // 不设的话内容是 MATCH_PARENT，窗口会一路铺到接近满屏，比全站其他弹窗宽一截
        Window window = dialog.getWindow();
        if (window != null) {
            int screen = activity.getResources().getDisplayMetrics().widthPixels;
            window.setLayout(Math.min(Ui.dp(activity, 400), screen - Ui.dp(activity, 48)),
                    WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    /**
     * 刷新进度：数字行 + 当前项名 + 进度条。
     *
     * <p>{@code done}/{@code total} 是<b>节点数</b>（每个文件 1、每个目录也 1），
     * 与二次确认弹窗里「N 项」（用户选中的顶层项）不是同一个口径——所以数字后面
     * 必须带上「（总节点项数，含文件夹及其子项）」，否则复制一个文件夹时用户会看到
     * 「1 / 3,001 项」，以为程序把项数算错了。
     *
     * <p>90ms 内的中间帧直接丢掉（跑满那一帧必刷），免得每写一个文件就抢一次 UI 线程。
     */
    public void update(final String name, final int done, final int total) {
        long now = System.currentTimeMillis();
        if (done < total && now - lastUpdate < MIN_GAP_MS) {
            return;
        }
        lastUpdate = now;
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!dialog.isShowing()) {
                    return;
                }
                // 说明另起一行：一行硬塞会在真机上顶到弹窗两侧，折行点也不受控；
                // 显式换行后两行都短，居中且左右始终有余量
                count.setText(format(done) + " / " + format(total)
                        + (countIncludesChildren ? " 项\n（总节点项数，含文件夹及其子项）" : " 项"));
                if (name != null) {
                    label.setText(name);
                }
                bar.setProgress((int) (done * 1000L / Math.max(1, total)));
            }
        });
    }

    /** 点「取消」之后、撤销真正跑完之前的过渡态：这段时间可能几十秒，不能什么都不显示 */
    void showCancelling() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (!dialog.isShowing()) {
                    return;
                }
                // 进度条保留当前比例，不归零：撤销是往回撤，不是重新开始。
                // 归零会让人以为"白干了要重来"，而这一刻恰恰是在把已经落地的项退回去
                label.setText("正在撤销已完成的项…");
            }
        });
    }

    /** 必须在 UI 线程调用 */
    public void close() {
        try {
            if (dialog.isShowing()) {
                dialog.dismiss();
            }
        } catch (Exception ignored) {
        }
    }

    /** 后台线程收尾用：把关闭动作排到 UI 线程，先于随后的提示 */
    public void closeOnUi() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                close();
            }
        });
    }

    private static String format(int n) {
        return String.format(java.util.Locale.US, "%,d", n);
    }
}
