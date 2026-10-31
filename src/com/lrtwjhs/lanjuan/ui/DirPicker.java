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
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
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
 * <p>四个入口恒在：上一级、新建文件夹、取消、复制到这里（移动时为「移到这里」）。列表最多显示
 * 屏幕允许的 5 行，超出时出现细滑轨；路径用面包屑呈现，导航与工具固定在列表上方，不随内容滚走。</p>
 *
 * <p><b>「当前目录」是唯一的选中态。</b>底部那个按钮选的一直是面包屑上这条路径，点列表只是往下钻，
 * 不产生选中。所以副标题写「当前目录」而不是「选择目标文件夹」——后者会让人以为要在列表里挑一项，
 * 而列表里根本没有哪一项"被选中"。</p>
 *
 * <p><b>新建文件夹走内联行</b>（不弹输入框）：点导航行的「新建文件夹」，列表最顶端就地展开一行
 * 输入框 + 绿勾 + 红十字，默认名按当前目录的空位递增并全选，直接打字即覆盖。规则是
 * <b>只有输入框、红十字、底部取消、弹窗外这四处不创建</b>；卡片内点其他地方一律立即创建，
 * 点的是控件就先创建、再执行它的原动作。创建失败（重名、无权限、名字非法、名字为空）时
 * <b>不执行</b>那个动作——否则名字白丢、人还被带走了。</p>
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

    /** 编辑行展开时的高度：无错误 52dp（与普通行同高），有错误时多让出 16dp 显示说明 */
    private static final int EDIT_ROW_DP = 52;
    private static final int EDIT_ROW_ERR_DP = 68;

    private DirPicker() {
    }

    /**
     * @param move true 时标题为「移动到」、按钮为「移到这里」；false 时为「复制到」「复制到这里」
     */
    public static void show(final Activity activity, final boolean move, File start,
                            final Listener listener) {
        final String verb = move ? "移动" : "复制";
        final File[] current = {start};
        final List<File> dirs = new ArrayList<>();
        final List<StorageRoots.Root> roots = StorageRoots.list(activity);
        final boolean[] editing = {false};
        final boolean[] errorShowing = {false};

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
        heading.setText(verb + "到");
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
        // 「选择目标文件夹」会让人以为要在列表里挑一项，而列表里根本没有哪一项"被选中"；
        // 真正的目标是面包屑那条路径，所以副标题只交代"这里是当前目录"，让它和标题连成一句
        subtitle.setText("当前目录");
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

        // 目录列表：圆角容器 + 内容底部的淡出 + 右侧细滑轨。
        // 结构改成竖向 [编辑行][列表区]：编辑行单独占一行，高度固定，列表区自己滚。
        // 不用 ListView 的 headerView，是因为 header 会被回收/分离，EditText 一失焦
        // 键盘就收起来了；固定在上面反而稳，也和「5 行里 1 行是编辑行」的预算对得上
        final LinearLayout listWrap = new LinearLayout(activity);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        listWrap.setBackground(Ui.roundRect(activity, color(activity, R.color.card), 16,
                Color.parseColor("#E7E0D4"), 1));
        listWrap.setClipToOutline(true);

        final FrameLayout listArea = new FrameLayout(activity);

        final ListView list = new ListView(activity);
        list.setDividerHeight(0);
        list.setVerticalScrollBarEnabled(false);
        list.setCacheColorHint(Color.TRANSPARENT);
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setPadding(dp(activity, 5), dp(activity, LIST_PAD_DP),
                dp(activity, 9), dp(activity, LIST_PAD_DP));
        list.setClipToPadding(false);
        listArea.addView(list, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final TextView emptyView = new TextView(activity);
        emptyView.setText("此目录下没有子文件夹");
        emptyView.setTextSize(12);
        emptyView.setTextColor(color(activity, R.color.ink3));
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setVisibility(View.GONE);
        listArea.addView(emptyView, new FrameLayout.LayoutParams(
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
        listArea.addView(fade, fadeParams);

        final ScrollRail rail = new ScrollRail(activity, list);
        FrameLayout.LayoutParams railParams = new FrameLayout.LayoutParams(
                dp(activity, 12), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END);
        railParams.topMargin = dp(activity, 8);
        railParams.bottomMargin = dp(activity, 8);
        listArea.addView(rail, railParams);
        rail.setVisibility(View.INVISIBLE);

        listWrap.addView(listArea, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        // 导航行到列表的间距：10dp→4dp→2dp 都偏紧，当前 3dp；上下两处各留 1dp 气口
        listParams.topMargin = dp(activity, 3);
        card.addView(listWrap, listParams);

        // 内联新建行：点勾提交、点叉放弃。
        // reload 与 committer 都在后面才建得起来（它们要引用 editor），所以先用数组挂住
        final Runnable[] reloadHolder = new Runnable[1];
        final Editor[] editorRef = new Editor[1];
        final Committer[] committer = new Committer[1];
        final Editor editor = new Editor(activity, new Editor.Handler() {
            @Override
            public void onSubmit() {
                if (committer[0] != null) {
                    committer[0].commit(null);
                }
            }

            @Override
            public void onCancel() {
                editorRef[0].close();
                reloadHolder[0].run();
            }
        });
        editorRef[0] = editor;
        listWrap.addView(editor.view(), 0, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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

        final Runnable reload = reload(activity, current, dirs, roots, adapter, list, listArea,
                emptyView, crumbRoot, crumbSep, crumbCurrent, upButton, rail, maxRows, editor);
        reloadHolder[0] = reload;

        // ---------------- 提交：先建，再执行控件的原动作 ----------------
        // 规则：只有输入框、红十字、底部取消、弹窗外这四处不创建；卡片内点别处一律先建。
        // 建不出来（重名/无权限/名字非法/空）就到此为止，不执行动作——否则名字白丢，
        // 人还被带到别的目录去，回来一看啥都没有
        committer[0] = new Committer() {
            /**
             * 已有一个 mkdir 在飞。连点勾、或点完勾立刻点「确认」时会再进来一次：
             * 那一刻目录还没落到盘上，重名检查照样通过，于是两个线程都去 mkdirs——
             * 后到的必然失败，弹出一句「新建失败，可能无权限」，可文件夹其实建成了。
             * 所以建的过程中直接忽略后来的提交（第一次的 after 会照常执行）。
             */
            private boolean committing;

            @Override
            public void commit(final Action after) {
                if (!editor.isOpen()) {
                    if (after != null) {
                        after.run();
                    }
                    return;
                }
                if (committing) {
                    return;
                }
                final File dir = current[0];
                if (dir == null) {
                    return;
                }
                final String name = editor.name();
                String problem = problemOf(dir, name);
                if (problem != null) {
                    editor.setError(problem);
                    return;
                }
                editor.setError(null);
                final File target = new File(dir, name);
                committing = true;
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        // mkdirs 可能抛安全异常：按"没建出来"处理。
                        // 索引写失败不回滚目录（已经建成的事实优先），但也不能让后台线程
                        // 直接崩掉——崩了 committing 就永远挂在 true，编辑行再也提交不了
                        boolean created = false;
                        try {
                            created = target.mkdirs();
                            if (created) {
                                IndexStore index = IndexStore.get(activity);
                                index.addSubtree(target);
                                index.persist();
                            }
                        } catch (Exception ignored) {
                            // 落到下面按失败提示
                        }
                        final boolean ok = created;
                        activity.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                committing = false;
                                if (!ok) {
                                    // 写盘才失败的这类（无权限、磁盘满）没法再标在框边上，
                                    // 此时编辑行还开着、名字还在，改个名或换个目录还能试
                                    Ui.toast(activity, "新建失败，可能无权限");
                                    return;
                                }
                                editor.close();
                                Ui.toast(activity, "已新建「" + target.getName() + "」");
                                reload.run();
                                if (after != null) {
                                    after.run();
                                }
                            }
                        });
                    }
                }, "lanjuan-mkdir").start();
            }
        };

        newFolder.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 编辑态再点一次 = 先把手上这个建出来，再展开新的一行，可以连着建
                committer[0].commit(new Action() {
                    @Override
                    public void run() {
                        editor.open(current[0]);
                        reload.run();
                    }
                });
            }
        });

        upButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final File parentDir = current[0] == null ? null : current[0].getParentFile();
                if (!canGoUp(parentDir, roots)) {
                    return;
                }
                committer[0].commit(new Action() {
                    @Override
                    public void run() {
                        current[0] = parentDir;
                        reload.run();
                    }
                });
            }
        });

        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, View view,
                                    int position, long id) {
                if (position < 0 || position >= dirs.size()) {
                    return;
                }
                // 先把目标目录抓住：提交成功后 list 会刷新，position 可能已经指向别人了
                final File next = dirs.get(position);
                committer[0].commit(new Action() {
                    @Override
                    public void run() {
                        current[0] = next;
                        reload.run();
                    }
                });
            }
        });

        // 列表里的空白：ListView 会把这类触摸自己吞掉，只能自己盯着。
        // 不消费事件（返回 false），滚动和点行都还按 ListView 原来的走
        final int slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        list.setOnTouchListener(new View.OnTouchListener() {
            private float downX;
            private float downY;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = event.getX();
                        downY = event.getY();
                        moved = false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (Math.abs(event.getX() - downX) > slop
                                || Math.abs(event.getY() - downY) > slop) {
                            moved = true;
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                        if (!moved && list.pointToPosition((int) downX, (int) downY)
                                == android.widget.AdapterView.INVALID_POSITION) {
                            committer[0].commit(null);
                        }
                        break;
                    default:
                        break;
                }
                return false;
            }
        });

        // 卡片上所有没控件的地方（标题、副标题、面包屑、行间与四周留白）：
        // 可点的父容只会接住子控件没消化的触摸，所以拿它当"外面"的总入口
        card.setClickable(true);
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                committer[0].commit(null);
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
        // 「选此目录」里的"选"字会让人以为要在列表里挑一项，而这里选的一直是面包屑那条路径；
        // 「复制到这里」又和主标题「复制到」重复。标题已交代动作、副标题已交代对象，
        // 按钮只剩"确认"一个语义，和左边的「取消」正好成对
        pick.setText("确认");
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
                // 编辑态下先把手上的新文件夹建出来，再按"当前目录"往下走：
                // 目标始终是面包屑这条路径，不是刚建的那个子目录
                committer[0].commit(new Action() {
                    @Override
                    public void run() {
                        dialog.dismiss();
                        listener.onPicked(current[0]);
                    }
                });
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
                                   final FrameLayout listArea, final TextView emptyView,
                                   final TextView crumbRoot, final TextView crumbSep,
                                   final TextView crumbCurrent, final View upButton,
                                   final ScrollRail rail, final int maxRows,
                                   final Editor editor) {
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

                // 编辑行展开时它自己占掉一行，列表可视行数相应少一行，
                // 保证整个弹窗的高度不跳（5 行里 1 行是编辑行，下面 4 个目录）
                int cap = editor.isOpen() ? Math.max(1, maxRows - 1) : maxRows;
                int rows = Math.min(dirs.size(), cap);
                int height = rows == 0 ? dp(activity, 74)
                        : rows * dp(activity, ROW_DP) + dp(activity, LIST_GAP_DP);
                ViewGroup.LayoutParams params = listArea.getLayoutParams();
                if (params != null) {
                    params.height = height;
                    listArea.setLayoutParams(params);
                }
                emptyView.setVisibility(dirs.isEmpty() ? View.VISIBLE : View.GONE);
                rail.setVisibility(dirs.size() > cap ? View.VISIBLE : View.INVISIBLE);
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

    /**
     * 同步校验：能在写盘<b>之前</b>判出来的问题才走这里，报错直接标在输入框边上。
     * 真正 mkdirs 才失败的（无权限、磁盘满）不在此列 —— 那时编辑行已经收了，
     * 没有框可标，只能弹信息条。
     *
     * @return null 表示没问题
     */
    private static String problemOf(File dir, String name) {
        if (name.isEmpty()) {
            return "名称不能为空";
        }
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
            return "名称不能包含斜杠";
        }
        // 列表本来就把「.」开头的目录过滤掉了：这种名字 mkdirs 会成功，
        // 但建完在列表里看不见，人会以为没建成
        if (name.startsWith(".")) {
            return "以点开头的文件夹不会显示";
        }
        // 输入框已经有 LengthFilter 挡着，这条是兜底：中文输入法的组合串、粘贴长串
        // 都可能在过滤之前先到一次，走到 mkdirs 就会失败并报成权限问题
        if (name.length() > FileOps.NAME_MAX) {
            return "名称不能超过 " + FileOps.NAME_MAX + " 个字符";
        }
        File target = new File(dir, name);
        if (target.exists()) {
            // 与文件页共用一套提示，两处入口不各说一套
            return FileOps.nameTakenTip(target, false, false);
        }
        return null;
    }

    /**
     * 默认名：从「新建文件夹」起找第一个空位，序号从 2 起。
     * 规则放在 {@link FileOps#nextFolderName}，文件页的「新建文件夹」用的是同一份，
     * 两个入口的默认名不会各说一套。
     */
    private static String nextFolderName(File dir) {
        return FileOps.nextFolderName(dir);
    }

    /** 创建成功后才执行的动作 */
    private interface Action {
        void run();
    }

    /** 提交入口：要让某个控件先建后做，就把它原本的逻辑包进 commit 里 */
    private interface Committer {
        void commit(Action after);
    }

    /**
     * 列表顶端的就地新建行：文件夹图标 + 输入框 + 绿勾 + 红十字。
     *
     * <p>不弹输入框，是因为这一屏本来就指着"当前离线目录"，弹一层输入框等于让用户
     * 先离开列表再回来。就地展开的好处是：默认名就在眼前、全选、直接打字即覆盖，
     * 报错也能标在框边上。</p>
     */
    private static final class Editor {

        interface Handler {
            void onSubmit();

            void onCancel();
        }

        private final Activity activity;
        private final Handler handler;
        private final LinearLayout root;
        private final LinearLayout row;
        private final EditText input;
        private final TextView error;
        private boolean open;

        Editor(Activity activity, Handler handler) {
            this.activity = activity;
            this.handler = handler;

            root = new LinearLayout(activity);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setVisibility(View.GONE);

            row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            // 左右 14/18dp = 列表的 5/9dp 内边距 + 行的 9/9dp，文件夹图标才能和下面各行对齐
            row.setPadding(dp(activity, 14), dp(activity, 4), dp(activity, 18), dp(activity, 4));
            // 与普通行同高：内容 51dp + 分隔线 1dp = 52dp。编辑行占掉一行时列表少算一行，
            // 一加一减正好抵掉，弹窗高度不跳（此前只靠内容自然撑，实际 46dp，会矮 6dp）
            row.setMinimumHeight(dp(activity, EDIT_ROW_DP - 1));
            root.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            // 图标与普通行同款，一眼看出"这一行是个文件夹"，不是别的东西
            LinearLayout box = new LinearLayout(activity);
            box.setGravity(Gravity.CENTER);
            box.setBackground(Ui.roundRect(activity, color(activity, R.color.jadeSoft), 10,
                    Color.TRANSPARENT, 0));
            LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(
                    dp(activity, 34), dp(activity, 34));
            boxParams.setMarginEnd(dp(activity, 11));
            row.addView(box, boxParams);

            ImageView folder = new ImageView(activity);
            folder.setImageResource(R.drawable.ic_folder);
            folder.setColorFilter(color(activity, R.color.jade));
            box.addView(folder, new LinearLayout.LayoutParams(
                    dp(activity, 19), dp(activity, 19)));

            LinearLayout column = new LinearLayout(activity);
            column.setOrientation(LinearLayout.VERTICAL);
            row.addView(column, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            input = new EditText(activity);
            input.setSingleLine(true);
            input.setTextSize(14);
            input.setTextColor(color(activity, R.color.ink));
            input.setHintTextColor(color(activity, R.color.ink3));
            input.setHint("文件夹名称");
            input.setInputType(InputType.TYPE_CLASS_TEXT);
            // 与文件页同一个上限：那边是 Dialogs.input(..., NAME_MAX) 的 LengthFilter 挡着。
            // 不挡的话长名字能一路打到 mkdirs 才失败，报出来是「新建失败，可能无权限」，
            // 把「名字太长」这个真正的原因说成了权限问题
            input.setFilters(new InputFilter[]{
                    new InputFilter.LengthFilter(FileOps.NAME_MAX)});
            input.setImeOptions(EditorInfo.IME_ACTION_DONE);
            input.setIncludeFontPadding(false);
            input.setPadding(dp(activity, 8), 0, dp(activity, 8), 0);
            // EditText 自带 48dp 的 minHeight，不放掉就会把这一行撑高
            input.setMinHeight(0);
            input.setMinimumHeight(0);
            input.setBackground(roundRect(activity, false));
            column.addView(input, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 31)));
            input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
                @Override
                public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent e) {
                    if (actionId == EditorInfo.IME_ACTION_DONE) {
                        handler.onSubmit();
                        return true;
                    }
                    return false;
                }
            });

            error = new TextView(activity);
            error.setTextSize(10.5f);
            error.setTextColor(color(activity, R.color.vermilion));
            error.setIncludeFontPadding(false);
            error.setSingleLine(true);
            error.setEllipsize(TextUtils.TruncateAt.END);
            error.setVisibility(View.GONE);
            LinearLayout.LayoutParams errorParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            errorParams.topMargin = dp(activity, 3);
            column.addView(error, errorParams);

            // 勾 / 叉：外层 38dp 是触摸区，里层 30dp 才是看得见的浅底方块；
            // 28dp 的视觉尺寸照图做，但触摸区不到 38dp 就太难点
            row.addView(touchBox(activity, R.drawable.ic_check, color(activity, R.color.jade),
                    color(activity, R.color.jadeSoft), new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            handler.onSubmit();
                        }
                    }), new LinearLayout.LayoutParams(dp(activity, 38), dp(activity, 38)));

            LinearLayout.LayoutParams crossParams = new LinearLayout.LayoutParams(
                    dp(activity, 38), dp(activity, 38));
            crossParams.setMarginStart(dp(activity, 2));
            row.addView(touchBox(activity, R.drawable.ic_close,
                    color(activity, R.color.vermilion),
                    color(activity, R.color.vermilionSoft), new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            handler.onCancel();
                        }
                    }), crossParams);

            // 与普通行之间补一条分隔线，起点对齐文字列，免得两行黏在一起
            View sep = new View(activity);
            sep.setBackgroundColor(color(activity, R.color.lineSoft));
            LinearLayout.LayoutParams sepParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, 1));
            sepParams.leftMargin = dp(activity, 59);
            sepParams.rightMargin = dp(activity, 18);
            root.addView(sep, sepParams);
        }

        private static LinearLayout touchBox(Activity activity, int icon, int iconColor, int fill,
                                             View.OnClickListener click) {
            LinearLayout outer = new LinearLayout(activity);
            outer.setGravity(Gravity.CENTER);
            outer.setClickable(true);
            outer.setFocusable(true);
            outer.setOnClickListener(click);

            LinearLayout box = new LinearLayout(activity);
            box.setGravity(Gravity.CENTER);
            box.setBackground(Ui.roundRect(activity, fill, 8, Color.TRANSPARENT, 0));
            outer.addView(box, new LinearLayout.LayoutParams(dp(activity, 30), dp(activity, 30)));

            ImageView view = new ImageView(activity);
            view.setImageResource(icon);
            view.setColorFilter(iconColor);
            box.addView(view, new LinearLayout.LayoutParams(dp(activity, 17), dp(activity, 17)));
            return outer;
        }

        private static GradientDrawable roundRect(Activity activity, boolean bad) {
            return bad
                    ? Ui.roundRect(activity, Color.parseColor("#FFF8F6"), 8,
                            color(activity, R.color.vermilion), 1)
                    : Ui.roundRect(activity, Color.WHITE, 8, color(activity, R.color.jade), 1);
        }

        View view() {
            return root;
        }

        boolean isOpen() {
            return open && root.getVisibility() == View.VISIBLE;
        }

        String name() {
            CharSequence text = input.getText();
            return text == null ? "" : text.toString().trim();
        }

        /** 展开并把默认名全选：直接打字就覆盖，不改就点勾 */
        void open(File dir) {
            if (dir == null) {
                return;
            }
            String suggested = nextFolderName(dir);
            input.setText(suggested);
            input.setSelection(0, suggested.length());
            setError(null);
            open = true;
            root.setVisibility(View.VISIBLE);
            input.requestFocus();
            // 等这一帧量完再点键盘，否则窗口还没让出空间，键盘会盖住输入框
            input.post(new Runnable() {
                @Override
                public void run() {
                    InputMethodManager imm = (InputMethodManager)
                            activity.getSystemService(Activity.INPUT_METHOD_SERVICE);
                    if (imm != null) {
                        imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT);
                    }
                }
            });
        }

        void close() {
            InputMethodManager imm = (InputMethodManager)
                    activity.getSystemService(Activity.INPUT_METHOD_SERVICE);
            if (imm != null) {
                imm.hideSoftInputFromWindow(input.getWindowToken(), 0);
            }
            input.clearFocus();
            open = false;
            root.setVisibility(View.GONE);
            setError(null);
        }

        /** @param message null 表示清掉错误态 */
        void setError(String message) {
            boolean bad = message != null;
            input.setBackground(roundRect(activity, bad));
            // 错误态按静态图让出说明行的高度（68dp）；恢复后回到与普通行同高
            row.setMinimumHeight(dp(activity, (bad ? EDIT_ROW_ERR_DP : EDIT_ROW_DP) - 1));
            if (bad) {
                error.setText(message);
                error.setVisibility(View.VISIBLE);
            } else {
                error.setVisibility(View.GONE);
            }
        }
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
