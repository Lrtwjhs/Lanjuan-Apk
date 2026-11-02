package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.AbsListView;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.FileFilterSpec;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.SortSpec;
import com.lrtwjhs.lanjuan.core.TypeRegistry;
import com.lrtwjhs.lanjuan.data.IndexStore;
import com.lrtwjhs.lanjuan.util.Format;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 分类页：按类型统计、日期筛选、最近文件，以及单个分类的文件清单。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class TypesPage {

    public interface Shell {
        void openFolder(String path);

        void toast(String text);
    }

    private static final long DAY = 24L * 60 * 60 * 1000;
    private static final int DETAIL_LIMIT = 2000;
    private static final int RECENT_LIMIT = 24;
    /** 概览「最近文件」宫格列数，与详情页默认四宫格一致 */
    private static final int RECENT_COLS = 4;
    private static final FileKind[] KINDS = {
            FileKind.IMAGE, FileKind.VIDEO, FileKind.AUDIO, FileKind.DOCUMENT,
            FileKind.ARCHIVE, FileKind.APK, FileKind.CODE, FileKind.OTHER};
    private static final String[] DATE_LABELS = {"全部日期", "今天", "近 7 天", "近 30 天", "今年"};

    private final Activity activity;
    private final Shell shell;
    private final IndexStore store;
    private final FrameLayout page;
    private final ScrollView overviewScroll;
    private final LinearLayout overviewBox;
    private final LinearLayout detailBox;
    private final ListView detailList;
    private final GridView detailGrid;
    private final FrameLayout detailStack;
    private final TextView detailTitle;
    private final TextView detailHint;
    /**
     * 日期芯片组，随 dateMode 同步高亮。
     * 定案：本页只造一排，加在 column 顶层，概览与详情共用；进入详情后这排仍留在页面顶部，
     * 点芯片改的就是同一个 dateMode（详情清单见 loadDetail 的 buildFilter）。
     */
    private final List<TextView[]> dateChipSets = new ArrayList<>();
    private final FileAdapter detailAdapter;
    private final FileAdapter detailGridAdapter;
    private final ImageButton detailViewToggle;

    /** 概览「最近文件」：与详情页同一套列表 / 四宫格切换（列数＝模式＋2，默认 4 列） */
    private FrameLayout recentStack;
    private LinearLayout recentListBox;
    /** 概览整体在 ScrollView 里，宫格若用 GridView 量不出高度，故手搓网格 */
    private LinearLayout recentGridBox;
    private ImageButton recentViewToggle;
    private int recentViewMode = 0;
    private int lastRecentGridMode = 2;
    /** 概览四宫格的尺寸；详情页宫格走 FileAdapter.setColumns，不用这份 */
    private final Ui.GridMetrics recentMetrics;

    /** 详情页当前清单，多选「全选」与按路径反查都用它 */
    private final List<FileEntry> detailEntries = new ArrayList<>();
    /** 概览「最近文件」当前清单，供概览态的多选使用（与详情共用同一套 selection / selectionBar） */
    private final List<FileEntry> overviewRecent = new ArrayList<>();
    private final Set<String> selection = new LinkedHashSet<>();
    private SelectionBar selectionBar;
    private boolean selecting = false;

    private int dateMode = 0;
    private FileKind selectedKind = null;
    private int overviewGeneration = 0;
    private int detailGeneration = 0;
    private int detailViewMode = 0;
    private int lastDetailGridMode = 2;
    /** 换分类或换日期后，等新清单落位再把详情滚回顶部 */
    private boolean resetDetailScroll = false;
    private boolean visible = false;

    public TypesPage(Activity activity, Shell shell, FrameLayout contentHost, IndexStore store) {
        this.activity = activity;
        this.shell = shell;
        this.store = store;
        this.recentMetrics = Ui.gridMetrics(activity, RECENT_COLS);

        page = new FrameLayout(activity);
        page.setBackgroundColor(color(R.color.paper));
        page.setVisibility(View.GONE);
        contentHost.addView(page, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        page.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 日期筛选：上下留足呼吸，芯片行不贴着存储卡与列表
        column.addView(buildDateRow(), new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        FrameLayout body = new FrameLayout(activity);
        column.addView(body, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        // 概览
        overviewScroll = new ScrollView(activity);
        overviewBox = new LinearLayout(activity);
        overviewBox.setOrientation(LinearLayout.VERTICAL);
        overviewBox.setPadding(dp(18), dp(4), dp(18), dp(20));
        overviewScroll.addView(overviewBox, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        body.addView(overviewScroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 单个分类的清单
        detailBox = new LinearLayout(activity);
        detailBox.setOrientation(LinearLayout.VERTICAL);
        detailBox.setVisibility(View.GONE);
        body.addView(detailBox, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), dp(2), dp(14), dp(2));
        // 返回：圆形浅玉底图标按钮，不再用「‹ 分类」文字（尖引号笔画太细太小）。
        // 视觉 26dp 圆底（bg_back_btn 里的 9dp inset 收出来的），触控热区 44dp，
        // 所以这里按 44dp 摆放、图标用 14dp padding 居中
        ImageButton back = new ImageButton(activity);
        back.setImageResource(R.drawable.ic_back);
        back.setPadding(dp(14), dp(14), dp(14), dp(14));
        back.setScaleType(ImageView.ScaleType.FIT_CENTER);
        back.setContentDescription("返回");
        back.setColorFilter(color(R.color.jade));
        back.setBackgroundResource(R.drawable.bg_back_btn);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goBack();
            }
        });
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        detailTitle = new TextView(activity);
        detailTitle.setTextSize(15);
        detailTitle.setTextColor(color(R.color.ink));
        detailTitle.setSingleLine(true);
        detailTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(detailTitle, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // 列表 / 宫格切换：与文件页同一个图标语义，点按在两态之间来回
        detailViewToggle = new ImageButton(activity);
        detailViewToggle.setImageResource(R.drawable.ic_grid);
        detailViewToggle.setPadding(dp(9), dp(9), dp(9), dp(9));
        detailViewToggle.setScaleType(ImageView.ScaleType.FIT_CENTER);
        detailViewToggle.setContentDescription("切换列表或宫格");
        detailViewToggle.setColorFilter(color(R.color.ink2));
        TypedValue ripple = new TypedValue();
        if (activity.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackgroundBorderless, ripple, true)) {
            detailViewToggle.setBackgroundResource(ripple.resourceId);
        }
        detailViewToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleDetailView();
            }
        });
        LinearLayout.LayoutParams toggleParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        toggleParams.setMarginStart(dp(6));
        header.addView(detailViewToggle, toggleParams);

        detailBox.addView(header, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // 定案：详情页顶部沿用 column 顶层那一排日期芯片，不在 detailBox 里再造第二排。
        // 概览与详情共用同一个 dateMode，所以进去后芯片位置不变、高亮不变，点一下就地重筛。

        LinearLayout detailBody = new LinearLayout(activity);
        detailBody.setOrientation(LinearLayout.VERTICAL);
        detailBox.addView(detailBody, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        FileAdapter.Listener openListener = new FileAdapter.Listener() {
            @Override
            public void onOpen(FileEntry entry) {
                if (selecting) {
                    toggleSelection(entry);            // 多选模式：点按即切换选中
                    return;
                }
                if (entry.directory) {
                    openEntry(entry);                  // 文件夹：单击即进入
                } else {
                    showEntryMenu(entry);              // 文件：单击出操作菜单
                }
            }
        };
        FileAdapter.LongPressListener longPressListener = new FileAdapter.LongPressListener() {
            @Override
            public void onLongPress(FileEntry entry) {
                if (entry.directory) {
                    showEntryMenu(entry);              // 文件夹：长按出操作菜单
                } else {
                    enterSelection(entry);             // 文件：长按触发多选
                }
            }
        };

        detailAdapter = new FileAdapter(activity, false, openListener, true);
        detailAdapter.setLongPressListener(longPressListener);
        detailGridAdapter = new FileAdapter(activity, true, openListener, true);
        detailGridAdapter.setLongPressListener(longPressListener);

        // 两套视图叠在一起，切换时交叉淡出；沿用文件页的缩略图与长按逻辑
        detailStack = new FrameLayout(activity);
        detailBody.addView(detailStack, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        detailList = new ListView(activity);
        detailList.setDivider(new ColorDrawable(color(R.color.lineSoft)));
        detailList.setDividerHeight(dp(0.5f));
        detailList.setPadding(0, dp(2), 0, dp(8));
        detailList.setClipToPadding(false);
        detailList.setAdapter(detailAdapter);
        detailStack.addView(detailList, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        detailGrid = new GridView(activity);
        detailGrid.setNumColumns(lastDetailGridMode + 2);
        detailGrid.setHorizontalSpacing(dp(6));
        detailGrid.setVerticalSpacing(dp(2));
        detailGrid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        detailGrid.setPadding(dp(14), dp(4), dp(14), dp(8));
        detailGrid.setClipToPadding(false);
        detailGrid.setAdapter(detailGridAdapter);
        detailGrid.setVisibility(View.GONE);
        detailStack.addView(detailGrid, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        detailHint = new TextView(activity);
        detailHint.setTextSize(12);
        detailHint.setTextColor(color(R.color.ink3));
        detailHint.setGravity(Gravity.CENTER);
        detailHint.setVisibility(View.GONE);
        detailBody.addView(detailHint, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        selectionBar = new SelectionBar(activity, new SelectionBar.Host() {
            @Override
            public void onAction(int action) {
                runSelectionAction(action);
            }

            @Override
            public void onCancel() {
                exitSelection();
            }

            @Override
            public void onToggleSelectAll() {
                toggleSelectAll();
            }
        });
        selectionBar.attach(page);

        // 概览「最近文件」：列表与四宫格两套视图叠在一起，切换时交叉淡出。
        // 与详情页的区别只在于手势——概览是摘要行、不是可多选清单，长按一律出菜单，不进多选
        recentStack = new FrameLayout(activity);
        recentListBox = new LinearLayout(activity);
        recentListBox.setOrientation(LinearLayout.VERTICAL);
        recentStack.addView(recentListBox, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        recentGridBox = new LinearLayout(activity);
        recentGridBox.setOrientation(LinearLayout.VERTICAL);
        recentGridBox.setPadding(0, dp(4), 0, dp(4));
        recentGridBox.setVisibility(View.GONE);
        recentStack.addView(recentGridBox, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        updateDateChips();
    }

    public void show() {
        visible = true;
        selectedKind = null;
        boolean wasHidden = page.getVisibility() != View.VISIBLE;
        page.setVisibility(View.VISIBLE);
        if (wasHidden) {
            Ui.fadeIn(page);
        }
        overviewScroll.setVisibility(View.VISIBLE);
        detailBox.setVisibility(View.GONE);
        refresh();
    }

    public void hide() {
        visible = false;
        page.setVisibility(View.GONE);
        exitSelection();
    }

    public void onIndexReady() {
        if (visible) {
            refresh();
        }
    }

    public boolean canGoBack() {
        return selectedKind != null;
    }

    public void goBack() {
        if (cancelSelection()) {
            return;   // 多选中先退多选，不离开详情页
        }
        selectedKind = null;
        detailGeneration++;
        Ui.crossFade(detailBox, overviewScroll);
        refresh();
    }

    private void refresh() {
        if (selectedKind == null) {
            refreshOverview();
        } else {
            loadDetail();
        }
    }

    // ---------------- 概览 ----------------

    private void refreshOverview() {
        if (!store.isReady()) {
            overviewBox.removeAllViews();
            TextView loading = new TextView(activity);
            loading.setText("正在索引编目全盘文件…");
            loading.setTextSize(12);
            loading.setTextColor(color(R.color.ink3));
            loading.setPadding(0, dp(24), 0, 0);
            overviewBox.addView(loading);
            return;
        }
        final int gen = ++overviewGeneration;
        final FileFilterSpec filter = buildFilter();
        // 未筛日期时看近 30 天；筛了就严格用芯片的起点 —— 早先取两者的较大值，
        // 选「今年」也仍然只回溯 30 天，标题与内容两头对不上
        final long since = filter.dateFrom > 0
                ? filter.dateFrom : System.currentTimeMillis() - 30 * DAY;
        new Thread(new Runnable() {
            @Override
            public void run() {
                Map<FileKind, long[]> stats = new EnumMap<>(FileKind.class);
                for (FileKind kind : FileKind.values()) {
                    stats.put(kind, new long[]{0, 0});
                }
                for (FileEntry entry : store.entries()) {
                    if (entry.directory || !filter.accept(entry)) {
                        continue;
                    }
                    long[] slot = stats.get(entry.kind());
                    if (slot != null) {
                        slot[0]++;
                        slot[1] += entry.size;
                    }
                }
                List<FileEntry> recent = new ArrayList<>();
                for (FileEntry entry : store.recentFiles(RECENT_LIMIT, since)) {
                    if (filter.accept(entry)) {
                        recent.add(entry);
                    }
                }
                final Map<FileKind, long[]> resultStats = stats;
                final List<FileEntry> resultRecent = recent;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (gen == overviewGeneration && visible) {
                            overviewRecent.clear();
                            overviewRecent.addAll(resultRecent);
                            // 日期芯片或索引变了，已选中的项可能已不在当前概览里：
                            // 先剔除失效项，剔干净就退出多选，否则「已选 N 项」会虚高
                            boolean pruned = false;
                            if (selecting) {
                                Set<String> alive = new LinkedHashSet<>();
                                for (FileEntry entry : resultRecent) {
                                    alive.add(entry.path);
                                }
                                pruned = selection.retainAll(alive);
                            }
                            buildOverview(resultStats, resultRecent);
                            if (selecting) {
                                if (pruned) {
                                    exitSelection();
                                } else {
                                    updateSelectionBar();
                                }
                            }
                        }
                    }
                });
            }
        }, "lanjuan-types").start();
    }

    private void buildOverview(Map<FileKind, long[]> stats, List<FileEntry> recent) {
        overviewBox.removeAllViews();

        TextView section = new TextView(activity);
        section.setText("按类型");
        section.setTextSize(11);
        section.setTextColor(color(R.color.ink3));
        section.setLetterSpacing(0.12f);
        section.setPadding(0, dp(6), 0, dp(8));
        overviewBox.addView(section);

        for (int start = 0; start < KINDS.length; start += 3) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = 0; i < 3; i++) {
                int index = start + i;
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        0, dp(72), 1f);
                if (i > 0) {
                    params.setMarginStart(dp(8));
                }
                if (index >= KINDS.length) {
                    row.addView(new View(activity), params);
                    continue;
                }
                FileKind kind = KINDS[index];
                long[] slot = stats.get(kind);
                row.addView(buildTile(kind, slot == null ? 0 : slot[0],
                        slot == null ? 0 : slot[1]), params);
            }
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rowParams.topMargin = dp(2);
            rowParams.bottomMargin = dp(8);
            overviewBox.addView(row, rowParams);
        }

        LinearLayout recentHeader = new LinearLayout(activity);
        recentHeader.setOrientation(LinearLayout.HORIZONTAL);
        recentHeader.setGravity(Gravity.CENTER_VERTICAL);
        recentHeader.setPadding(0, dp(8), 0, dp(2));
        TextView recentTitle = new TextView(activity);
        recentTitle.setText("最近文件");
        recentTitle.setTextSize(11);
        recentTitle.setTextColor(color(R.color.ink3));
        recentTitle.setLetterSpacing(0.12f);
        recentHeader.addView(recentTitle, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView recentCount = new TextView(activity);
        String span = recentSpan();
        recentCount.setText(recent.isEmpty() ? span : span + " · " + recent.size() + " 项");
        recentCount.setTextSize(11);
        recentCount.setTextColor(color(R.color.ink3));
        recentCount.setPadding(0, 0, dp(4), 0);
        recentHeader.addView(recentCount);
        // 列表 / 四宫格切换：与详情页同一个图标语义，摆在计数右侧
        recentViewToggle = new ImageButton(activity);
        recentViewToggle.setImageResource(R.drawable.ic_grid);
        recentViewToggle.setPadding(dp(7), dp(7), dp(7), dp(7));
        recentViewToggle.setScaleType(ImageView.ScaleType.FIT_CENTER);
        recentViewToggle.setContentDescription("切换列表或宫格");
        recentViewToggle.setColorFilter(color(R.color.ink2));
        TypedValue recentRipple = new TypedValue();
        if (activity.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackgroundBorderless, recentRipple, true)) {
            recentViewToggle.setBackgroundResource(recentRipple.resourceId);
        }
        recentViewToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleRecentView();
            }
        });
        // 定案（2026-10-29）：概览这行的左右两侧严格对称 ——
        // 左侧「最近文件」的左 padding 18dp 由 overviewBox 给出，右侧让图形右边缘也落在 18dp 上，
        // 故取负外边距抵掉按钮内 padding 7dp；触控热区仍是 30dp，不受负边距影响。
        // 图形视觉 16dp（30 − 7×2），比原先的 24dp 收敛，配 11sp 的分组标题才不压行。
        LinearLayout.LayoutParams recentToggleParams =
                new LinearLayout.LayoutParams(dp(30), dp(30));
        recentToggleParams.setMarginEnd(dp(-7));
        recentHeader.addView(recentViewToggle, recentToggleParams);
        overviewBox.addView(recentHeader);

        if (recent.isEmpty()) {
            TextView empty = new TextView(activity);
            empty.setText(span + "尚无新卷");
            empty.setTextSize(12);
            empty.setTextColor(color(R.color.ink3));
            empty.setPadding(0, dp(16), 0, dp(8));
            overviewBox.addView(empty);
            return;
        }
        renderRecentBoxes(recent);
        overviewBox.addView(recentStack);
        applyRecentMode(false);
    }

    /** 重建概览「最近文件」的列表与宫格内容，用于多选态下刷新勾选框与高亮 */
    private void renderRecentBoxes(List<FileEntry> recent) {
        recentListBox.removeAllViews();
        for (FileEntry entry : recent) {
            View divider = new View(activity);
            divider.setBackgroundColor(color(R.color.lineSoft));
            recentListBox.addView(divider, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
            recentListBox.addView(buildRecentRow(entry));
        }
        recentGridBox.removeAllViews();
        LinearLayout row = null;
        for (int i = 0; i < recent.size(); i++) {
            if (i % RECENT_COLS == 0) {
                row = new LinearLayout(activity);
                row.setOrientation(LinearLayout.HORIZONTAL);
                recentGridBox.addView(row, new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
            }
            row.addView(buildRecentCell(recent.get(i)), new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
    }

    /** 多选态下重绘概览「最近文件」区（手搓 View 无复用，靠整体重建刷新勾选框） */
    private void rerenderOverviewRecent() {
        if (selectedKind == null && overviewRecent != null && !overviewRecent.isEmpty()) {
            renderRecentBoxes(overviewRecent);
            applyRecentMode(false);
        }
    }

    /** 「最近文件」的时间跨度：筛了日期就跟芯片走，没筛才是近 30 天 */
    private String recentSpan() {
        return dateMode > 0 ? DATE_LABELS[dateMode] : "近 30 天";
    }

    /** 概览「最近文件」：列表 / 四宫格来回切 */
    private void toggleRecentView() {
        if (recentViewMode == 0) {
            recentViewMode = lastRecentGridMode;
        } else {
            lastRecentGridMode = recentViewMode;
            recentViewMode = 0;
        }
        applyRecentMode(true);
    }

    private void applyRecentMode(boolean animate) {
        boolean gridOn = recentViewMode > 0;
        recentViewToggle.setImageResource(gridOn ? R.drawable.ic_list : R.drawable.ic_grid);
        View show = gridOn ? recentGridBox : recentListBox;
        View hide = gridOn ? recentListBox : recentGridBox;
        if (animate && show.getVisibility() != View.VISIBLE) {
            Ui.crossFade(hide, show);
        } else {
            show.setAlpha(1f);
            show.setVisibility(View.VISIBLE);
            hide.setVisibility(View.GONE);
        }
    }

    private View buildTile(final FileKind kind, long count, long size) {
        LinearLayout tile = new LinearLayout(activity);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setBackgroundResource(R.drawable.bg_card);
        tile.setPadding(dp(11), dp(10), dp(11), dp(9));
        tile.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 概览多选态直接点类型卡片：先退多选，避免操作条带着旧选中跨到详情页
                exitSelection();
                selectedKind = kind;
                resetDetailScroll = true;
                Ui.crossFade(overviewScroll, detailBox);
                loadDetail();
            }
        });

        LinearLayout top = new LinearLayout(activity);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(activity);
        dot.setBackground(Ui.roundRect(activity, TypeRegistry.colorOf(kind), 4, 0, 0));
        top.addView(dot, new LinearLayout.LayoutParams(dp(8), dp(8)));
        TextView label = new TextView(activity);
        label.setText(kind.label);
        label.setTextSize(13);
        label.setTextColor(color(R.color.ink));
        label.setPadding(dp(6), 0, 0, 0);
        top.addView(label);
        tile.addView(top);

        TextView countView = new TextView(activity);
        countView.setText(count == 0 ? "暂无" : count(count) + " 项");
        countView.setTextSize(12);
        countView.setTextColor(color(R.color.ink2));
        countView.setPadding(0, dp(6), 0, 0);
        tile.addView(countView);

        TextView sizeView = new TextView(activity);
        sizeView.setText(count == 0 ? "—" : Format.size(size));
        sizeView.setTextSize(11);
        sizeView.setTextColor(color(R.color.ink3));
        sizeView.setPadding(0, dp(1), 0, 0);
        tile.addView(sizeView);
        return tile;
    }

    private View buildRecentRow(final FileEntry entry) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(9), 0, dp(9));
        row.setBackgroundColor(color(R.color.paper));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selecting) {
                    toggleSelection(entry);     // 多选模式：点按即切换选中
                    return;
                }
                if (entry.directory) {
                    openEntry(entry);          // 文件夹：单击即进入
                } else {
                    showEntryMenu(entry);      // 文件：单击出操作菜单
                }
            }
        });
        // 长按：文件进多选、文件夹弹菜单（与详情页、文件页一致）
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (entry.directory) {
                    showEntryMenu(entry);
                } else {
                    enterSelection(entry);
                }
                return true;
            }
        });
        boolean selected = selecting && selection.contains(entry.path);
        if (selected) {
            row.setBackgroundColor(color(R.color.jadeSoft));
        }
        FrameLayout iconHost = new FrameLayout(activity);
        iconHost.setBackground(Ui.roundRect(activity,
                Ui.blend(TypeRegistry.colorOf(entry.kind()), color(R.color.paper), 0.90f), 10, 0, 0));
        TextView badge = new TextView(activity);
        if (entry.directory) {
            ImageView folder = new ImageView(activity);
            folder.setImageResource(R.drawable.ic_folder);
            Ui.tint(folder, TypeRegistry.colorOf(FileKind.FOLDER));
            folder.setPadding(dp(8), dp(8), dp(8), dp(8));
            iconHost.addView(folder, new FrameLayout.LayoutParams(dp(40), dp(40)));
        } else {
            FileKind kind = entry.kind();
            badge.setText(extensionOf(entry.ext));
            badge.setTextSize(11);
            badge.setGravity(Gravity.CENTER);
            badge.setTextColor(kind == FileKind.OTHER ? color(R.color.ink3)
                    : TypeRegistry.colorOf(kind));
            iconHost.addView(badge, new FrameLayout.LayoutParams(dp(40), dp(40)));
        }
        row.addView(iconHost, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textParams.setMarginStart(dp(11));
        row.addView(text, textParams);

        TextView name = new TextView(activity);
        name.setText(entry.name);
        name.setTextSize(14);
        name.setTextColor(color(R.color.ink));
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        text.addView(name);

        TextView meta = new TextView(activity);
        meta.setText(entry.directory
                ? "文件夹 · " + Format.relativeTime(entry.modified, System.currentTimeMillis())
                : Format.size(entry.size) + " · " + entry.parentPath());
        meta.setTextSize(11);
        meta.setTextColor(color(R.color.ink3));
        meta.setSingleLine(true);
        meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        meta.setPadding(0, dp(2), 0, 0);
        text.addView(meta);

        row.addView(buildCheck(selected), new LinearLayout.LayoutParams(dp(20), dp(20)));
        return row;
    }

    /** 勾选框：多选态显示，选中打勾（青玉实心 + 白勾），未选中空心圆 */
    private ImageView buildCheck(boolean selected) {
        ImageView check = new ImageView(activity);
        check.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        check.setPadding(dp(2), dp(2), dp(2), dp(2));
        if (selecting) {
            check.setVisibility(View.VISIBLE);
            // 选中：白勾叠青玉实心圆；未选中：只留灰描边空心圆，不给对勾
            check.setImageResource(selected ? R.drawable.ic_check_white : 0);
            check.setBackgroundResource(selected ? R.drawable.bg_check_on : R.drawable.bg_check_off);
        } else {
            check.setVisibility(View.GONE);
        }
        return check;
    }

    /** 概览「最近文件」的宫格单元：与 item_file_grid 同一套（56dp 图标位 + 12sp 名 + 10sp 副行） */
    private View buildRecentCell(final FileEntry entry) {
        LinearLayout cell = new LinearLayout(activity);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(2), dp(8), dp(2), dp(8));
        cell.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selecting) {
                    toggleSelection(entry);     // 多选模式：点按即切换选中
                    return;
                }
                if (entry.directory) {
                    openEntry(entry);          // 文件夹：单击即进入
                } else {
                    showEntryMenu(entry);      // 文件：单击出操作菜单
                }
            }
        });
        // 长按：文件进多选、文件夹弹菜单（与详情页、文件页一致）
        cell.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                if (entry.directory) {
                    showEntryMenu(entry);
                } else {
                    enterSelection(entry);
                }
                return true;
            }
        });
        boolean selected = selecting && selection.contains(entry.path);
        if (selected) {
            cell.setBackgroundColor(color(R.color.jadeSoft));
        }

        FrameLayout iconHost = new FrameLayout(activity);
        iconHost.setBackground(Ui.roundRect(activity,
                Ui.blend(TypeRegistry.colorOf(entry.kind()), color(R.color.paper), 0.90f),
                recentMetrics.radius, 0, 0));
        FileKind kind = entry.kind();
        if (entry.directory) {
            ImageView folder = new ImageView(activity);
            folder.setImageResource(R.drawable.ic_folder);
            Ui.tint(folder, TypeRegistry.colorOf(FileKind.FOLDER));
            folder.setPadding(dp(recentMetrics.iconPad), dp(recentMetrics.iconPad),
                    dp(recentMetrics.iconPad), dp(recentMetrics.iconPad));
            folder.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            iconHost.addView(folder, new FrameLayout.LayoutParams(
                    dp(recentMetrics.tile), dp(recentMetrics.tile)));
        } else {
            TextView badge = new TextView(activity);
            badge.setText(extensionOf(entry.ext));
            badge.setTextSize(recentMetrics.badgeSp);
            badge.setGravity(Gravity.CENTER);
            badge.setSingleLine(true);
            badge.setTypeface(android.graphics.Typeface.SERIF);
            badge.setTextColor(kind == FileKind.OTHER ? color(R.color.ink3)
                    : TypeRegistry.colorOf(kind));
            iconHost.addView(badge, new FrameLayout.LayoutParams(
                    dp(recentMetrics.tile), dp(recentMetrics.tile)));
        }
        // 宫格勾选框：浮在图标右上角
        FrameLayout.LayoutParams checkParams = new FrameLayout.LayoutParams(
                dp(recentMetrics.check), dp(recentMetrics.check));
        checkParams.gravity = Gravity.TOP | Gravity.END;
        iconHost.addView(buildCheck(selected), checkParams);
        cell.addView(iconHost, new LinearLayout.LayoutParams(
                dp(recentMetrics.tile), dp(recentMetrics.tile)));

        TextView name = new TextView(activity);
        name.setText(entry.name);
        name.setTextSize(recentMetrics.nameSp);
        name.setMinHeight(dp(recentMetrics.nameBox));
        name.setGravity(Gravity.CENTER);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        cell.addView(name);

        TextView meta = new TextView(activity);
        meta.setText(entry.directory ? "文件夹" : Format.size(entry.size));
        meta.setTextSize(10);
        meta.setGravity(Gravity.CENTER);
        meta.setSingleLine(true);
        meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        meta.setTextColor(color(R.color.ink3));
        cell.addView(meta);
        return cell;
    }

    // ---------------- 分类清单 ----------------

    private View activeDetailView() {
        return detailViewMode > 0 ? detailGrid : detailList;
    }

    private void toggleDetailView() {
        if (detailViewMode == 0) {
            detailViewMode = lastDetailGridMode;
        } else {
            lastDetailGridMode = detailViewMode;
            detailViewMode = 0;
        }
        applyDetailMode(true);
    }

    /** 按当前模式摆好两套视图；animate 为 true 时由交叉淡出接手 */
    private void applyDetailMode(boolean animate) {
        boolean gridOn = detailViewMode > 0;
        if (gridOn) {
            int cols = Math.max(2, detailViewMode + 2);
            detailGrid.setNumColumns(cols);
            detailGridAdapter.setColumns(cols);
        }
        detailViewToggle.setImageResource(gridOn ? R.drawable.ic_list : R.drawable.ic_grid);
        View show = gridOn ? detailGrid : detailList;
        View hide = gridOn ? detailList : detailGrid;
        int index = hide.getVisibility() == View.VISIBLE
                ? ((AbsListView) hide).getFirstVisiblePosition() : 0;
        if (animate && show.getVisibility() != View.VISIBLE) {
            Ui.crossFade(hide, show);
        } else {
            show.setAlpha(1f);
            show.setVisibility(View.VISIBLE);
            hide.setVisibility(View.GONE);
        }
        if (gridOn) {
            detailGrid.setSelection(index);
        } else {
            detailList.setSelection(index);
        }
    }

    private void loadDetail() {
        if (selectedKind == null) {
            return;
        }
        if (!store.isReady()) {
            detailHint.setText("正在索引编目全盘文件…");
            detailHint.setVisibility(View.VISIBLE);
            detailStack.setVisibility(View.GONE);
            detailTitle.setText(selectedKind.label);
            return;
        }
        final int gen = ++detailGeneration;
        final FileKind kind = selectedKind;
        final FileFilterSpec filter = buildFilter();
        final SortSpec sort = new SortSpec(SortSpec.Field.DATE, false, true);
        detailTitle.setText(kind.label + " · 筛选中…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<FileEntry> files = store.byKind(kind, filter, sort, DETAIL_LIMIT);
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (gen != detailGeneration || selectedKind != kind) {
                            return;
                        }
                        detailEntries.clear();
                        detailEntries.addAll(files);
                        if (selecting) {
                            // 清单已重算，原选中项可能不复存在，统一退出多选
                            exitSelection();
                        }
                        detailAdapter.setEntries(files);
                        detailGridAdapter.setEntries(files);
                        String suffix = files.size() >= DETAIL_LIMIT
                                ? " · 仅显示前 " + DETAIL_LIMIT + " 项" : "";
                        detailTitle.setText(kind.label + " · " + count(files.size()) + " 项" + suffix);
                        if (files.isEmpty()) {
                            detailStack.setVisibility(View.GONE);
                            detailHint.setText("此分类在所选日期内没有文件");
                            detailHint.setVisibility(View.VISIBLE);
                        } else {
                            detailHint.setVisibility(View.GONE);
                            boolean wasHidden = detailStack.getVisibility() != View.VISIBLE;
                            detailStack.setVisibility(View.VISIBLE);
                            applyDetailMode(false);
                            if (resetDetailScroll) {
                                resetDetailScroll = false;
                                detailList.setSelectionFromTop(0, 0);
                                detailGrid.setSelectionFromTop(0, 0);
                            }
                            if (wasHidden) {
                                Ui.riseIn(activeDetailView(), 6);
                            }
                        }
                    }
                });
            }
        }, "lanjuan-types-detail").start();
    }

    private void openEntry(FileEntry entry) {
        if (entry.directory) {
            shell.openFolder(entry.path);
        } else {
            FileOps.open(activity, new File(entry.path));
        }
    }

    /** 单条目操作菜单：单击文件、长按文件夹共用，与文件页同一套动作 */
    private void showEntryMenu(final FileEntry entry) {
        FileMenu.show(activity, entry, new FileMenu.Host() {
            @Override
            public void onOpen(FileEntry e) {
                openEntry(e);
            }

            @Override
            public void onOpenFolder(String path) {
                shell.openFolder(path);
            }

            @Override
            public void onChanged() {
                if (selecting) {
                    exitSelection();
                }
                // 必须走 refresh 而不是 loadDetail：本菜单也能从概览「最近文件」打开，
                // 那时 selectedKind 为 null，loadDetail 会直接 return，
                // 于是删掉或改名之后概览里还挂着旧条目
                refresh();
            }

            @Override
            public void onSelectAll(FileEntry e) {
                // 目录菜单里的「全选」= 进入多选并选中该文件夹（算 1 项），
                // 后续删除/移动/复制对目录整体递归，无需展开子项
                enterSelection(e);
            }
        });
    }

    // ---------------- 多选 ----------------

    private void enterSelection(FileEntry entry) {
        selecting = true;
        selection.clear();
        selection.add(entry.path);
        updateSelectionBar();
    }

    private void toggleSelection(FileEntry entry) {
        if (!selection.remove(entry.path)) {
            selection.add(entry.path);
        }
        if (selection.isEmpty()) {
            exitSelection();
            return;
        }
        updateSelectionBar();
    }

    /** 当前多选的数据源：概览「最近文件」或详情清单 */
    private List<FileEntry> selectionSource() {
        return selectedKind == null ? overviewRecent : detailEntries;
    }

    /**
     * 「全选 / 取消全选」——同一枚芯片的两种状态。
     * 已全选时再点仅清空选中（保留多选态），退出多选交由「取消」按钮或返回键。
     */
    private void toggleSelectAll() {
        List<FileEntry> src = selectionSource();
        if (!src.isEmpty() && selection.size() >= src.size()) {
            selection.clear();
            updateSelectionBar();
            return;
        }
        for (FileEntry entry : src) {
            selection.add(entry.path);
        }
        updateSelectionBar();
    }

    private void exitSelection() {
        selecting = false;
        selection.clear();
        updateSelectionBar();
    }

    /** 返回键或返回按钮调用：多选时退选并吃掉事件 */
    public boolean cancelSelection() {
        if (!selecting) {
            return false;
        }
        exitSelection();
        return true;
    }

    private void updateSelectionBar() {
        if (selectionBar == null) {
            return;
        }
        List<FileEntry> src = selectionSource();
        if (selecting) {
            // 全选芯片要看得到状态：当前数据源选满 → 变「取消全选」并点亮
            selectionBar.show(selection.size(),
                    !src.isEmpty() && selection.size() >= src.size());
        } else {
            selectionBar.hide();
        }
        detailAdapter.setSelection(selecting, selection);
        detailGridAdapter.setSelection(selecting, selection);
        // 概览态：recent 区是手搓 View，须重绘以刷新勾选框与高亮
        if (selectedKind == null) {
            rerenderOverviewRecent();
        }
        // 底部操作条会盖住最后几条，按状态给列表留白
        int bottom = dp(selecting ? 96 : 8);
        detailList.setPadding(0, dp(2), 0, bottom);
        detailGrid.setPadding(dp(14), dp(4), dp(14), bottom);
    }

    private List<FileEntry> selectedEntries() {
        List<FileEntry> out = new ArrayList<>();
        for (FileEntry entry : selectionSource()) {
            if (selection.contains(entry.path)) {
                out.add(entry);
            }
        }
        return out;
    }

    private void runSelectionAction(int action) {
        List<FileEntry> entries = selectedEntries();
        if (entries.isEmpty()) {
            exitSelection();
            return;
        }
        if (action == SelectionBar.ACTION_OPEN) {
            if (entries.size() != 1) {
                shell.toast("打开仅支持单选");
                return;
            }
            FileEntry entry = entries.get(0);
            exitSelection();
            openEntry(entry);
        } else if (action == SelectionBar.ACTION_SHARE) {
            List<File> files = new ArrayList<>();
            int dirCount = 0;
            for (FileEntry entry : entries) {
                if (entry.directory) {
                    dirCount++;
                } else {
                    files.add(new File(entry.path));
                }
            }
            if (files.isEmpty()) {
                shell.toast("文件夹无法分享");
                return;
            }
            if (dirCount > 0) {
                shell.toast("已跳过 " + dirCount + " 个文件夹");
            }
            exitSelection();
            FileOps.shareMany(activity, files);
        } else if (action == SelectionBar.ACTION_RENAME) {
            if (entries.size() != 1) {
                shell.toast("重命名仅支持单选");
                return;
            }
            final FileEntry entry = entries.get(0);
            exitSelection();
            FileOps.rename(activity, entry, new FileOps.Done() {
                @Override
                public void onDone() {
                    // 概览态 selectedKind 为空，loadDetail 会直接返回；refresh 两态都覆盖
                    refresh();
                }
            });
        } else if (action == SelectionBar.ACTION_COPY || action == SelectionBar.ACTION_MOVE) {
            final List<File> files = new ArrayList<>();
            for (FileEntry entry : entries) {
                files.add(new File(entry.path));
            }
            final boolean move = action == SelectionBar.ACTION_MOVE;
            // 分类清单没有「当前目录」，以首个选中项的父目录作为选择器起点
            File start = files.get(0).getParentFile();
            if (start == null || !start.isDirectory()) {
                shell.toast("无法定位所在目录");
                return;
            }
            exitSelection();
            DirPicker.show(activity, move, start,
                    new DirPicker.Listener() {
                        @Override
                        public void onPicked(File dir) {
                            if (!validateTargets(files, dir)) {
                                return;
                            }
                            FileOps.confirmTransfer(activity, files, dir, move, new FileOps.Done() {
                                @Override
                                public void onDone() {
                                    refresh();
                                }
                            });
                        }
                    });
        } else if (action == SelectionBar.ACTION_DELETE) {
            final List<File> files = new ArrayList<>();
            for (FileEntry entry : entries) {
                files.add(new File(entry.path));
            }
            exitSelection();
            FileOps.delete(activity, files, new FileOps.Done() {
                @Override
                public void onDone() {
                    refresh();
                }
            });
        } else if (action == SelectionBar.ACTION_INFO) {
            if (entries.size() != 1) {
                shell.toast("详细信息仅支持单选");
                return;
            }
            FileEntry entry = entries.get(0);
            exitSelection();
            FileInfo.show(activity, new File(entry.path));
        }
    }

    /** 目标目录不能落在被移动的文件夹自身内部 */
    private boolean validateTargets(List<File> files, File targetDir) {
        for (File file : files) {
            if (file.isDirectory() && FileOps.isInside(targetDir, file)) {
                shell.toast("不能复制或移动到自身目录内");
                return false;
            }
        }
        return true;
    }

    // ---------------- 通用 ----------------

    private FileFilterSpec buildFilter() {
        FileFilterSpec filter = new FileFilterSpec();
        filter.includeDirs = false;
        if (dateMode > 0) {
            filter.dateFrom = dateFrom();
        }
        return filter;
    }

    private long dateFrom() {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        long today = calendar.getTimeInMillis();
        switch (dateMode) {
            case 1:
                return today;
            case 2:
                return today - 6 * DAY;
            case 3:
                return today - 29 * DAY;
            case 4:
                calendar.set(Calendar.DAY_OF_YEAR, 1);
                return calendar.getTimeInMillis();
            default:
                return 0;
        }
    }

    private TextView chip(String text) {
        TextView chip = new TextView(activity);
        chip.setText(text);
        chip.setTextSize(11);
        chip.setSingleLine(true);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(11), dp(5), dp(11), dp(5));
        Ui.styleChip(chip, false);
        return chip;
    }

    /** 造一排日期芯片（总览页、详情页共用），选中态由 updateDateChips 统一同步 */
    private HorizontalScrollView buildDateRow() {
        TextView[] chips = new TextView[DATE_LABELS.length];
        dateChipSets.add(chips);
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(10), 0, dp(9));
        for (int i = 0; i < DATE_LABELS.length; i++) {
            final int index = i;
            TextView chip = chip(DATE_LABELS[i]);
            chips[i] = chip;
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    dateMode = index;
                    updateDateChips();
                    resetDetailScroll = true;
                    refresh();
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            // 首末各留 18dp（原 14dp），与下方卡片、标题的 18dp 左基准对齐
            params.setMarginStart(dp(index == 0 ? 18 : 7));
            params.setMarginEnd(dp(index == DATE_LABELS.length - 1 ? 18 : 0));
            row.addView(chip, params);
        }
        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(row, new HorizontalScrollView.LayoutParams(
                HorizontalScrollView.LayoutParams.WRAP_CONTENT,
                HorizontalScrollView.LayoutParams.WRAP_CONTENT));
        return scroll;
    }

    private void updateDateChips() {
        for (TextView[] set : dateChipSets) {
            for (int i = 0; i < set.length; i++) {
                Ui.styleChip(set[i], i == dateMode);
            }
        }
    }

    private static String extensionOf(String ext) {
        if (ext == null || ext.isEmpty()) {
            return "·";
        }
        String upper = ext.toUpperCase(Locale.US);
        return upper.length() <= 4 ? upper : upper.substring(0, 4);
    }

    private static String count(long value) {
        return String.format(Locale.US, "%,d", value);
    }

    private int dp(float value) {
        return Ui.dp(activity, value);
    }

    private int color(int id) {
        return activity.getResources().getColor(id);
    }
}
