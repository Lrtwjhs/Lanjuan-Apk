package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.InputFilter;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 统一的对话框封装：选项列表、文字输入、确认与信息提示。
 * 全部采用宣纸卡片样式，与主界面保持一致。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class Dialogs {

    public interface Chooser {
        void onChosen(int index);
    }

    /** 返回 true 表示输入有效并关闭对话框，false 则保留对话框 */
    public interface InputHandler {
        boolean onInput(String text);
    }

    private static final int CARD_MAX_WIDTH = 400;
    private static final int ROW_HEIGHT = 47;
    private static final int MENU_ROW_HEIGHT = 53;
    /** 搜索关键词字数上限，搜索页与顶部浮层共用 */
    static final int SEARCH_MAX = 30;

    private Dialogs() {
    }

    /** 单选列表，checked 为当前项（-1 表示无） */
    public static void choose(Activity activity, String title, String[] items, int checked,
                              final Chooser chooser) {
        if (items == null || items.length == 0) {
            return;
        }
        final Card card = card(activity, title);
        LinearLayout column = card.column;
        addDivider(activity, column);

        LimitedScrollView scroll = new LimitedScrollView(activity,
                (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.6f));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(false);

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Ui.dp(activity, 5), 0, Ui.dp(activity, 5));

        for (int i = 0; i < items.length; i++) {
            final int index = i;
            final boolean on = i == checked;

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(activity, ROW_HEIGHT));
            row.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 10),
                    Ui.dp(activity, 22), Ui.dp(activity, 10));
            pressable(row, activity);

            TextView label = new TextView(activity);
            label.setText(items[i]);
            label.setTextSize(14);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setTextColor(color(activity, on ? R.color.jade : R.color.ink));
            row.addView(label, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            // 选中标记用线条勾，比小圆点稳，也与右侧留白对称
            ImageView check = new ImageView(activity);
            check.setImageResource(R.drawable.ic_check);
            check.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            LinearLayout.LayoutParams checkParams = new LinearLayout.LayoutParams(
                    Ui.dp(activity, 18), Ui.dp(activity, 18));
            checkParams.setMarginStart(Ui.dp(activity, 10));
            row.addView(check, checkParams);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    card.dialog.dismiss();
                    chooser.onChosen(index);
                }
            });
            list.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        scroll.addView(list, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        column.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        addDivider(activity, column);
        // 选项点了即生效，剩下只是关窗，「收起」比「取消」准确
        addCancel(activity, card, "收起");
        show(activity, card);
    }

    /**
     * 图标操作菜单（FileMenu 专用版式）：标题签条 + 对象小签 + 图标行清单。
     * 每行左端 32dp 浅底圆角图标容器（jadeSoft，danger 行 vermilionSoft），
     * dangerIndex 行的图标与文案同着朱砂——破坏动作整行成组提示。
     */
    public static void chooseMenu(Activity activity, String title, String subtitle, String[] items,
                                  int[] icons, final int dangerIndex, final Chooser chooser) {
        if (items == null || items.length == 0) {
            return;
        }
        final Card card = card(activity, title);
        LinearLayout column = card.column;
        addSubLabel(activity, column, subtitle);
        addDivider(activity, column);

        LimitedScrollView scroll = new LimitedScrollView(activity,
                (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.62f));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(false);

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Ui.dp(activity, 7), 0, Ui.dp(activity, 7));

        for (int i = 0; i < items.length; i++) {
            final int index = i;
            final boolean danger = i == dangerIndex;

            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(activity, MENU_ROW_HEIGHT));
            row.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 6), Ui.dp(activity, 12), Ui.dp(activity, 6));
            pressable(row, activity);

            if (icons != null && i < icons.length && icons[i] != 0) {
                FrameLayout box = new FrameLayout(activity);
                LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(
                        Ui.dp(activity, 32), Ui.dp(activity, 32));
                boxParams.setMarginEnd(Ui.dp(activity, 14));
                box.setBackgroundResource(danger ? R.drawable.bg_ic_verm : R.drawable.bg_ic_jade);
                ImageView icon = new ImageView(activity);
                icon.setImageResource(icons[i]);
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
                icon.setColorFilter(color(activity, danger ? R.color.vermilion : R.color.jade));
                box.addView(icon, new FrameLayout.LayoutParams(
                        Ui.dp(activity, 17), Ui.dp(activity, 17), Gravity.CENTER));
                row.addView(box, boxParams);
            }

            TextView label = new TextView(activity);
            label.setText(items[i]);
            label.setTextSize(14);
            label.setSingleLine(true);
            label.setLetterSpacing(0.02f);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setTextColor(color(activity, danger ? R.color.vermilion : R.color.ink));
            row.addView(label, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    card.dialog.dismiss();
                    chooser.onChosen(index);
                }
            });
            list.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        scroll.addView(list, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        column.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        addDivider(activity, column);
        addCancel(activity, card, "收起");
        show(activity, card);
    }

    /** 弹窗头部的对象小签：居中、浅墨、拉开字距（菜单与详情卡共用） */
    private static void addSubLabel(Activity activity, LinearLayout column, String subtitle) {
        if (subtitle == null || subtitle.length() == 0) {
            return;
        }
        TextView sub = new TextView(activity);
        sub.setText(subtitle);
        sub.setTextSize(11);
        sub.setTextColor(color(activity, R.color.ink3));
        sub.setGravity(Gravity.CENTER);
        sub.setLetterSpacing(0.08f);
        sub.setSingleLine(true);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        sub.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 2), Ui.dp(activity, 22), Ui.dp(activity, 10));
        column.addView(sub);
    }

    /**
     * 操作菜单：左图标 + 文字的清单，用于「更多」这类入口。
     * 与 choose 的差别是不做单选、不出勾，行更高，底部固定「收起」。
     */
    public static void menu(Activity activity, String title, String[] items, int[] icons,
                            final Chooser chooser) {
        menu(activity, title, items, icons, -1, chooser);
    }

    /**
     * 操作菜单：左图标 + 文字的清单，用于「更多」这类入口。
     * 与 choose 的差别是不做单选、不出勾，行更高，底部固定「收起」。
     * dangerIndex 指向的项着朱红——那是「入口提示」（这一项危险），与确认弹窗的退路配色不同。
     */
    public static void menu(Activity activity, String title, String[] items, int[] icons,
                            final int dangerIndex, final Chooser chooser) {
        if (items == null || items.length == 0) {
            return;
        }
        // 菜单是纯动作清单，标题居中更像一枚签条，与下方居左图标行也不打架
        final Card card = card(activity, title);
        LinearLayout column = card.column;
        addDivider(activity, column);

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Ui.dp(activity, 5), 0, Ui.dp(activity, 5));

        for (int i = 0; i < items.length; i++) {
            final int index = i;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(activity, MENU_ROW_HEIGHT));
            row.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 11),
                    Ui.dp(activity, 22), Ui.dp(activity, 11));
            pressable(row, activity);

            if (icons != null && i < icons.length && icons[i] != 0) {
                ImageView icon = new ImageView(activity);
                icon.setImageResource(icons[i]);
                icon.setColorFilter(color(activity, R.color.ink2));
                LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                        Ui.dp(activity, 20), Ui.dp(activity, 20));
                iconParams.setMarginEnd(Ui.dp(activity, 15));
                row.addView(icon, iconParams);
            }

            TextView label = new TextView(activity);
            label.setText(items[i]);
            label.setTextSize(14.5f);
            label.setSingleLine(true);
            label.setLetterSpacing(0.02f);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setTextColor(color(activity,
                    i == dangerIndex ? R.color.vermilion : R.color.ink));
            row.addView(label, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    card.dialog.dismiss();
                    chooser.onChosen(index);
                }
            });
            list.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }

        // 项数不定（回收站可能很长），与 choose 同样限高滚动
        LimitedScrollView scroll = new LimitedScrollView(activity,
                (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.6f));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        scroll.addView(list, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        column.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        addDivider(activity, column);
        addCancel(activity, card, "收起");
        show(activity, card);
    }

    /**
     * 对象菜单：标题是被处置的那个对象（文件名），居左降一档；下面可跟一行副说明（原位置）。
     * 供回收站条目这类「对某一个文件动手」的场景用，与工具菜单的居中签条式标题区分开。
     * dangerIndex 指向的项着朱红——那是入口提示，这一项危险。
     */
    public static void menuItem(Activity activity, String title, String subtitle, String[] items,
                                int[] icons, final int dangerIndex, final Chooser chooser) {
        if (items == null || items.length == 0) {
            return;
        }
        final Card card = card(activity, title);
        LinearLayout column = card.column;
        if (subtitle != null && subtitle.length() > 0) {
            TextView sub = new TextView(activity);
            sub.setText(subtitle);
            sub.setTextSize(11.5f);
            sub.setTextColor(color(activity, R.color.ink3));
            sub.setGravity(Gravity.CENTER);          // 副标题随主标题居中
            sub.setSingleLine(true);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            sub.setPadding(Ui.dp(activity, 22), 0, Ui.dp(activity, 22), Ui.dp(activity, 10));
            column.addView(sub);
        }
        addDivider(activity, column);

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Ui.dp(activity, 5), 0, Ui.dp(activity, 5));

        for (int i = 0; i < items.length; i++) {
            final int index = i;
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Ui.dp(activity, MENU_ROW_HEIGHT));
            row.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 11),
                    Ui.dp(activity, 22), Ui.dp(activity, 11));
            pressable(row, activity);

            if (icons != null && i < icons.length && icons[i] != 0) {
                ImageView icon = new ImageView(activity);
                icon.setImageResource(icons[i]);
                icon.setColorFilter(color(activity, R.color.ink2));
                LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                        Ui.dp(activity, 20), Ui.dp(activity, 20));
                iconParams.setMarginEnd(Ui.dp(activity, 15));
                row.addView(icon, iconParams);
            }

            TextView label = new TextView(activity);
            label.setText(items[i]);
            label.setTextSize(14.5f);
            label.setSingleLine(true);
            label.setLetterSpacing(0.02f);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            label.setTextColor(color(activity,
                    i == dangerIndex ? R.color.vermilion : R.color.ink));
            row.addView(label, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    card.dialog.dismiss();
                    chooser.onChosen(index);
                }
            });
            list.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        column.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        addDivider(activity, column);
        addCancel(activity, card, "收起");
        show(activity, card);
    }

    public static void message(Activity activity, String title, String text) {
        message(activity, title, text, 8);
    }

    /**
     * 多行信息卡，行距可另给。默认 8dp 适合一段话；若是四行各自独立、
     * 又都没有字段名（如关于弹窗的版本 / 体积 / 作者 / 用途），行与行之间
     * 只能靠留白分清，那时给到 12dp 才不会读串。
     */
    public static void message(Activity activity, String title, String text, int lineSpacingDp) {
        final Card card = card(activity, title);
        card.column.addView(body(activity, text, lineSpacingDp), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        addDivider(activity, card.column);
        TextView ok = action(activity, "收起", color(activity, R.color.jade));
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                card.dialog.dismiss();
            }
        });
        card.column.addView(ok, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, ROW_HEIGHT)));
        show(activity, card);
    }

    /**
     * 详情信息卡：标题是被查看的对象（文件名），下方是可滚动、可长按选中的多行正文，
     * 底部固定一枚「知道了」。与工具菜单、确认弹窗同一套宣纸卡片语言。
     * 返回正文 TextView，调用方可在后台算完额外信息后追加进去。
     */
    public static TextView info(Activity activity, String title, String text) {
        final Card card = card(activity, title);

        final TextView body = new TextView(activity);
        body.setText(text);
        body.setTextSize(13);
        body.setTextColor(color(activity, R.color.ink2));
        body.setGravity(Gravity.START);
        body.setLineSpacing(Ui.dp(activity, 5), 1f);
        body.setTextIsSelectable(true);
        body.setPadding(Ui.dp(activity, 22), 0, Ui.dp(activity, 22), Ui.dp(activity, 14));

        LimitedScrollView scroll = new LimitedScrollView(activity,
                (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.7f));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        scroll.addView(body, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        card.column.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        addDivider(activity, card.column);
        TextView ok = action(activity, "知道了", color(activity, R.color.jade));
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                card.dialog.dismiss();
            }
        });
        card.column.addView(ok, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, ROW_HEIGHT)));
        show(activity, card);
        return body;
    }

    /** 结构化详情卡：字段可分组追加，供 FileInfo 分「基本 / 位置 / 扩展」逐组填充 */
    public interface InfoCard {
        /** 开新组：宣纸色带 + 上下细线（与图标菜单的分组同一语言） */
        void startGroup();

        /**
         * 组内追加一行字段；mono=true 时值用等宽字体 + 宣纸浅底块（MD5）。
         * 返回值视图供后台算完后原地回填（文件夹体积先占位「计算中…」）。
         */
        TextView addRow(String label, String value, boolean mono);

        /** 弹窗是否仍显示：后台任务据此判断还值不值得算下去 */
        boolean isOpen();
    }

    /**
     * 结构化详情卡（FileInfo 专用版式）：标题签条 + 对象小签 + 分组字段区 + 「知道了」。
     * 与 info() 的整段纯文本不同，字段逐行构建：标签 60dp 固定宽、值可折行，
     * 行间细分隔线、组间宣纸色带；返回 InfoCard，调用方可先填基本组，
     * 后台算完扩展字段再回到 UI 线程 startGroup 追加。
     */
    public static InfoCard infoCard(final Activity activity, String title, String subtitle) {
        final Card card = card(activity, title);
        LinearLayout column = card.column;
        addSubLabel(activity, column, subtitle);
        addDivider(activity, column);

        final LimitedScrollView scroll = new LimitedScrollView(activity,
                (int) (activity.getResources().getDisplayMetrics().heightPixels * 0.7f));
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setFillViewport(false);
        column.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // ScrollView 只能有一个直接子：分组、分隔线、色带全部塞进 content 容器。
        // 否则 startGroup() 再往 scroll 直接 addView 会抛
        // IllegalStateException: ScrollView can host only one direct child（1.1.6 真机崩溃点）。
        final LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        addDivider(activity, column);
        TextView ok = action(activity, "知道了", color(activity, R.color.jade));
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                card.dialog.dismiss();
            }
        });
        column.addView(ok, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, ROW_HEIGHT)));
        show(activity, card);

        return new InfoCard() {
            private LinearLayout group = newGroup();

            private LinearLayout newGroup() {
                LinearLayout g = new LinearLayout(activity);
                g.setOrientation(LinearLayout.VERTICAL);
                g.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 5), Ui.dp(activity, 22), Ui.dp(activity, 7));
                content.addView(g, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
                return g;
            }

            @Override
            public void startGroup() {
                // 宣纸色带夹上下细线，和图标菜单分组一致
                content.addView(newLine(activity), new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 1));
                View band = new View(activity);
                band.setBackgroundColor(color(activity, R.color.paper));
                content.addView(band, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 7)));
                content.addView(newLine(activity), new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 1));
                group = newGroup();
            }

            @Override
            public TextView addRow(String label, String value, boolean mono) {
                // 组内行间细线：加在上一行下方，避免组尾与分组带叠双线
                int count = group.getChildCount();
                if (count > 0) {
                    group.addView(newLine(activity), new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, 1));
                }
                LinearLayout row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);

                TextView k = new TextView(activity);
                k.setText(label);
                k.setTextSize(12);
                k.setTextColor(color(activity, R.color.ink3));
                k.setLetterSpacing(0.06f);
                LinearLayout.LayoutParams kParams = new LinearLayout.LayoutParams(
                        Ui.dp(activity, 60), LinearLayout.LayoutParams.WRAP_CONTENT);
                kParams.topMargin = Ui.dp(activity, 2);
                kParams.setMarginEnd(Ui.dp(activity, 14));
                row.addView(k, kParams);

                TextView v = new TextView(activity);
                v.setText(value);
                v.setTextColor(color(activity, R.color.ink));
                if (mono) {
                    v.setTextSize(11);
                    v.setTypeface(Typeface.MONOSPACE);
                    v.setBackgroundResource(R.drawable.bg_md5);
                    v.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 7),
                            Ui.dp(activity, 10), Ui.dp(activity, 7));
                } else {
                    v.setTextSize(13);
                    v.setPadding(0, Ui.dp(activity, 2), 0, 0);
                }
                row.addView(v, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

                group.addView(row, rowParams);
                return v;
            }

            @Override
            public boolean isOpen() {
                return card.dialog.isShowing();
            }
        };
    }

    /** 单条操作卡的字段句柄：值视图供后台算完回填（如文件夹体积），isOpen 供中止判断 */
    public interface ItemCard {
        /** 第 index 行的值视图；越界返回 null */
        TextView value(int index);

        /** 弹窗是否仍显示 */
        boolean isOpen();
    }

    /**
     * 单条操作卡（回收站单击用）：标题 + 居中可换行副标题 + 单组字段表 + 底部图标按钮行。
     *
     * <p>与 {@link #infoCard} 的差别：字段少、不滚动；底部不是「知道了」，而是若干等宽胶囊按钮，
     * 图标色随文字走（主按钮白字白图标，危险按钮朱砂）。字段表只有一组，不画宣纸色带与组间线。
     *
     * <p>副标题按调用方给的换行符排（如「剩 N 天」独占末行），整体居中；长路径靠
     * {@code TextView} 自身折行，调用方应先把「/」换成「/＋零宽空格」以免把英文词切开。
     */
    public static ItemCard actionCard(final Activity activity, String title, CharSequence subtitle,
                                      String[][] rows, final String[] actions, int[] icons,
                                      final int dangerIndex, final Chooser chooser) {
        final Card card = card(activity, title);
        LinearLayout column = card.column;

        TextView sub = new TextView(activity);
        sub.setText(subtitle);
        sub.setTextSize(11);
        sub.setTextColor(color(activity, R.color.ink3));
        sub.setGravity(Gravity.CENTER);
        sub.setLetterSpacing(0.08f);
        sub.setLineSpacing(Ui.dp(activity, 2), 1f);
        sub.setMaxLines(4);
        sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
        sub.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 2),
                Ui.dp(activity, 22), Ui.dp(activity, 10));
        column.addView(sub, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        addDivider(activity, column);

        final List<TextView> values = new ArrayList<>();
        LinearLayout group = new LinearLayout(activity);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 5),
                Ui.dp(activity, 22), Ui.dp(activity, 7));
        for (int i = 0; rows != null && i < rows.length; i++) {
            if (i > 0) {
                group.addView(newLine(activity), new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, 1));
            }
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, Ui.dp(activity, 7), 0, Ui.dp(activity, 7));

            TextView k = new TextView(activity);
            k.setText(rows[i][0]);
            k.setTextSize(12);
            k.setTextColor(color(activity, R.color.ink3));
            k.setLetterSpacing(0.06f);
            LinearLayout.LayoutParams kParams = new LinearLayout.LayoutParams(
                    Ui.dp(activity, 60), LinearLayout.LayoutParams.WRAP_CONTENT);
            kParams.topMargin = Ui.dp(activity, 2);
            kParams.setMarginEnd(Ui.dp(activity, 14));
            row.addView(k, kParams);

            TextView v = new TextView(activity);
            v.setText(rows[i][1]);
            v.setTextSize(13);
            v.setTextColor(color(activity, R.color.ink));
            v.setLineSpacing(Ui.dp(activity, 2), 1f);
            row.addView(v, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            values.add(v);
            group.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        column.addView(group, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        addDivider(activity, column);

        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 12),
                Ui.dp(activity, 16), Ui.dp(activity, 14));
        for (int i = 0; i < actions.length; i++) {
            final int index = i;
            boolean primary = i == 0;
            boolean danger = i == dangerIndex;

            LinearLayout pill = new LinearLayout(activity);
            pill.setOrientation(LinearLayout.HORIZONTAL);
            pill.setGravity(Gravity.CENTER);
            if (primary) {
                pill.setBackground(Ui.roundRect(activity, color(activity, R.color.jade), 14, 0, 0));
            } else {
                pill.setBackground(Ui.roundRect(activity, color(activity, R.color.card), 14,
                        color(activity, R.color.line), 1));
            }
            int fg = color(activity, primary ? R.color.card
                    : (danger ? R.color.vermilion : R.color.ink2));

            if (icons != null && i < icons.length && icons[i] != 0) {
                ImageView icon = new ImageView(activity);
                icon.setImageResource(icons[i]);
                icon.setColorFilter(fg);
                LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                        Ui.dp(activity, 16), Ui.dp(activity, 16));
                iconParams.setMarginEnd(Ui.dp(activity, 7));
                pill.addView(icon, iconParams);
            }

            TextView label = new TextView(activity);
            label.setText(actions[i]);
            label.setTextSize(13.5f);
            label.setSingleLine(true);
            label.setIncludeFontPadding(false);
            label.setTextColor(fg);
            pill.addView(label);

            pressable(pill, activity);
            pill.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    card.dialog.dismiss();
                    chooser.onChosen(index);
                }
            });

            LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(0,
                    Ui.dp(activity, 44), 1f);
            pillParams.leftMargin = i == 0 ? 0 : Ui.dp(activity, 11);
            bar.addView(pill, pillParams);
        }
        column.addView(bar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        show(activity, card);

        return new ItemCard() {
            @Override
            public TextView value(int index) {
                return index >= 0 && index < values.size() ? values.get(index) : null;
            }

            @Override
            public boolean isOpen() {
                return card.dialog.isShowing();
            }
        };
    }

    /** 1dp 细分隔线（详情卡行间与分组带共用） */
    private static View newLine(Activity activity) {
        View line = new View(activity);
        line.setBackgroundColor(color(activity, R.color.lineSoft));
        return line;
    }

    public static void confirm(Activity activity, String title, String text, String positive,
                               final Runnable action) {
        final Card card = card(activity, title);
        card.column.addView(body(activity, text), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        addDivider(activity, card.column);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);

        // 危险动作不强调：执行动词退灰居左，取消朱红居右，别把视线往红上引
        TextView ok = action(activity, positive, color(activity, R.color.ink2));
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                card.dialog.dismiss();
                action.run();
            }
        });
        row.addView(ok, new LinearLayout.LayoutParams(0, Ui.dp(activity, ROW_HEIGHT), 1f));

        View split = new View(activity);
        split.setBackgroundColor(color(activity, R.color.lineSoft));
        row.addView(split, new LinearLayout.LayoutParams(Ui.dp(activity, 1), Ui.dp(activity, ROW_HEIGHT)));

        TextView cancel = action(activity, "取消", color(activity, R.color.vermilion));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                card.dialog.dismiss();
            }
        });
        row.addView(cancel, new LinearLayout.LayoutParams(0, Ui.dp(activity, ROW_HEIGHT), 1f));

        card.column.addView(row, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        show(activity, card);
    }

    /** 单行文字输入，确定后走校验回调 */
    public static void input(Activity activity, String title, String initial, String hint,
                             final InputHandler handler) {
        input(activity, title, initial, hint, 0, handler);
    }

    /**
     * 单行文字输入，maxLength 大于 0 时限制可输入的字符数（0 表示不限）。
     * 文件名不宜过长：超过 30 字在列表里会被省略号吃掉，也难在不同 App 间传递。
     */
    public static void input(Activity activity, String title, String initial, String hint,
                             int maxLength, final InputHandler handler) {
        inputWithSuffix(activity, title, initial, hint, null, maxLength, handler);
    }

    /**
     * 单行输入，右侧挂一段只读后缀文本（如「.TXT」）。后缀传空时输入框自动铺满。
     * 供重命名用：文件类型不该在这一步改动，所以只做提示 —— 不带框、不可点。
     */
    public static void inputWithSuffix(Activity activity, String title, String initial, String hint,
                                       final String suffix, int maxLength,
                                       final InputHandler handler) {
        Tail tail = null;
        if (suffix != null && suffix.length() > 0) {
            tail = new Tail() {
                @Override
                public View create(Activity activity, EditText edit) {
                    TextView view = new TextView(activity);
                    view.setText(suffix);
                    view.setTextSize(14);
                    view.setTextColor(color(activity, R.color.ink3));
                    view.setSingleLine(true);
                    view.setGravity(Gravity.CENTER_VERTICAL);
                    view.setPadding(Ui.dp(activity, 9), 0, 0, 0);
                    return view;
                }
            };
        }
        inputCard(activity, title, initial, hint, maxLength, tail, new Confirm() {
            @Override
            public boolean run(String text) {
                return handler.onInput(text);
            }
        });
    }

    /** 输入框右侧可挂的附加控件；返回 null 表示不加 */
    private interface Tail {
        View create(Activity activity, EditText edit);
    }

    /** 确定按钮的判定：true 关窗，false 留着让用户改 */
    private interface Confirm {
        boolean run(String text);
    }

    /**
     * 输入卡片的骨架：标题 + 一行输入（右侧可挂附加控件）+ 确定 / 取消。
     * 重命名、新建文件夹、新建文件共用这一套，免得三处各写一遍按钮行。
     */
    private static void inputCard(Activity activity, String title, String initial, String hint,
                                  int maxLength, Tail tail, final Confirm confirm) {
        final Card card = card(activity, title);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowParams.setMarginStart(Ui.dp(activity, 22));
        rowParams.setMarginEnd(Ui.dp(activity, 22));
        rowParams.bottomMargin = Ui.dp(activity, 18);
        card.column.addView(row, rowParams);

        final EditText edit = new EditText(activity);
        edit.setSingleLine(true);
        // 过滤先于赋值：重命名超长文件名时，预填的初始名也会被截到上限，
        // 否则输入框里能留着几十字的旧名，一按确定又写回磁盘
        if (maxLength > 0) {
            edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(maxLength)});
        }
        edit.setText(initial);
        edit.setHint(hint);
        edit.setSelection(edit.getText().length());
        edit.setTextSize(15);
        edit.setTextColor(color(activity, R.color.ink));
        edit.setHintTextColor(color(activity, R.color.ink3));
        edit.setBackground(Ui.roundRect(activity, color(activity, R.color.card), 10,
                color(activity, R.color.line), 1f));
        edit.setMinHeight(Ui.dp(activity, 46));
        edit.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 12),
                Ui.dp(activity, 12), Ui.dp(activity, 12));
        row.addView(edit, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        if (tail != null) {
            View extra = tail.create(activity, edit);
            if (extra != null) {
                // 不传 params：附加控件自己定宽高，后缀文本随字数自适应
                row.addView(extra);
            }
        }

        addDivider(activity, card.column);

        LinearLayout btnRow = new LinearLayout(activity);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);

        // 与确认弹窗同一方向：执行动作居左，取消作为退路居右
        TextView ok = action(activity, "确定", color(activity, R.color.ink));
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 校验不过就留着，输入内容不清空
                if (confirm.run(edit.getText().toString())) {
                    card.dialog.dismiss();
                }
            }
        });
        btnRow.addView(ok, new LinearLayout.LayoutParams(0, Ui.dp(activity, ROW_HEIGHT), 1f));

        View split = new View(activity);
        split.setBackgroundColor(color(activity, R.color.lineSoft));
        btnRow.addView(split, new LinearLayout.LayoutParams(
                Ui.dp(activity, 1), Ui.dp(activity, ROW_HEIGHT)));

        TextView cancel = action(activity, "取消", color(activity, R.color.vermilion));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                card.dialog.dismiss();
            }
        });
        btnRow.addView(cancel, new LinearLayout.LayoutParams(0, Ui.dp(activity, ROW_HEIGHT), 1f));

        card.column.addView(btnRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        show(activity, card);

        edit.requestFocus();
        edit.post(new Runnable() {
            @Override
            public void run() {
                InputMethodManager imm = (InputMethodManager) edit.getContext()
                        .getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT);
                }
            }
        });
    }

    /** 带类型下拉的输入回调：拿到名称与后缀，由调用方决定怎么拼 */
    public interface TypedInputHandler {
        boolean onInput(String name, String ext);
    }

    /**
     * 单行输入 + 右侧类型下拉，名称与后缀在一张卡片里一次填完。
     * 早先是「先弹类型清单、再弹输入框」两级，选完类型才发现名字要改，得退回去重来。
     * typeLabels 是下拉里的完整条目（如「TXT　纯文本」），typeExts 与之一一对应；
     * 按钮上只放后缀本身，横向空间留给输入框。
     */
    public static void inputWithType(Activity activity, String title, String initial, String hint,
                                     final String[] typeLabels, final String[] typeExts,
                                     int initialIndex, int maxLength,
                                     final TypedInputHandler handler) {
        if (typeLabels == null || typeExts == null || typeExts.length == 0
                || typeLabels.length != typeExts.length) {
            return;
        }
        // 当前项放在单元素数组里：匿名内部类要改它，而索引本身不必是成员
        final int[] picked = {Math.max(0, Math.min(initialIndex, typeExts.length - 1))};

        Tail tail = new Tail() {
            @Override
            public View create(final Activity act, final EditText edit) {
                final TextView picker = new TextView(act);
                picker.setText(suffixLabel(typeExts[picked[0]]));
                picker.setTextSize(14);
                picker.setTextColor(color(act, R.color.ink));
                picker.setGravity(Gravity.CENTER);
                picker.setSingleLine(true);
                // 与输入框同款描边圆角；点击反馈用圆角 ripple，selectableItemBackground 会盖掉描边
                picker.setBackground(new RippleDrawable(ColorStateList.valueOf(0x1F1F2421),
                        Ui.roundRect(act, color(act, R.color.card), 10,
                                color(act, R.color.line), 1f),
                        Ui.roundRect(act, color(act, R.color.card), 10,
                                color(act, R.color.line), 1f)));
                LinearLayout.LayoutParams pickerParams = new LinearLayout.LayoutParams(
                        Ui.dp(act, 84), Ui.dp(act, 46));
                pickerParams.setMarginStart(Ui.dp(act, 8));
                picker.setLayoutParams(pickerParams);

                picker.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        showTypePopup(act, picker, typeLabels, typeExts, picked[0],
                                new Chooser() {
                                    @Override
                                    public void onChosen(int index) {
                                        picked[0] = index;
                                        picker.setText(suffixLabel(typeExts[index]));
                                        // 选完把焦点交回输入框，接着打字，不用再点一次
                                        edit.requestFocus();
                                        edit.post(new Runnable() {
                                            @Override
                                            public void run() {
                                                InputMethodManager imm =
                                                        (InputMethodManager) edit.getContext()
                                                        .getSystemService(
                                                                Context.INPUT_METHOD_SERVICE);
                                                if (imm != null) {
                                                    imm.showSoftInput(edit,
                                                            InputMethodManager.SHOW_IMPLICIT);
                                                }
                                            }
                                        });
                                    }
                                });
                    }
                });
                return picker;
            }
        };

        inputCard(activity, title, initial, hint, maxLength, tail, new Confirm() {
            @Override
            public boolean run(String text) {
                return handler.onInput(text, typeExts[picked[0]]);
            }
        });
    }

    /** 类型按钮上的文字：带点的后缀，按钮本身就是可点的，不再画展开箭头 */
    private static String suffixLabel(String ext) {
        return "." + ext.toUpperCase(Locale.US);
    }

    /**
     * 锚在类型按钮下方的下拉清单。用 PopupWindow 而不是再开一个 Dialog：
     * 两个 Dialog 叠加时底下那层会再压一次蒙版，画面发脏，也不像「下拉」。
     */
    private static void showTypePopup(final Activity activity, View anchor, String[] labels,
                                      String[] exts, int checked, final Chooser chooser) {
        final int rowHeight = Ui.dp(activity, 44);
        final PopupWindow popup = new PopupWindow(activity);

        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, Ui.dp(activity, 5), 0, Ui.dp(activity, 5));

        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            boolean on = i == checked;

            TextView item = new TextView(activity);
            item.setText(labels[i]);
            item.setTextSize(14);
            item.setSingleLine(true);
            item.setEllipsize(android.text.TextUtils.TruncateAt.END);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setTextColor(color(activity, on ? R.color.jade : R.color.ink));
            item.setPadding(Ui.dp(activity, 16), 0, Ui.dp(activity, 14), 0);
            pressable(item, activity);
            item.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    popup.dismiss();
                    chooser.onChosen(index);
                }
            });
            list.addView(item, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, rowHeight));
        }

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(list, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));

        // 底部常驻一行「共 N 种」：清单本来就长，得让人知道还有多少没翻到，
        // 也顺带交代了这个弹层是「全部类型」而不是随手列的几个
        TextView footer = new TextView(activity);
        footer.setText("共 " + labels.length + " 种");
        footer.setTextSize(12);
        footer.setTextColor(color(activity, R.color.ink3));
        footer.setGravity(Gravity.CENTER);
        footer.setLetterSpacing(0.06f);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackgroundResource(R.drawable.bg_dialog);
        box.setClipToOutline(true);
        box.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        box.addView(footer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 32)));

        int width = Ui.dp(activity, 238);
        int height = Math.min(labels.length * rowHeight + Ui.dp(activity, 42),
                Ui.dp(activity, 330));
        popup.setContentView(box);
        popup.setWidth(width);
        popup.setHeight(height);
        popup.setFocusable(true);
        popup.setOutsideTouchable(true);
        // 背景不设成透明 drawable，点外部就不会收起（PopupWindow 的老毛病）
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setElevation(Ui.dp(activity, 10));
        // 右对齐到锚点，向左展开，避免超出屏幕右边
        popup.showAsDropDown(anchor, anchor.getWidth() - width, Ui.dp(activity, 6));
    }

    /** 顶部搜索浮层的回调：拿到关键词后交给搜索页 */
    public interface SearchHandler {
        void onSearch(String keyword);
    }

    /**
     * 搜索浮层：蒙版压暗整屏，最上面一只搜索框。
     * 回车或点「搜索」才关窗交词，点空白处只收起、不检索。
     */
    public static void search(final Activity activity, final SearchHandler handler) {
        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        final Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setGravity(Gravity.TOP);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    | WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
        }

        FrameLayout root = new FrameLayout(activity);

        // 自绘蒙版：Dialog 自带的 dim 只有黑色，压到纸本底上发脏，改用墨色。
        // 取 73%：比弹窗的 45% 沉，底下的文件名不抢戏；但不压到全黑，留一点纸本底色
        View scrim = new View(activity);
        scrim.setBackgroundColor(0xBA1F2421);
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        root.addView(scrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        // 浮层背景做成半透明纸卡：比弹窗卡片更透一点，压着下面内容仍能透出纸本底色
        box.setBackground(Ui.roundRect(activity, 0xE6FFFDF7, 16,
                color(activity, R.color.line), 1));
        box.setClipToOutline(true);

        ImageView glass = new ImageView(activity);
        glass.setImageResource(R.drawable.ic_search);
        Ui.tint(glass, color(activity, R.color.ink3));
        LinearLayout.LayoutParams glassParams = new LinearLayout.LayoutParams(
                Ui.dp(activity, 17), Ui.dp(activity, 17));
        glassParams.setMarginStart(Ui.dp(activity, 15));
        box.addView(glass, glassParams);

        final EditText edit = new EditText(activity);
        edit.setSingleLine(true);
        edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(SEARCH_MAX)});
        edit.setHint("搜索文件名、后缀");
        edit.setHintTextColor(color(activity, R.color.ink3));
        edit.setTextSize(15);
        edit.setTextColor(color(activity, R.color.ink));
        edit.setBackground(null);
        edit.setInputType(EditorInfo.TYPE_CLASS_TEXT);
        edit.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        edit.setPadding(Ui.dp(activity, 11), Ui.dp(activity, 14),
                Ui.dp(activity, 8), Ui.dp(activity, 14));
        box.addView(edit, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView go = new TextView(activity);
        go.setText("搜索");
        go.setTextSize(14);
        go.setTextColor(color(activity, R.color.jade));
        go.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 14),
                Ui.dp(activity, 15), Ui.dp(activity, 14));
        pressable(go, activity);
        go.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                submitSearch(activity, dialog, edit, handler);
            }
        });
        box.addView(go, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        edit.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    submitSearch(activity, dialog, edit, handler);
                    return true;
                }
                return false;
            }
        });

        FrameLayout.LayoutParams boxParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        boxParams.gravity = Gravity.TOP;
        // 窗口本身已在状态栏之下；60dp 让浮层再落下一层，同时仍在首屏上三分之内，不挡历史列表
        boxParams.topMargin = Ui.dp(activity, 60);
        boxParams.setMarginStart(Ui.dp(activity, 18));
        boxParams.setMarginEnd(Ui.dp(activity, 18));
        root.addView(box, boxParams);

        dialog.setContentView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        dialog.show();
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }

        edit.requestFocus();
        edit.post(new Runnable() {
            @Override
            public void run() {
                InputMethodManager imm = (InputMethodManager) edit.getContext()
                        .getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT);
                }
            }
        });
    }

    private static void submitSearch(Activity activity, Dialog dialog, EditText edit,
                                     SearchHandler handler) {
        String keyword = edit.getText().toString().trim();
        if (keyword.length() == 0) {
            Ui.toast(activity, "请输入要搜索的关键词");
            return;
        }
        InputMethodManager imm = (InputMethodManager) activity
                .getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            imm.hideSoftInputFromWindow(edit.getWindowToken(), 0);
        }
        dialog.dismiss();
        handler.onSearch(keyword);
    }

    // ---------------- 卡片与控件 ----------------

    private static final class Card {
        Dialog dialog;
        LinearLayout column;
    }

    /** 卡片骨架：主标题一律居中，与副标题、正文、按钮的重心对齐 */
    private static Card card(Activity activity, String title) {
        Card card = new Card();

        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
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
        card.dialog = dialog;
        card.column = column;

        if (title != null && title.length() > 0) {
            TextView heading = new TextView(activity);
            heading.setText(title);
            heading.setTextSize(15);
            heading.setTextColor(color(activity, R.color.ink));
            heading.setTypeface(Typeface.create("serif", Typeface.NORMAL));
            heading.setGravity(Gravity.CENTER);
            heading.setSingleLine(true);
            heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
            // 上下留白相等，标题才在标题区里真正四向居中：
            // Gravity.CENTER 虽含垂直分量，但单行 + wrap_content 没有富余高度可分，
            // 上下 padding 一旦不等（原 18/13），文字就会整体偏上
            heading.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 16),
                    Ui.dp(activity, 22), Ui.dp(activity, 16));
            column.addView(heading, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        return card;
    }

    private static void show(Activity activity, Card card) {
        // Activity 正在销毁（用户已退出）或窗口令牌失效时，dialog.show() 抛 BadTokenException，
        // 表现为整个 App 闪退。删除、复制等都在后台线程跑，回调里再弹窗时这种时序完全可能出现；
        // 弹窗弹不出来只是少一次交互，崩掉代价太大，这里静默放弃。
        if (activity == null || activity.isFinishing()) {
            return;
        }
        try {
            card.dialog.show();
        } catch (RuntimeException e) {
            return;
        }
        Window window = card.dialog.getWindow();
        if (window == null) {
            return;
        }
        int screen = activity.getResources().getDisplayMetrics().widthPixels;
        int width = Math.min(Ui.dp(activity, CARD_MAX_WIDTH), screen - Ui.dp(activity, 48));
        window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
    }

    private static void addDivider(Activity activity, LinearLayout column) {
        View line = new View(activity);
        line.setBackgroundColor(color(activity, R.color.lineSoft));
        column.addView(line, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 1)));
    }

    private static void addCancel(final Activity activity, final Card card, String label) {
        TextView cancel = action(activity, label, color(activity, R.color.ink2));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                card.dialog.dismiss();
            }
        });
        card.column.addView(cancel, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, ROW_HEIGHT)));
    }

    private static TextView body(Activity activity, String text) {
        return body(activity, text, 8);
    }

    private static TextView body(Activity activity, String text, int lineSpacingDp) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(13);
        view.setTextColor(color(activity, R.color.ink2));
        // 一段话居中：标题、正文、按钮三段对称，重心才稳（真机此前漏设 gravity，导致左对齐）
        view.setGravity(Gravity.CENTER);
        // 行距给足：多行信息挤在一起会读串，8dp 是四行以内的舒适值
        view.setLineSpacing(Ui.dp(activity, lineSpacingDp), 1f);
        view.setPadding(Ui.dp(activity, 22), 0, Ui.dp(activity, 22), Ui.dp(activity, 18));
        return view;
    }

    private static TextView action(Activity activity, String label, int textColor) {
        TextView view = new TextView(activity);
        view.setText(label);
        view.setTextSize(14);
        view.setTextColor(textColor);
        view.setGravity(Gravity.CENTER);
        view.setSingleLine(true);
        pressable(view, activity);
        return view;
    }

    /**
     * 给可点的视图加水波纹。
     *
     * <p>坑：{@code selectableItemBackground} 是**透明的水波纹背景**，直接
     * {@code setBackgroundResource} 会把调用方刚设好的背景整个冲掉——胶囊实心的玉青、
     * 危险项的朱砂描边、筛选芯片的圆角底全都会消失，只剩文字色压在卡片底色上。
     * 回收站字段卡就踩过这个坑：白字 + 被冲成透明 → 「放回原处」整块看不见。
     *
     * <p>所以分两路：视图已有背景时把水波纹放到前景（API 23+），背景原样保留；
     * 没有背景的视图仍沿用背景水波纹，保持原有观感。
     */
    static void pressable(View view, Activity activity) {
        TypedValue value = new TypedValue();
        if (!activity.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackground, value, true)) {
            return;
        }
        if (view.getBackground() != null
                && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
            view.setForeground(activity.getDrawable(value.resourceId));
        } else {
            view.setBackgroundResource(value.resourceId);
        }
    }

    private static int color(Activity activity, int resource) {
        return activity.getResources().getColor(resource);
    }

    /** 限制最大高度的滚动容器，避免长列表撑出屏幕 */
    private static final class LimitedScrollView extends ScrollView {
        private final int maxHeight;

        LimitedScrollView(Context context, int maxHeight) {
            super(context);
            this.maxHeight = maxHeight;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
            if (getMeasuredHeight() > maxHeight) {
                setMeasuredDimension(getMeasuredWidth(), maxHeight);
            }
        }
    }
}
