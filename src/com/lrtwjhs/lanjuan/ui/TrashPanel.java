package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;

import java.util.List;

/**
 * 回收站面板：一张卡片列出被删的卷册，底部一条居中的「清空回收站」。
 * 条目点开仍是老样子的两选一菜单；清空则先走二次确认。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class TrashPanel {

    /** 操作完成后回调，用于刷新设置页 */
    public interface Host {
        void onChanged();
    }

    private TrashPanel() {
    }

    public static void show(Activity activity, final Host host) {
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = window.getAttributes();
            params.dimAmount = 0.45f;
            window.setAttributes(params);
        }

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundResource(R.drawable.bg_dialog);
        column.setClipToOutline(true);
        dialog.setContentView(column, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 标题：一格抽屉的名字，居中像签条
        TextView title = new TextView(activity);
        title.setText("回收站");
        title.setTextSize(15);
        title.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        title.setTextColor(color(activity, R.color.ink));
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        title.setPadding(dp(activity, 22), dp(activity, 18), dp(activity, 22), dp(activity, 8));
        column.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final List<Trash.Item> items = Trash.items(activity);
        TextView summary = new TextView(activity);
        summary.setText(items.isEmpty() ? "回收站是空的" : items.size() + " 项 · 保留 30 天");
        summary.setTextSize(11.5f);
        summary.setTextColor(color(activity, R.color.ink3));
        summary.setGravity(Gravity.CENTER);
        summary.setPadding(dp(activity, 22), 0, dp(activity, 22), dp(activity, 12));
        column.addView(summary, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        addDivider(activity, column);

        if (items.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText("此间尚无卷册");
            empty.setTextSize(13);
            empty.setTextColor(color(activity, R.color.ink2));
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(dp(activity, 22), dp(activity, 30), dp(activity, 22), dp(activity, 34));
            column.addView(empty, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        } else {
            LinearLayout list = new LinearLayout(activity);
            list.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < items.size(); i++) {
                list.addView(row(activity, dialog, items.get(i), host),
                        new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT));
            }
            ScrollView scroll = new ScrollView(activity);
            scroll.setVerticalScrollBarEnabled(false);
            scroll.addView(list, new ScrollView.LayoutParams(
                    ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
            column.addView(scroll, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        addDivider(activity, column);

        // 清空：危险入口。朱红只作提示，但要有块面，不然一行字飘在纸上
        TextView clear = new TextView(activity);
        clear.setText("清空回收站");
        clear.setTextSize(14);
        clear.setTextColor(color(activity, R.color.vermilion));
        clear.setGravity(Gravity.CENTER);
        clear.setSingleLine(true);
        clear.setBackground(Ui.roundRect(activity, color(activity, R.color.vermilionSoft), 12,
                color(activity, R.color.vermilion), 1f));
        clear.setPadding(dp(activity, 22), dp(activity, 13), dp(activity, 22), dp(activity, 13));
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (items.isEmpty()) {
                    Ui.toast(v.getContext(), "回收站是空的");
                    return;
                }
                dialog.dismiss();
                confirmEmpty(activity, items.size(), host);
            }
        });
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        clearParams.setMarginStart(dp(activity, 16));
        clearParams.setMarginEnd(dp(activity, 16));
        clearParams.topMargin = dp(activity, 12);
        clearParams.bottomMargin = dp(activity, 12);
        column.addView(clear, clearParams);

        addDivider(activity, column);

        TextView cancel = new TextView(activity);
        cancel.setText("收起");
        cancel.setTextSize(14);
        cancel.setTextColor(color(activity, R.color.ink2));
        cancel.setGravity(Gravity.CENTER);
        cancel.setSingleLine(true);
        cancel.setPadding(dp(activity, 22), dp(activity, 15), dp(activity, 22), dp(activity, 15));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        column.addView(cancel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        dialog.show();
        if (window != null) {
            int screen = activity.getResources().getDisplayMetrics().widthPixels;
            int width = Math.min(dp(activity, 400), screen - dp(activity, 48));
            window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    /** 单条记录：名称 + 原位置，右端标剩余天数；点开给恢复或彻底删除 */
    private static View row(final Activity activity, final Dialog dialog,
                            final Trash.Item item, final Host host) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(activity, 22), dp(activity, 11), dp(activity, 22), dp(activity, 11));

        LinearLayout text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);

        TextView name = new TextView(activity);
        name.setText(fileName(item.originalPath));
        name.setTextSize(14);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        name.setTextColor(color(activity, R.color.ink));
        text.addView(name);

        TextView from = new TextView(activity);
        from.setText("原位置 " + parentPath(item.originalPath));
        from.setTextSize(11);
        from.setSingleLine(true);
        from.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        from.setTextColor(color(activity, R.color.ink3));
        from.setPadding(0, dp(activity, 2), 0, 0);
        text.addView(from);

        row.addView(text, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView left = new TextView(activity);
        left.setText("剩 " + item.daysLeft() + " 天");
        left.setTextSize(11);
        left.setTextColor(color(activity, R.color.ink3));
        LinearLayout.LayoutParams leftParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        leftParams.setMarginStart(dp(activity, 12));
        row.addView(left, leftParams);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                final String title = fileName(item.originalPath);
                Dialogs.menuItem(activity, title, "原位置 " + parentPath(item.originalPath),
                        new String[]{"恢复原位置", "彻底删除"},
                        new int[]{R.drawable.ic_restore, R.drawable.ic_trash},
                        1, new Dialogs.Chooser() {
                            @Override
                            public void onChosen(int action) {
                                if (action == 0) {
                                    Trash.restore(activity, item, new Trash.Done() {
                                        @Override
                                        public void onDone() {
                                            host.onChanged();
                                        }
                                    });
                                } else {
                                    Trash.deleteForever(activity, item, new Trash.Done() {
                                        @Override
                                        public void onDone() {
                                            host.onChanged();
                                        }
                                    });
                                }
                            }
                        });
            }
        });
        return row;
    }

    /** 清空回收站的二次确认：标题带数量，正文说清不可逆，朱红留给取消 */
    private static void confirmEmpty(final Activity activity, final int count, final Host host) {
        Dialogs.confirm(activity, "清空回收站 " + count + " 项？",
                "将彻底删除回收站里的全部文件，<b>无法恢复</b>。",
                "清空", new Runnable() {
                    @Override
                    public void run() {
                        Trash.empty(activity, new Trash.Done() {
                            @Override
                            public void onDone() {
                                Ui.toast(activity, "回收站已清空");
                                host.onChanged();
                            }
                        });
                    }
                });
    }

    private static String fileName(String path) {
        if (path == null) {
            return "";
        }
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    private static String parentPath(String path) {
        if (path == null) {
            return "";
        }
        int slash = path.lastIndexOf('/');
        return slash > 0 ? path.substring(0, slash) : "/";
    }

    /** 分割线内缩，不顶到圆角边——全宽横线在纸本底上太硬 */
    private static void addDivider(Activity activity, LinearLayout column) {
        View line = new View(activity);
        line.setBackgroundColor(color(activity, R.color.lineSoft));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, 1));
        params.setMarginStart(dp(activity, 22));
        params.setMarginEnd(dp(activity, 22));
        column.addView(line, params);
    }

    private static int dp(Context context, float value) {
        return Ui.dp(context, value);
    }

    private static int color(Activity activity, int resource) {
        return activity.getResources().getColor(resource);
    }
}
