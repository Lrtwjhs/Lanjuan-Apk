package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.RestorePlan;
import com.lrtwjhs.lanjuan.core.TypeRegistry;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * 回收站「放回原处」的二次确认卡，单条与多选共用同一张（用户定案 2026-10-30）。
 *
 * <p>版式沿用复制/移动确认（TransferPrompt）：24dp 圆角卡 + 20sp 衬线标题、名单独立圆角容器、
 * 底部 46dp 胶囊按钮。差异点（均按静态图 ui-fix-1030h 定稿）：
 * 标题「N 项放回原处」的 N 置灰；说明区左对齐条款列表，首句「放回原处存在以下几个问题」居中无冒号；
 * 问题数量词与跳过句总和朱红、条款里的「继续」青玉；名单行是回收站列表行样式
 * （36dp 类型徽章 + 名字 + 原位置副行），问题行右侧挂回收站同款小签——浅红底、
 * 0.40 透明红框、4dp 圆角（重 / 创 / 无原位置），
 * 名单按 重 → 创 → 无原位置 → 正常 置顶排序，最多可视 5 行、超出内部滑动。
 *
 * <p>按钮规则：有问题且有正常项才出现「跳过」（忽略全部带签项，只放回正常项）；
 * 全正常或全都有问题时只有「继续 / 取消」。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class RestorePrompt {

    /** 结果回调：skipped 为 true 表示用户选择跳过，调用方只应处理无签（NORMAL）项 */
    public interface Callback {
        void onDone(boolean skipped);
    }

    /** 名单一行：名字 + 实体（判目录与徽章用，卷未就绪可为 null）+ 类别 + 副行 */
    public static final class Row {
        public final String name;
        public final File file;
        public final int category;
        public final String subLine;

        public Row(String name, File file, int category, String subLine) {
            this.name = name;
            this.file = file;
            this.category = category;
            this.subLine = subLine;
        }
    }

    /** 名单每行高度与可视行数 */
    private static final int ROW_DP = 52;
    private static final int VISIBLE_ROWS = 5;

    private RestorePrompt() {
    }

    public static void show(final Activity activity, List<Row> data, final Callback callback) {
        if (data == null || data.isEmpty()) {
            return;
        }
        // 置顶排序：重 → 创 → 无原位置 → 正常（RestorePlan 取值即排序键，稳定排序保组内原序）
        final List<Row> rows = new ArrayList<>(data);
        Collections.sort(rows, new Comparator<Row>() {
            @Override
            public int compare(Row a, Row b) {
                return a.category - b.category;
            }
        });
        int total = rows.size();
        int dup = 0, rebuild = 0, noPlace = 0;
        for (Row row : rows) {
            if (row.category == RestorePlan.DUP) {
                dup++;
            } else if (row.category == RestorePlan.REBUILD) {
                rebuild++;
            } else if (row.category == RestorePlan.NO_PLACE) {
                noPlace++;
            }
        }
        int flagged = RestorePlan.flagged(dup, rebuild, noPlace);
        boolean skippable = flagged > 0 && flagged < total;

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

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(activity, 18), dp(activity, 22), dp(activity, 18), dp(activity, 17));
        card.setBackground(Ui.roundRect(activity, color(activity, R.color.card), 24,
                color(activity, R.color.line), 1));
        card.setClipToOutline(true);
        card.setElevation(dp(activity, 18));
        dialog.setContentView(card, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 标题：「N 项放回原处」——只把数字改成墨色，其余保持原样
        TextView heading = new TextView(activity);
        String num = String.valueOf(total);
        SpannableString title = new SpannableString(num + " 项放回原处");
        title.setSpan(new ForegroundColorSpan(color(activity, R.color.ink)), 0, num.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        heading.setText(title);
        heading.setTextSize(20);
        heading.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        heading.setTextColor(color(activity, R.color.ink));
        heading.setGravity(Gravity.CENTER);
        heading.setSingleLine(true);
        heading.setLetterSpacing(0.04f);
        heading.setIncludeFontPadding(false);
        card.addView(heading, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (flagged > 0) {
            // 首句：居中、无冒号
            TextView head = new TextView(activity);
            head.setText("放回原处存在以下几个问题");
            head.setTextSize(12);
            head.setTextColor(color(activity, R.color.ink2));
            head.setGravity(Gravity.CENTER);
            head.setIncludeFontPadding(false);
            head.setLetterSpacing(0.08f);
            LinearLayout.LayoutParams headParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            headParams.topMargin = dp(activity, 14);
            card.addView(head, headParams);

            // 条款：数量词朱红、「继续」青玉；跳过句带细分隔线，只在有意义时出现
            TextView body = new TextView(activity);
            body.setText(buildClauses(activity, dup, rebuild, noPlace));
            body.setTextSize(12.5f);
            body.setTextColor(color(activity, R.color.ink2));
            body.setLineSpacing(dp(activity, 5), 1f);
            LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bodyParams.topMargin = dp(activity, 8);
            card.addView(body, bodyParams);
            if (skippable) {
                View rule = new View(activity);
                rule.setBackgroundColor(color(activity, R.color.line));
                LinearLayout.LayoutParams ruleParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 1));
                ruleParams.topMargin = dp(activity, 9);
                card.addView(rule, ruleParams);

                TextView skip = new TextView(activity);
                skip.setText(buildSkipLine(activity, flagged, total));
                skip.setTextSize(12.5f);
                skip.setTextColor(color(activity, R.color.ink2));
                skip.setLineSpacing(dp(activity, 4), 1f);
                LinearLayout.LayoutParams skipParams = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                skipParams.topMargin = dp(activity, 8);
                card.addView(skip, skipParams);
            }
        } else {
            // 全正常：一句居中确认
            TextView body = new TextView(activity);
            String n = String.valueOf(total);
            String all = "确认将这 " + n + " 项放回各自原位置？";
            SpannableString span = new SpannableString(all);
            int start = all.indexOf(n);
            span.setSpan(new ForegroundColorSpan(color(activity, R.color.jade)), start,
                    start + n.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            span.setSpan(new StyleSpan(Typeface.BOLD), start, start + n.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            body.setText(span);
            body.setTextSize(12.5f);
            body.setTextColor(color(activity, R.color.ink2));
            body.setGravity(Gravity.CENTER);
            body.setLineSpacing(dp(activity, 4), 1f);
            LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bodyParams.topMargin = dp(activity, 14);
            card.addView(body, bodyParams);
        }

        // 名单：独立圆角容器，最多可视 5 行，超出内部滑动；
        // 高度按行数自适应，并补上列表自身 3dp 上下内边距，行高才刚好填满、内容居中
        card.addView(buildList(activity, rows), marginTop(activity,
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(activity, Math.min(rows.size(), VISIBLE_ROWS) * ROW_DP + 6),
                flagged > 0 ? 12 : 14));

        // 按钮：继续 / 跳过 / 取消
        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 46));
        actionsParams.topMargin = dp(activity, 14);
        actions.addView(pill(activity, "继续", true, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
                callback.onDone(false);
            }
        }), weightParams(activity, 0));
        if (skippable) {
            actions.addView(pill(activity, "跳过", false, false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                    callback.onDone(true);
                }
            }), weightParams(activity, 11));
        }
        actions.addView(pill(activity, "取消", false, true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        }), weightParams(activity, 11));
        card.addView(actions, actionsParams);

        dialog.show();
    }

    // ── 说明区 ──────────────────────────────────────────────────────────────

    /**
     * 条款三行：数量词朱红、「继续」青玉，按 0 的类别不出现。跳过句不在这里——
     * 它带自己的细分隔线，调用方单独拼在条款下面。
     */
    private static CharSequence buildClauses(Activity activity, int dup, int rebuild, int noPlace) {
        SpanBuilder sb = new SpanBuilder();
        int jade = color(activity, R.color.jade);
        int vermilion = color(activity, R.color.vermilion);
        if (dup > 0) {
            sb.colored(String.valueOf(dup), vermilion).plain(" 项已有重名，")
                    .colored("继续", jade).plain("将按「(恢复)」自动改名，不会覆盖已有文件。\n");
        }
        if (rebuild > 0) {
            sb.colored(String.valueOf(rebuild), vermilion).plain(" 项原目录结构已不存在，")
                    .colored("继续", jade).plain("将重新创建原目录结构。\n");
        }
        if (noPlace > 0) {
            sb.colored(String.valueOf(noPlace), vermilion).plain(" 项找不到原位置，")
                    .colored("继续", jade).plain("将放置在根目录下。");
        }
        return sb.build();
    }

    /** 跳过句：总和朱红、剩余项数青玉 */
    private static CharSequence buildSkipLine(Activity activity, int flagged, int total) {
        SpanBuilder sb = new SpanBuilder();
        sb.plain("跳过，则忽略以上 ")
                .colored(String.valueOf(flagged), color(activity, R.color.vermilion))
                .plain(" 项，将剩下的 ")
                .colored(String.valueOf(total - flagged), color(activity, R.color.jade))
                .plain(" 项放回原处。");
        return sb.build();
    }

    /** 边拼边记着色区间的纯文本构建器，避免事后按词查找导致的错位 */
    private static final class SpanBuilder {
        private final StringBuilder sb = new StringBuilder();
        private final List<int[]> ranges = new ArrayList<>(); // {start, end, color}

        SpanBuilder plain(String text) {
            sb.append(text);
            return this;
        }

        SpanBuilder colored(String text, int color) {
            ranges.add(new int[]{sb.length(), sb.length() + text.length(), color});
            sb.append(text);
            return this;
        }

        CharSequence build() {
            SpannableString span = new SpannableString(sb.toString());
            for (int[] range : ranges) {
                span.setSpan(new ForegroundColorSpan(range[2]), range[0], range[1],
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                span.setSpan(new StyleSpan(Typeface.BOLD), range[0], range[1],
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            return span;
        }
    }

    // ── 名单 ────────────────────────────────────────────────────────────────

    /** 名单：回收站列表行样式——36dp 类型徽章 + 名字 + 原位置副行 + 右侧红框签 */
    private static View buildList(final Activity activity, final List<Row> rows) {
        FrameLayout wrap = new FrameLayout(activity);
        wrap.setBackground(Ui.roundRect(activity, color(activity, R.color.paper), 14,
                color(activity, R.color.line), 1));
        wrap.setClipToOutline(true);

        ListView list = new ListView(activity);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(View.OVER_SCROLL_NEVER);
        list.setSelector(android.R.color.transparent);
        list.setPadding(0, dp(activity, 3), 0, dp(activity, 3));
        list.setClipToPadding(false);
        list.setAdapter(new BaseAdapter() {
            @Override
            public int getCount() {
                return rows.size();
            }

            @Override
            public Object getItem(int position) {
                return rows.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                final Row row = rows.get(position);
                LinearLayout line;
                if (convertView instanceof LinearLayout) {
                    line = (LinearLayout) convertView;
                } else {
                    line = new LinearLayout(activity);
                    line.setOrientation(LinearLayout.HORIZONTAL);
                    line.setGravity(Gravity.CENTER_VERTICAL);
                    line.setMinimumHeight(dp(activity, ROW_DP));
                    line.setPadding(dp(activity, 10), 0, dp(activity, 12), 0);

                    FrameLayout badge = badgeHost(activity);
                    line.addView(badge, new LinearLayout.LayoutParams(
                            dp(activity, 36), dp(activity, 36)));

                    LinearLayout texts = new LinearLayout(activity);
                    texts.setOrientation(LinearLayout.VERTICAL);
                    TextView name = new TextView(activity);
                    name.setTextSize(13);
                    name.setTextColor(color(activity, R.color.ink));
                    name.setSingleLine(true);
                    name.setEllipsize(TextUtils.TruncateAt.END);
                    name.setIncludeFontPadding(false);
                    texts.addView(name, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    TextView sub = new TextView(activity);
                    sub.setTextSize(10.5f);
                    sub.setTextColor(color(activity, R.color.ink3));
                    sub.setSingleLine(true);
                    sub.setEllipsize(TextUtils.TruncateAt.END);
                    sub.setIncludeFontPadding(false);
                    sub.setLetterSpacing(0.04f);
                    LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    subParams.topMargin = dp(activity, 3);
                    texts.addView(sub, subParams);
                    LinearLayout.LayoutParams textsParams = new LinearLayout.LayoutParams(
                            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    textsParams.leftMargin = dp(activity, 11);
                    line.addView(texts, textsParams);

                    TextView tag = new TextView(activity);
                    tag.setTextSize(9.5f);
                    tag.setSingleLine(true);
                    tag.setIncludeFontPadding(false);
                    tag.setLetterSpacing(0.06f);
                    LinearLayout.LayoutParams tagParams = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                    tagParams.leftMargin = dp(activity, 8);
                    line.addView(tag, tagParams);
                    line.setTag(new TextView[]{name, sub, tag});
                }
                TextView[] holders = (TextView[]) line.getTag();
                holders[0].setText(row.name);
                holders[1].setText(row.subLine);
                bindBadge(activity, (FrameLayout) line.getChildAt(0), row);
                if (row.category == RestorePlan.NORMAL) {
                    holders[2].setVisibility(View.GONE);
                } else {
                    holders[2].setVisibility(View.VISIBLE);
                    holders[2].setText(tagText(row.category));
                    holders[2].setTextColor(color(activity, R.color.vermilion));
                    // 与回收站列表的「无原位置」签同一套：浅红底 + 0.40 透明红框 + 4dp 圆角
                    holders[2].setBackground(Ui.roundRect(activity,
                            color(activity, R.color.vermilionSoft), 4, 0x66B23B2E, 1));
                    holders[2].setPadding(dp(activity, 5), dp(activity, 1),
                            dp(activity, 5), dp(activity, 1));
                }
                return line;
            }
        });
        wrap.addView(list, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return wrap;
    }

    private static String tagText(int category) {
        switch (category) {
            case RestorePlan.DUP:
                return "重";
            case RestorePlan.REBUILD:
                return "创";
            default:
                return "无原位置";
        }
    }

    /** 36dp 徽章：文件夹线稿 / 文件扩展名缩写，类型色 10% 淡染（与回收站列表同一套） */
    private static FrameLayout badgeHost(final Activity activity) {
        FrameLayout host = new FrameLayout(activity);
        ImageView folder = new ImageView(activity);
        folder.setImageResource(R.drawable.ic_folder);
        folder.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        folder.setPadding(dp(activity, 8), dp(activity, 8), dp(activity, 8), dp(activity, 8));
        host.addView(folder, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        TextView badge = new TextView(activity);
        badge.setGravity(Gravity.CENTER);
        badge.setSingleLine(true);
        badge.setTypeface(Typeface.SERIF);
        host.addView(badge, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return host;
    }

    private static void bindBadge(Activity activity, FrameLayout host, Row row) {
        ImageView folder = (ImageView) host.getChildAt(0);
        TextView badge = (TextView) host.getChildAt(1);
        boolean directory = row.file != null && row.file.isDirectory();
        String ext = TypeRegistry.extensionOf(row.name);
        FileKind kind = directory ? FileKind.FOLDER : TypeRegistry.kindOfExtension(ext);
        int tint = TypeRegistry.colorOf(kind);
        host.setBackground(Ui.roundRect(activity,
                Ui.blend(tint, color(activity, R.color.paper), 0.90f), 9, 0, 0));
        if (directory) {
            folder.setVisibility(View.VISIBLE);
            badge.setVisibility(View.GONE);
            Ui.tint(folder, TypeRegistry.colorOf(FileKind.FOLDER));
        } else {
            folder.setVisibility(View.GONE);
            badge.setVisibility(View.VISIBLE);
            String up = ext.toUpperCase(Locale.US);
            badge.setText(up.length() > 4 ? up.substring(0, 4) : (up.isEmpty() ? "·" : up));
            badge.setTextSize(9.5f);
            badge.setTextColor(kind == FileKind.OTHER
                    ? color(activity, R.color.ink3) : tint);
        }
    }

    // ── 按钮 ────────────────────────────────────────────────────────────────

    /** 胶囊按钮：主按钮青玉实心白字，次按钮描边墨字，取消描边朱红字（与 TransferPrompt 同款） */
    private static TextView pill(Activity activity, String text, boolean primary,
                                 boolean danger, View.OnClickListener listener) {
        TextView button = new TextView(activity);
        button.setText(text);
        button.setTextSize(13.5f);
        button.setGravity(Gravity.CENTER);
        button.setSingleLine(true);
        button.setIncludeFontPadding(false);
        if (primary) {
            button.setBackground(Ui.roundRect(activity, color(activity, R.color.jade), 14, 0, 0));
            button.setTextColor(color(activity, R.color.card));
        } else {
            button.setBackground(Ui.roundRect(activity, color(activity, R.color.card), 14,
                    color(activity, R.color.line), 1));
            button.setTextColor(color(activity, danger
                    ? R.color.vermilion : R.color.ink2));
        }
        button.setOnClickListener(listener);
        Dialogs.pressable(button, activity);
        return button;
    }

    /** 等宽按钮：首枚贴左、其余左侧留 margin，整行正好齐卡片内边距 */
    private static LinearLayout.LayoutParams weightParams(Activity activity, int leftMarginDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        params.leftMargin = dp(activity, leftMarginDp);
        return params;
    }

    private static LinearLayout.LayoutParams marginTop(
            Activity activity, int width, int height, int topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
        params.topMargin = dp(activity, topDp);
        return params;
    }

    private static int dp(Activity activity, int value) {
        return Ui.dp(activity, value);
    }

    private static int color(Activity activity, int id) {
        return activity.getResources().getColor(id);
    }
}
