package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.core.NaturalComparator;
import com.lrtwjhs.lanjuan.data.IndexStore;
import com.lrtwjhs.lanjuan.data.StorageRoots;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 目录选择器：浏览子目录、就地新建文件夹，用于复制与移动的目标选择。
 *
 * <p>四个入口恒在：上一级、新建文件夹、取消、选此目录。列表最多显示屏幕允许的
 * 5 行，超出时出现细滑轨；路径用面包屑呈现，导航与工具固定在列表上方，不随内容滚走。</p>
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class DirPicker {

    public interface Listener {
        void onPicked(File dir);
    }

    private static final int ROW_DP = 52;
    private static final int LIST_PAD_DP = 3;
    private static final int LIST_GAP_DP = 6;

    private DirPicker() {
    }

    public static void show(final Activity activity, final String title, File start,
                            final Listener listener) {
        final File[] current = {start};
        final List<File> dirs = new ArrayList<>();
        final List<StorageRoots.Root> roots = StorageRoots.list(activity);

        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        final Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = window.getAttributes();
            params.dimAmount = 0.45f;
            window.setAttributes(params);
        }

        final LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(activity, 18), dp(activity, 22), dp(activity, 18), dp(activity, 17));
        card.setBackground(Ui.roundRect(activity, color(activity, R.color.card), 24,
                color(activity, R.color.line), 1));
        card.setClipToOutline(true);
        card.setElevation(dp(activity, 18));
        dialog.setContentView(card, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 标题与副标题：标题四向居中，副标题只做安静的说明
        TextView heading = new TextView(activity);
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

        TextView subtitle = new TextView(activity);
        subtitle.setText("选择目标文件夹");
        subtitle.setTextSize(11.5f);
        subtitle.setTextColor(color(activity, R.color.ink3));
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setSingleLine(true);
        subtitle.setLetterSpacing(0.04f);
        subtitle.setIncludeFontPadding(false);
        LinearLayout.LayoutParams subtitleParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subtitleParams.topMargin = dp(activity, 5);
        card.addView(subtitle, subtitleParams);

        // 面包屑：根目录 + 当前相对路径，路径太长时保留开头
        final TextView crumbRoot = new TextView(activity);
        crumbRoot.setTextSize(12);
        crumbRoot.setTextColor(color(activity, R.color.ink2));
        crumbRoot.setSingleLine(true);
        crumbRoot.setIncludeFontPadding(false);

        final TextView crumbSep = new TextView(activity);
        crumbSep.setText("›");
        crumbSep.setTextSize(14);
        crumbSep.setTextColor(Color.parseColor("#B3B7AF"));
        crumbSep.setGravity(Gravity.CENTER);
        crumbSep.setPadding(dp(activity, 6), 0, dp(activity, 6), 0);

        final TextView crumbCurrent = new TextView(activity);
        crumbCurrent.setTextSize(12);
        crumbCurrent.setTextColor(color(activity, R.color.jadeDeep));
        crumbCurrent.setSingleLine(true);
        crumbCurrent.setEllipsize(TextUtils.TruncateAt.END);
        crumbCurrent.setIncludeFontPadding(false);

        LinearLayout crumb = new LinearLayout(activity);
        crumb.setOrientation(LinearLayout.HORIZONTAL);
        crumb.setGravity(Gravity.CENTER_VERTICAL);
        crumb.setPadding(dp(activity, 12), 0, dp(activity, 12), 0);
        crumb.setBackground(Ui.roundRect(activity, Color.parseColor("#F1EDE4"), 13,
                Color.parseColor("#E7E0D4"), 1));

        ImageView homeIcon = new ImageView(activity);
        homeIcon.setImageResource(R.drawable.ic_home);
        homeIcon.setColorFilter(color(activity, R.color.jade));
        LinearLayout.LayoutParams homeParams = new LinearLayout.LayoutParams(
                dp(activity, 16), dp(activity, 16));
        homeParams.setMarginEnd(dp(activity, 8));
        crumb.addView(homeIcon, homeParams);
        crumb.addView(crumbRoot, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        crumb.addView(crumbSep, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        crumb.addView(crumbCurrent, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams crumbParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 43));
        crumbParams.topMargin = dp(activity, 18);
        card.addView(crumb, crumbParams);

        // 固定在列表上方的导航行：上一级（左） / 新建文件夹（右）
        final LinearLayout upButton = new LinearLayout(activity);
        upButton.setOrientation(LinearLayout.HORIZONTAL);
        upButton.setGravity(Gravity.CENTER_VERTICAL);
        upButton.setMinimumHeight(dp(activity, 41));
        upButton.setPadding(dp(activity, 8), 0, dp(activity, 8), 0);
        upButton.setClickable(true);
        upButton.setFocusable(true);

        ImageView upIcon = new ImageView(activity);
        upIcon.setImageResource(R.drawable.ic_back);
        upIcon.setColorFilter(color(activity, R.color.ink2));
        LinearLayout.LayoutParams upIconParams = new LinearLayout.LayoutParams(
                dp(activity, 16), dp(activity, 16));
        upIconParams.setMarginEnd(dp(activity, 5));
        upButton.addView(upIcon, upIconParams);
        TextView upText = new TextView(activity);
        upText.setText("上一级");
        upText.setTextSize(12.5f);
        upText.setTextColor(color(activity, R.color.ink2));
        upText.setIncludeFontPadding(false);
        upButton.addView(upText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout newFolder = new LinearLayout(activity);
        newFolder.setOrientation(LinearLayout.HORIZONTAL);
        newFolder.setGravity(Gravity.CENTER_VERTICAL);
        newFolder.setMinimumHeight(dp(activity, 41));
        newFolder.setPadding(dp(activity, 8), 0, dp(activity, 8), 0);
        newFolder.setClickable(true);
        newFolder.setFocusable(true);

        ImageView addIcon = new ImageView(activity);
        addIcon.setImageResource(R.drawable.ic_add);
        addIcon.setColorFilter(color(activity, R.color.jade));
        LinearLayout.LayoutParams addIconParams = new LinearLayout.LayoutParams(
                dp(activity, 16), dp(activity, 16));
        addIconParams.setMarginEnd(dp(activity, 7));
        newFolder.addView(addIcon, addIconParams);
        TextView addText = new TextView(activity);
        addText.setText("新建文件夹");
        addText.setTextSize(12.5f);
        addText.setTextColor(color(activity, R.color.jade));
        addText.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        addText.setIncludeFontPadding(false);
        newFolder.addView(addText, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout nav = new LinearLayout(activity);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setPadding(dp(activity, 2), 0, dp(activity, 2), 0);
        nav.addView(upButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        nav.addView(new View(activity), new LinearLayout.LayoutParams(0, 1, 1f));
        nav.addView(newFolder, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // 导航行 47→41dp：行内文字上下各 15dp 的居中留白是两个间距的主要来源，压薄行高才能同时收紧上下两处
        LinearLayout.LayoutParams navParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 41));
        navParams.topMargin = dp(activity, 1);
        card.addView(nav, navParams);

        int screenHeightDp = Math.round(activity.getResources().getDisplayMetrics().heightPixels
                / activity.getResources().getDisplayMetrics().density);
        final int maxRows = screenHeightDp >= 600 ? 5 : (screenHeightDp >= 520 ? 4 : 3);

        // 目录列表：圆角容器 + 内容底部的淡出 + 右侧细滑轨
        final FrameLayout listWrap = new FrameLayout(activity);
        listWrap.setBackground(Ui.roundRect(activity, color(activity, R.color.card), 16,
                Color.parseColor("#E7E0D4"), 1));
        listWrap.setClipToOutline(true);

        final ListView list = new ListView(activity);
        list.setDividerHeight(0);
        list.setVerticalScrollBarEnabled(false);
        list.setCacheColorHint(Color.TRANSPARENT);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setPadding(dp(activity, 5), dp(activity, LIST_PAD_DP),
                dp(activity, 9), dp(activity, LIST_PAD_DP));
        list.setClipToPadding(false);
        listWrap.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final TextView emptyView = new TextView(activity);
        emptyView.setText("此目录下没有子文件夹");
        emptyView.setTextSize(12);
        emptyView.setTextColor(color(activity, R.color.ink3));
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setVisibility(View.GONE);
        listWrap.addView(emptyView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        View fade = new View(activity);
        GradientDrawable fadeDrawable = new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.TRANSPARENT, color(activity, R.color.card)});
        fade.setBackground(fadeDrawable);
        fade.setClickable(false);
        fade.setFocusable(false);
        FrameLayout.LayoutParams fadeParams = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 20), Gravity.BOTTOM);
        fadeParams.leftMargin = dp(activity, 5);
        fadeParams.rightMargin = dp(activity, 12);
        // 让出底部 2dp：渐隐末端是不透明的卡片白，贴到最底会把容器 1dp 下边框整条盖掉
        fadeParams.bottomMargin = dp(activity, 2);
        listWrap.addView(fade, fadeParams);

        final ScrollRail rail = new ScrollRail(activity, list);
        FrameLayout.LayoutParams railParams = new FrameLayout.LayoutParams(
                dp(activity, 12), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END);
        railParams.topMargin = dp(activity, 8);
        railParams.bottomMargin = dp(activity, 8);
        listWrap.addView(rail, railParams);
        rail.setVisibility(View.INVISIBLE);

        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                maxRows * dp(activity, ROW_DP) + dp(activity, LIST_GAP_DP));
        // 导航行到列表的间距：10dp→4dp→2dp 都偏紧，当前 3dp；上下两处各留 1dp 气口
        listParams.topMargin = dp(activity, 3);
        card.addView(listWrap, listParams);

        final BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return dirs.size();
            }

            @Override
            public Object getItem(int position) {
                return dirs.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                LinearLayout row = (LinearLayout) convertView;
                if (row == null) {
                    row = new LinearLayout(activity);
                    row.setOrientation(LinearLayout.VERTICAL);

                    LinearLayout content = new LinearLayout(activity);
                    content.setOrientation(LinearLayout.HORIZONTAL);
                    content.setGravity(Gravity.CENTER_VERTICAL);
                    content.setMinimumHeight(dp(activity, ROW_DP - 1));
                    content.setPadding(dp(activity, 9), 0, dp(activity, 9), 0);
                    content.setTag("content");
                    row.addView(content, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, ROW_DP - 1)));

                    LinearLayout folderBox = new LinearLayout(activity);
                    folderBox.setGravity(Gravity.CENTER);
                    folderBox.setBackground(Ui.roundRect(activity, color(activity, R.color.jadeSoft),
                            10, Color.TRANSPARENT, 0));
                    folderBox.setTag("folderBox");
                    LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(
                            dp(activity, 34), dp(activity, 34));
                    boxParams.setMarginEnd(dp(activity, 11));
                    content.addView(folderBox, boxParams);

                    ImageView folder = new ImageView(activity);
                    folder.setImageResource(R.drawable.ic_folder);
                    folder.setColorFilter(color(activity, R.color.jade));
                    folderBox.addView(folder, new LinearLayout.LayoutParams(
                            dp(activity, 19), dp(activity, 19)));

                    LinearLayout textBox = new LinearLayout(activity);
                    textBox.setOrientation(LinearLayout.VERTICAL);
                    textBox.setTag("textBox");
                    textBox.addView(new TextView(activity), new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 18)));
                    textBox.addView(new TextView(activity), new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 15)));
                    content.addView(textBox, new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                    ImageView chevron = new ImageView(activity);
                    chevron.setImageResource(R.drawable.ic_chevron);
                    chevron.setColorFilter(Color.parseColor("#B0B5AE"));
                    content.addView(chevron, new LinearLayout.LayoutParams(
                            dp(activity, 15), dp(activity, 15)));

                    View sep = new View(activity);
                    sep.setBackgroundColor(color(activity, R.color.lineSoft));
                    sep.setTag("sep");
                    LinearLayout.LayoutParams sepParams = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 1));
                    sepParams.leftMargin = dp(activity, 54);
                    sepParams.rightMargin = dp(activity, 9);
                    row.addView(sep, sepParams);
                }

                LinearLayout textBox = (LinearLayout) row.findViewWithTag("textBox");
                TextView name = (TextView) textBox.getChildAt(0);
                TextView count = (TextView) textBox.getChildAt(1);
                File dir = dirs.get(position);
                name.setText(dir.getName());
                name.setTextSize(14);
                name.setTextColor(color(activity, R.color.ink));
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                name.setIncludeFontPadding(false);
                count.setText(countText(dir));
                count.setTextSize(10.5f);
                count.setTextColor(color(activity, R.color.ink3));
                count.setSingleLine(true);
                count.setIncludeFontPadding(false);

                View sep = row.findViewWithTag("sep");
                sep.setVisibility(position == dirs.size() - 1 ? View.GONE : View.VISIBLE);
                return row;
            }
        };

        list.setAdapter(adapter);
        list.setOnScrollListener(new AbsListView.OnScrollListener() {
            @Override
            public void onScrollStateChanged(AbsListView view, int scrollState) {
                rail.invalidate();
            }

            @Override
            public void onScroll(AbsListView view, int firstVisibleItem,
                                 int visibleItemCount, int totalItemCount) {
                rail.invalidate();
            }
        });

        final Runnable reload = reload(activity, current, dirs, roots, adapter, list, listWrap,
                emptyView, crumbRoot, crumbSep, crumbCurrent, upButton, rail, maxRows);

        newFolder.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                promptNewFolder(activity, current[0], reload);
            }
        });

        upButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                File parentDir = current[0] == null ? null : current[0].getParentFile();
                if (canGoUp(parentDir, roots)) {
                    current[0] = parentDir;
                    reload.run();
                }
            }
        });

        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, View view,
                                    int position, long id) {
                if (position >= 0 && position < dirs.size()) {
                    current[0] = dirs.get(position);
                    reload.run();
                }
            }
        });

        dialog.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            @Override
            public void onShow(android.content.DialogInterface d) {
                reload.run();
            }
        });

        // 底部双按钮：等宽等高；取消是退路，选此目录是执行
        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);

        TextView cancel = new TextView(activity);
        cancel.setText("取消");
        cancel.setTextSize(14);
        cancel.setTextColor(color(activity, R.color.ink2));
        cancel.setGravity(Gravity.CENTER);
        cancel.setBackground(Ui.roundRect(activity, color(activity, R.color.card), 14,
                Color.parseColor("#DED7CA"), 1));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        actions.addView(cancel, new LinearLayout.LayoutParams(0, dp(activity, 46), 1f));

        actions.addView(new View(activity), new LinearLayout.LayoutParams(dp(activity, 11), 1));

        LinearLayout confirm = new LinearLayout(activity);
        confirm.setOrientation(LinearLayout.HORIZONTAL);
        confirm.setGravity(Gravity.CENTER);
        confirm.setBackground(Ui.roundRect(activity, color(activity, R.color.jade), 14,
                Color.TRANSPARENT, 0));
        confirm.setElevation(dp(activity, 2));
        confirm.setClickable(true);
        confirm.setFocusable(true);

        ImageView check = new ImageView(activity);
        check.setImageResource(R.drawable.ic_check);
        check.setColorFilter(Color.WHITE);
        LinearLayout.LayoutParams checkParams = new LinearLayout.LayoutParams(
                dp(activity, 17), dp(activity, 17));
        checkParams.setMarginEnd(dp(activity, 7));
        confirm.addView(check, checkParams);

        TextView pick = new TextView(activity);
        pick.setText("选此目录");
        pick.setTextSize(14);
        pick.setTextColor(Color.WHITE);
        pick.setTypeface(Typeface.create(Typeface.DEFAULT, Typeface.BOLD));
        pick.setIncludeFontPadding(false);
        confirm.addView(pick, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        confirm.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (current[0] == null) {
                    Ui.toast(activity, "尚未选择目录");
                    return;
                }
                dialog.dismiss();
                listener.onPicked(current[0]);
            }
        });
        actions.addView(confirm, new LinearLayout.LayoutParams(0, dp(activity, 46), 1f));

        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actionParams.topMargin = dp(activity, 18);
        card.addView(actions, actionParams);

        dialog.show();

        int screen = activity.getResources().getDisplayMetrics().widthPixels;
        int width = Math.min(dp(activity, 400), screen - dp(activity, 48));
        if (window != null) {
            window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private static Runnable reload(final Activity activity, final File[] current,
                                   final List<File> dirs, final List<StorageRoots.Root> roots,
                                   final BaseAdapter adapter, final ListView list,
                                   final FrameLayout listWrap, final TextView emptyView,
                                   final TextView crumbRoot, final TextView crumbSep,
                                   final TextView crumbCurrent, final View upButton,
                                   final ScrollRail rail, final int maxRows) {
        return new Runnable() {
            @Override
            public void run() {
                File dir = current[0];
                if (dir == null) {
                    return;
                }
                updateCrumb(activity, crumbRoot, crumbSep, crumbCurrent, dir, roots);
                dirs.clear();
                File[] children = dir.listFiles();
                if (children != null) {
                    for (File child : children) {
                        if (child.isDirectory() && !child.getName().startsWith(".")) {
                            dirs.add(child);
                        }
                    }
                }
                Collections.sort(dirs, new Comparator<File>() {
                    private final NaturalComparator names = new NaturalComparator();

                    @Override
                    public int compare(File a, File b) {
                        return names.compare(a.getName(), b.getName());
                    }
                });
                adapter.notifyDataSetChanged();

                int rows = Math.min(dirs.size(), maxRows);
                int height = rows == 0 ? dp(activity, 74)
                        : rows * dp(activity, ROW_DP) + dp(activity, LIST_GAP_DP);
                ViewGroup.LayoutParams params = listWrap.getLayoutParams();
                if (params != null) {
                    params.height = height;
                    listWrap.setLayoutParams(params);
                }
                emptyView.setVisibility(dirs.isEmpty() ? View.VISIBLE : View.GONE);
                rail.setVisibility(dirs.size() > maxRows ? View.VISIBLE : View.INVISIBLE);
                rail.invalidate();

                boolean canUp = current[0] != null && canGoUp(current[0].getParentFile(), roots);
                upButton.setEnabled(canUp);
                upButton.setAlpha(canUp ? 1f : 0.38f);
                list.setSelection(0);
            }
        };
    }

    private static void updateCrumb(Activity activity, TextView rootLabel, TextView sep,
                                    TextView currentLabel, File dir,
                                    List<StorageRoots.Root> roots) {
        StorageRoots.Root root = findRoot(dir, roots);
        if (root == null || root.dir == null) {
            rootLabel.setText("存储");
            sep.setVisibility(View.GONE);
            currentLabel.setVisibility(View.GONE);
            return;
        }
        rootLabel.setText(root.label);
        String rootPath = root.dir.getAbsolutePath();
        String path = dir.getAbsolutePath();
        if (path.equals(rootPath)) {
            sep.setVisibility(View.GONE);
            currentLabel.setVisibility(View.GONE);
            return;
        }
        sep.setVisibility(View.VISIBLE);
        currentLabel.setVisibility(View.VISIBLE);
        String relative = path.startsWith(rootPath + "/")
                ? path.substring(rootPath.length() + 1) : dir.getName();
        currentLabel.setText(relative.replace("/", " › "));
    }

    private static StorageRoots.Root findRoot(File dir, List<StorageRoots.Root> roots) {
        if (dir == null) {
            return null;
        }
        String path = dir.getAbsolutePath();
        for (StorageRoots.Root root : roots) {
            if (root.dir == null) {
                continue;
            }
            String rootPath = root.dir.getAbsolutePath();
            if (path.equals(rootPath) || path.startsWith(rootPath + "/")) {
                return root;
            }
        }
        return null;
    }

    private static boolean canGoUp(File parent, List<StorageRoots.Root> roots) {
        return parent != null && withinRoots(parent, roots)
                && parent.isDirectory() && parent.canRead();
    }

    private static String countText(File dir) {
        File[] children = dir.listFiles();
        return (children == null ? 0 : children.length) + " 项";
    }

    private static void promptNewFolder(final Activity activity, final File current,
                                        final Runnable after) {
        if (current == null) {
            return;
        }
        Dialogs.input(activity, "新建文件夹", "新建文件夹", "文件夹名称", FileOps.NAME_MAX,
                new Dialogs.InputHandler() {
                    @Override
                    public boolean onInput(String text) {
                        String name = text.trim();
                        // 与文件页的新建文件夹同一套校验，两处入口的提示不各说一套
                        if (name.isEmpty()) {
                            Ui.toast(activity, "名称不能为空");
                            return false;
                        }
                        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
                            Ui.toast(activity, "名称不能包含斜杠");
                            return false;
                        }
                        File target = new File(current, name);
                        if (target.exists()) {
                            // 同一目录下文件与文件夹共用一个名字空间，判重同样拦全部同名项
                            Ui.toast(activity, FileOps.nameTakenTip(target, false, false));
                            return false;
                        }
                        new Thread(new Runnable() {
                            @Override
                            public void run() {
                                final boolean ok = target.mkdirs();
                                if (ok) {
                                    IndexStore index = IndexStore.get(activity);
                                    index.addSubtree(target);
                                    index.persist();
                                }
                                activity.runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (ok) {
                                            Ui.toast(activity, "已新建「" + target.getName() + "」");
                                            after.run();
                                        } else {
                                            Ui.toast(activity, "新建失败，可能无权限");
                                        }
                                    }
                                });
                            }
                        }, "lanjuan-mkdir").start();
                        return true;
                    }
                });
    }

    /** 只在存储根目录范围内允许上行，避免翻到 / 或不可读路径 */
    private static boolean withinRoots(File dir, List<StorageRoots.Root> roots) {
        if (dir == null) {
            return false;
        }
        String path = dir.getAbsolutePath();
        for (StorageRoots.Root root : roots) {
            if (root.dir == null) {
                continue;
            }
            String rootPath = root.dir.getAbsolutePath();
            if (path.equals(rootPath) || path.startsWith(rootPath + "/")) {
                return true;
            }
        }
        return false;
    }

    private static int color(Activity activity, int res) {
        return activity.getResources().getColor(res);
    }

    private static int dp(Activity activity, int value) {
        return Ui.dp(activity, value);
    }

    /** 目录卡片右侧的细滑轨：只有超出可视行数时才显示 */
    private static final class ScrollRail extends View {
        private final ListView list;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int trackColor;
        private final int thumbColor;

        ScrollRail(Activity activity, ListView list) {
            super(activity);
            this.list = list;
            this.trackColor = Color.parseColor("#EDE9E0");
            this.thumbColor = Color.parseColor("#91A398");
            setWillNotDraw(false);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int total = list.getAdapter() == null ? 0 : list.getAdapter().getCount();
            int visible = list.getChildCount();
            if (total <= visible || visible <= 0) {
                return;
            }
            float width = getWidth();
            float height = getHeight();
            float barWidth = Ui.dp(getContext(), 3);
            float left = width - Ui.dp(getContext(), 4) - barWidth;
            paint.setColor(trackColor);
            canvas.drawRoundRect(new RectF(left, 0, left + barWidth, height),
                    barWidth / 2, barWidth / 2, paint);

            int first = list.getFirstVisiblePosition();
            float thumbHeight = Math.max(Ui.dp(getContext(), 38),
                    height * visible / (float) total);
            float maxTop = height - thumbHeight;
            float progress = total <= visible ? 0f
                    : first / (float) (total - visible);
            float top = maxTop * Math.max(0f, Math.min(1f, progress));
            paint.setColor(thumbColor);
            canvas.drawRoundRect(new RectF(left, top, left + barWidth, top + thumbHeight),
                    barWidth / 2, barWidth / 2, paint);
        }
    }
}
