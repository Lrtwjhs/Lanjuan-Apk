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
import com.lrtwjhs.lanjuan.core.TypeRegistry;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 复制 / 移动前的确认弹窗。
 *
 * <p>两种形态：
 * <ul>
 *   <li><b>无重名</b>——标题「复制 N 项到」+ 一行目标路径 + 「确认 / 取消」，不出现任何重名字样；</li>
 *   <li><b>有重名</b>——正文标出「X 项重名」，下方列出冲突项（可视 5 行、可滑动），
 *       按钮按「是否还有不重名的项」决定：<br>
 *       全部重名（X == N）只给「继续 / 取消」（跳过等于什么都不做，与取消重复）；
 *       部分重名（X &lt; N）给「继续 / 跳过 / 取消」（跳过这 X 项，其余照常处理）。</li>
 * </ul>
 *
 * <p>视觉沿用 DirPicker：卡片 24dp 圆角 + 描边、标题 20sp 衬线、名单独立圆角容器、
 * 底部三枚 46dp 胶囊按钮。名单用 ListView 承载，上百项也不会一次性 inflate。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class TransferPrompt {

    /** 结果回调：sources 为本次真正要处理的项（跳过模式下已剔除冲突项） */
    public interface Callback {
        void onConfirmed(List<File> sources);
    }

    /** 名单每行高度与可视行数 */
    private static final int ROW_DP = 48;
    private static final int VISIBLE_ROWS = 5;

    private TransferPrompt() {
    }

    public static void show(final Activity activity, final List<File> sources,
                            final List<File> conflicts, final File targetDir,
                            final boolean move, final Callback callback) {
        if (sources == null || sources.isEmpty() || targetDir == null) {
            return;
        }
        final List<File> clash = conflicts == null ? new ArrayList<File>() : conflicts;
        final int total = sources.size();
        final int bad = clash.size();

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

        // 标题：「移动 10 项到」——Y 为本次总数
        TextView heading = new TextView(activity);
        heading.setText((move ? "移动 " : "复制 ") + total + " 项到");
        heading.setTextSize(20);
        heading.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        heading.setTextColor(color(activity, R.color.ink));
        heading.setGravity(Gravity.CENTER);
        heading.setSingleLine(true);
        heading.setLetterSpacing(0.04f);
        heading.setIncludeFontPadding(false);
        card.addView(heading, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 紧贴标题的目标完整路径：中间省略，保证末尾目录名始终可见
        TextView path = new TextView(activity);
        path.setText(targetDir.getAbsolutePath());
        path.setTextSize(11);
        path.setTextColor(color(activity, R.color.ink3));
        path.setGravity(Gravity.CENTER);
        path.setSingleLine(true);
        path.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        path.setIncludeFontPadding(false);
        LinearLayout.LayoutParams pathParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pathParams.topMargin = dp(activity, 4);
        card.addView(path, pathParams);

        if (bad > 0) {
            card.addView(buildBody(activity, total, bad, move),
                    marginTop(activity, ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 14));
            // 冲突名单：高度按实际条数自适应，并补上列表 3dp 上下内边距，行高刚好填满
            card.addView(buildList(activity, clash), marginTop(activity,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(activity, Math.min(clash.size(), VISIBLE_ROWS) * ROW_DP + 6), 14));
        }

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actionsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 46));
        // 无重名时只留「确认 / 取消」，与 DirPicker 的胶囊行同位
        actionsParams.topMargin = dp(activity, bad > 0 ? 16 : 22);
        card.addView(actions, actionsParams);

        boolean canSkip = bad > 0 && bad < total;
        int slot = 0;
        actions.addView(pill(activity, bad > 0 ? "继续" : "确认", true, false,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        dialog.dismiss();
                        callback.onConfirmed(new ArrayList<>(sources));
                    }
                }), weight(slot++ == 0));
        if (canSkip) {
            actions.addView(pill(activity, "跳过", false, false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dialog.dismiss();
                    List<File> keep = new ArrayList<>(sources);
                    keep.removeAll(clash);
                    callback.onConfirmed(keep);
                }
            }), weight(slot++ == 0));
        }
        actions.addView(pill(activity, "取消", false, true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        }), weight(slot == 0));

        dialog.show();
        Window shown = dialog.getWindow();
        if (shown != null) {
            int screen = activity.getResources().getDisplayMetrics().widthPixels;
            shown.setLayout(Math.min(dp(activity, 392), screen - dp(activity, 44)),
                    WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    /** 正文：首句标出 X 项重名，数字用青玉色；跳过一句只在有意义时出现 */
    private static TextView buildBody(Activity activity, int total, int bad, boolean move) {
        String head = "目标目录中已存在下列同名项，";
        String count = bad + " 项重名";
        String line1 = "；";
        String line2 = "继续将按 (1)、(2) 递增命名，不会覆盖已有文件或文件夹。";
        String line3 = bad < total ? "跳过则忽略同名项，其余 " + (total - bad) + " 项照常"
                + (move ? "移动。" : "复制。") : "";
        String all = head + count + line1 + "\n" + line2 + (line3.isEmpty() ? "" : "\n" + line3);

        SpannableString span = new SpannableString(all);
        int start = head.length();
        int end = start + count.length();
        span.setSpan(new ForegroundColorSpan(color(activity, R.color.jade)), start, end,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        span.setSpan(new StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        TextView body = new TextView(activity);
        body.setText(span);
        body.setTextSize(12.5f);
        body.setTextColor(color(activity, R.color.ink2));
        body.setGravity(Gravity.CENTER);
        body.setLineSpacing(dp(activity, 4), 1f);
        return body;
    }

    /** 冲突名单：独立圆角容器 + 描边，行内是类型图标 + 原名 */
    private static View buildList(final Activity activity, final List<File> clash) {
        FrameLayout wrap = new FrameLayout(activity);
        wrap.setBackground(Ui.roundRect(activity, color(activity, R.color.card), 16,
                Color.parseColor("#E7E0D4"), 1));
        wrap.setClipToOutline(true);

        ListView list = new ListView(activity);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setVerticalScrollBarEnabled(false);
        list.setSelector(android.R.color.transparent);
        list.setPadding(0, dp(activity, 3), 0, dp(activity, 3));
        list.setClipToPadding(false);
        list.setAdapter(new BaseAdapter() {
            @Override
            public int getCount() {
                return clash.size();
            }

            @Override
            public Object getItem(int position) {
                return clash.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                LinearLayout row;
                if (convertView instanceof LinearLayout) {
                    row = (LinearLayout) convertView;
                } else {
                    row = new LinearLayout(activity);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setMinimumHeight(dp(activity, ROW_DP));
                    row.setPadding(dp(activity, 13), 0, dp(activity, 13), 0);
                    row.addView(iconHost(activity), new LinearLayout.LayoutParams(
                            dp(activity, 30), dp(activity, 30)));
                    TextView name = new TextView(activity);
                    name.setTextSize(12.5f);
                    name.setTextColor(color(activity, R.color.ink));
                    name.setSingleLine(true);
                    name.setEllipsize(TextUtils.TruncateAt.END);
                    name.setIncludeFontPadding(false);
                    LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                    np.leftMargin = dp(activity, 11);
                    row.addView(name, np);
                    row.setTag(name);
                }
                File file = clash.get(position);
                TextView name = (TextView) row.getTag();
                name.setText(file.getName());
                bindIcon((FrameLayout) row.getChildAt(0), file);
                return row;
            }
        });
        wrap.addView(list, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return wrap;
    }

    private static FrameLayout iconHost(Activity activity) {
        FrameLayout host = new FrameLayout(activity);
        ImageView folder = new ImageView(activity);
        folder.setImageResource(R.drawable.ic_folder);
        folder.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        folder.setPadding(dp(activity, 7), dp(activity, 7), dp(activity, 7), dp(activity, 7));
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

    private static void bindIcon(FrameLayout host, File file) {
        Activity activity = (Activity) host.getContext();
        ImageView folder = (ImageView) host.getChildAt(0);
        TextView badge = (TextView) host.getChildAt(1);
        String ext = TypeRegistry.extensionOf(file.getName());
        FileKind kind = file.isDirectory() ? FileKind.FOLDER : TypeRegistry.kindOfExtension(ext);
        int tint = TypeRegistry.colorOf(kind);
        host.setBackground(Ui.roundRect(activity,
                Ui.blend(tint, activity.getResources().getColor(R.color.paper), 0.90f), 9, 0, 0));
        if (file.isDirectory()) {
            folder.setVisibility(View.VISIBLE);
            badge.setVisibility(View.GONE);
            Ui.tint(folder, TypeRegistry.colorOf(FileKind.FOLDER));
        } else {
            folder.setVisibility(View.GONE);
            badge.setVisibility(View.VISIBLE);
            String up = ext.toUpperCase(java.util.Locale.US);
            badge.setText(up.length() > 4 ? up.substring(0, 4) : (up.isEmpty() ? "·" : up));
            badge.setTextSize(9.5f);
            badge.setTextColor(kind == FileKind.OTHER
                    ? activity.getResources().getColor(R.color.ink3) : tint);
        }
    }

    /** 胶囊按钮：主按钮青玉实心白字，次按钮描边墨字，取消描边朱红字 */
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

    /** 等宽按钮：首枚贴左、其余左侧留 11dp，尾部不留白，整行正好齐卡片内边距 */
    private static LinearLayout.LayoutParams weight(boolean first) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.leftMargin = first ? 0 : 11;
        return lp;
    }

    private static LinearLayout.LayoutParams marginTop(Activity activity, int width, int height,
                                                       int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, height);
        lp.topMargin = dp(activity, topDp);
        return lp;
    }

    private static int dp(Activity activity, int value) {
        return Ui.dp(activity, value);
    }

    private static int color(Activity activity, int res) {
        return activity.getResources().getColor(res);
    }
}
