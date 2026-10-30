package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PorterDuff;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.util.TypedValue;
import android.view.inputmethod.InputMethodManager;
import android.widget.AbsListView;
import android.widget.EditText;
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
import com.lrtwjhs.lanjuan.core.SearchEngine;
import com.lrtwjhs.lanjuan.core.SearchHit;
import com.lrtwjhs.lanjuan.core.SearchQuery;
import com.lrtwjhs.lanjuan.core.SearchToken;
import com.lrtwjhs.lanjuan.core.SortSpec;
import com.lrtwjhs.lanjuan.data.AccessLogStore;
import com.lrtwjhs.lanjuan.data.IndexStore;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 搜索页：实时检索、五种匹配模式、组合筛选、搜索历史与命中高亮。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class SearchPage {

    public interface Shell {
        void openFolder(String path);

        void toast(String text);
    }

    private static final int SEARCH_LIMIT = 600;
    /** 关键词可输字数上限，与顶部搜索浮层共用同一个值 */
    private static final int QUERY_MAX = Dialogs.SEARCH_MAX;
    private static final long DAY = 24L * 60 * 60 * 1000;
    private static final long MB = 1024L * 1024;
    private static final long GB = 1024L * MB;
    private static final String PREFS = "lanjuan_search";
    private static final String KEY_HISTORY = "history";

    private static final FileKind[] TYPE_KINDS = {
            null, FileKind.FOLDER, FileKind.IMAGE, FileKind.VIDEO, FileKind.AUDIO,
            FileKind.DOCUMENT, FileKind.ARCHIVE, FileKind.APK, FileKind.CODE, FileKind.OTHER};
    private static final String[] TYPE_LABELS = {
            "全部类型", "文件夹", "图片", "视频", "音频", "文档",
            "压缩包", "安装包", "代码", "其他"};
    private static final String[] DATE_LABELS = {"全部日期", "今天", "近 7 天", "近 30 天", "今年"};
    private static final String[] SIZE_LABELS = {
            "全部大小", "小于 1 MB", "1–10 MB", "10–100 MB", "100 MB–1 GB", "大于 1 GB"};
    private static final String[] SORT_LABELS = {
            "按相关度", "最新优先", "最早优先", "大小降序", "大小升序", "名称升序"};

    private final Activity activity;
    private final Shell shell;
    private final IndexStore store;
    private final FrameLayout page;
    private final EditText input;
    private final TextView clearButton;
    private final TextView status;
    private final TextView hint;
    private final ListView resultList;
    /** 结果页的列表 / 四宫格切换：与文件页、分类详情页同一套图标语义，列数＝模式＋2，默认 4 列 */
    private final GridView resultGrid;
    private final FileAdapter gridAdapter;
    private final ImageButton resultViewToggle;
    private int viewMode = 0;
    private int lastGridMode = 2;
    private final ScrollView historyScroll;
    private final LinearLayout historyBox;
    private final FileAdapter adapter;
    private final TextView[] modeChips = new TextView[SearchQuery.Mode.values().length];
    private final TextView chipType;
    private final TextView chipDate;
    private final TextView chipSize;
    private final TextView chipSort;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable pendingSearch = new Runnable() {
        @Override
        public void run() {
            runSearch();
        }
    };
    private final SharedPreferences prefs;

    private SearchQuery.Mode mode = SearchQuery.Mode.SMART;
    private FileKind typeKind = null;
    private int dateMode = 0;
    private int sizeMode = 0;
    private int sortMode = 0;
    private int generation = 0;
    private boolean visible = false;
    private boolean searching = false;
    private boolean dirty = false;
    /** 在途查询的取消令牌：新输入到来时取消它，旧查询最多再扫几百条就让位 */
    private SearchToken currentToken = null;
    /** 当前结果集，多选「全选」与按路径反查条目都用它 */
    private final List<SearchHit> results = new ArrayList<>();
    private final Set<String> selection = new LinkedHashSet<>();
    private SelectionBar selectionBar;
    private boolean selecting = false;

    public SearchPage(Activity activity, Shell shell, FrameLayout contentHost, IndexStore store) {
        this.activity = activity;
        this.shell = shell;
        this.store = store;
        this.prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE);

        page = new FrameLayout(activity);
        page.setBackgroundColor(color(R.color.paper));
        page.setVisibility(View.GONE);

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        page.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // 检索框
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundResource(R.drawable.bg_card);
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        barParams.setMargins(dp(14), dp(8), dp(14), dp(4));
        column.addView(bar, barParams);

        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.ic_search);
        Ui.tint(icon, color(R.color.ink3));
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(20), dp(20));
        iconParams.setMarginStart(dp(11));
        bar.addView(icon, iconParams);

        input = new EditText(activity);
        input.setSingleLine(true);
        input.setTextSize(15);
        // 关键词长度上限，过长既无实际匹配价值，也容易触发正则回溯的开销
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(QUERY_MAX)});
        input.setHint("检索文件名、扩展名、拼音首字母");
        input.setHintTextColor(color(R.color.ink3));
        input.setTextColor(color(R.color.ink));
        input.setBackground(null);
        input.setPadding(dp(9), dp(9), dp(4), dp(9));
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        bar.addView(input, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        clearButton = new TextView(activity);
        clearButton.setText("×");
        clearButton.setTextSize(20);
        clearButton.setTextColor(color(R.color.ink3));
        clearButton.setGravity(Gravity.CENTER);
        clearButton.setVisibility(View.GONE);
        LinearLayout.LayoutParams clearParams = new LinearLayout.LayoutParams(dp(34), dp(34));
        clearParams.setMarginEnd(dp(6));
        bar.addView(clearButton, clearParams);

        // ① 匹配：怎么找。每次搜索都要确认，保持常驻芯片，折叠反而多一步点击
        column.addView(labeledRow("匹配", createModeChips(), true));

        // ② 筛选：限定范围。芯片上直接回显当前值，不看就知道现在筛的什么；
        //    三项按同一个 7dp 等距排开（间距统一记在前一枚的 marginEnd 上），
        //    字放大到一屏放不下时由外边这层横向滚动兜住
        LinearLayout filterRow = new LinearLayout(activity);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        chipType = chip(true);
        chipDate = chip(true);
        chipSize = chip(true);
        addChip(filterRow, chipType, 0, 7);
        addChip(filterRow, chipDate, 0, 7);
        addChip(filterRow, chipSize, 0, 0);
        column.addView(labeledRow("筛选", filterRow, true));

        // ③ 排序：决定结果怎么呈现，不是筛选条件，独立成行并换成金色调以示区分
        LinearLayout sortRow = new LinearLayout(activity);
        sortRow.setOrientation(LinearLayout.HORIZONTAL);
        chipSort = chip(true);
        addChip(sortRow, chipSort, 0, 0);
        column.addView(labeledRow("排序", sortRow, false));

        // 状态行：左边「共 N 项 · 用时 X ms」，最右边是列表 / 四宫格切换
        LinearLayout statusRow = new LinearLayout(activity);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        status = new TextView(activity);
        status.setTextSize(11);
        status.setTextColor(color(R.color.ink3));
        status.setPadding(dp(18), dp(4), dp(4), dp(2));
        statusRow.addView(status, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        resultViewToggle = new ImageButton(activity);
        resultViewToggle.setImageResource(R.drawable.ic_grid);
        resultViewToggle.setPadding(dp(7), dp(7), dp(7), dp(7));
        resultViewToggle.setScaleType(ImageView.ScaleType.FIT_CENTER);
        resultViewToggle.setContentDescription("切换列表或宫格");
        resultViewToggle.setColorFilter(color(R.color.ink2));
        TypedValue ripple = new TypedValue();
        if (activity.getTheme().resolveAttribute(
                android.R.attr.selectableItemBackgroundBorderless, ripple, true)) {
            resultViewToggle.setBackgroundResource(ripple.resourceId);
        }
        resultViewToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleResultView();
            }
        });
        // 定案（2026-10-29）：状态行左右对称 —— 左侧「共 N 项」左 padding 18dp，
        // 右侧外边距 11dp + 按钮内 padding 7dp = 18dp，图形右边缘与左侧文字的左边缘等距。
        // 与本页概览「最近文件」那行同一套数值口径（那边容器自带 18dp padding，故取 −7dp）。
        LinearLayout.LayoutParams statusToggleParams =
                new LinearLayout.LayoutParams(dp(30), dp(30));
        statusToggleParams.setMarginEnd(dp(11));
        statusRow.addView(resultViewToggle, statusToggleParams);
        column.addView(statusRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // 结果 / 历史 / 提示
        FrameLayout body = new FrameLayout(activity);
        column.addView(body, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        adapter = new FileAdapter(activity, false, new FileAdapter.Listener() {
            @Override
            public void onOpen(FileEntry entry) {
                if (selecting) {
                    toggleSelection(entry);            // 多选模式：点按即切换选中
                    return;
                }
                if (entry.directory) {
                    openFolder(entry);                 // 文件夹：单击即进入
                } else {
                    showEntryMenu(entry);              // 文件：单击出操作菜单
                }
            }
        }, true);
        adapter.setLongPressListener(new FileAdapter.LongPressListener() {
            @Override
            public void onLongPress(FileEntry entry) {
                if (entry.directory) {
                    showEntryMenu(entry);              // 文件夹：长按出操作菜单
                } else {
                    enterSelection(entry);             // 文件：长按触发多选
                }
            }
        });

        resultList = new ListView(activity);
        resultList.setDivider(new ColorDrawable(color(R.color.lineSoft)));
        resultList.setDividerHeight(dp(0.5f));
        resultList.setPadding(0, dp(2), 0, dp(8));
        resultList.setClipToPadding(false);
        resultList.setAdapter(adapter);
        body.addView(resultList, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        gridAdapter = new FileAdapter(activity, true, new FileAdapter.Listener() {
            @Override
            public void onOpen(FileEntry entry) {
                if (selecting) {
                    toggleSelection(entry);
                    return;
                }
                if (entry.directory) {
                    openFolder(entry);
                } else {
                    showEntryMenu(entry);
                }
            }
        });
        gridAdapter.setLongPressListener(new FileAdapter.LongPressListener() {
            @Override
            public void onLongPress(FileEntry entry) {
                if (entry.directory) {
                    showEntryMenu(entry);              // 文件夹：长按出操作菜单
                } else {
                    enterSelection(entry);             // 文件：长按触发多选
                }
            }
        });
        resultGrid = new GridView(activity);
        resultGrid.setNumColumns(lastGridMode + 2);
        resultGrid.setHorizontalSpacing(dp(6));
        resultGrid.setVerticalSpacing(dp(2));
        resultGrid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        resultGrid.setPadding(dp(14), dp(4), dp(14), dp(8));
        resultGrid.setClipToPadding(false);
        resultGrid.setAdapter(gridAdapter);
        resultGrid.setVisibility(View.GONE);
        body.addView(resultGrid, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        historyScroll = new ScrollView(activity);
        historyScroll.setVisibility(View.GONE);
        historyBox = new LinearLayout(activity);
        historyBox.setOrientation(LinearLayout.VERTICAL);
        historyBox.setPadding(dp(18), dp(8), dp(18), dp(18));
        historyScroll.addView(historyBox, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        body.addView(historyScroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        hint = new TextView(activity);
        hint.setTextSize(12);
        hint.setTextColor(color(R.color.ink3));
        hint.setGravity(Gravity.CENTER);
        hint.setLineSpacing(dp(4), 1f);
        hint.setPadding(dp(28), dp(20), dp(28), dp(20));
        hint.setVisibility(View.GONE);
        body.addView(hint, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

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

        contentHost.addView(page, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        bindInput();
        bindFilters();
        updateChips();
    }

    public void show() {
        visible = true;
        boolean wasHidden = page.getVisibility() != View.VISIBLE;
        page.setVisibility(View.VISIBLE);
        if (wasHidden) {
            Ui.fadeIn(page);
        }
        updateChips();
        if (input.getText().length() == 0) {
            showHistory();
        } else {
            runSearch();
        }
    }

    public void hide() {
        visible = false;
        page.setVisibility(View.GONE);
        exitSelection();
        hideKeyboard();
    }

    /** 顶部搜索浮层交来关键词：填进输入框，随后由 show() 统一发起检索 */
    public void searchFor(String keyword) {
        if (keyword == null) {
            return;
        }
        String text = keyword.trim();
        if (text.isEmpty()) {
            return;
        }
        input.setText(text);
        input.setSelection(input.getText().length());
        // 掐掉输入监听里的延时任务，避免同一关键词连查两次
        handler.removeCallbacks(pendingSearch);
        remember(text);
    }

    /** 索引就绪后由主界面调用 */
    public void onIndexReady() {
        if (!visible) {
            return;
        }
        if (input.getText().length() == 0) {
            showHistory();
        } else {
            runSearch();
        }
    }

    // ---------------- 输入 ----------------

    private void bindInput() {
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                clearButton.setVisibility(s.length() > 0 ? View.VISIBLE : View.GONE);
                handler.removeCallbacks(pendingSearch);
                if (s.length() == 0) {
                    showHistory();
                } else {
                    status.setText("准备检索…");
                    handler.postDelayed(pendingSearch, 240);
                }
            }
        });
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                    String text = input.getText().toString();
                    if (!text.trim().isEmpty()) {
                        remember(text);
                    }
                    handler.removeCallbacks(pendingSearch);
                    runSearch();
                    hideKeyboard();
                    return true;
                }
                return false;
            }
        });
        clearButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                input.setText("");
                input.requestFocus();
                showHistory();
            }
        });
    }

    private void hideKeyboard() {
        InputMethodManager manager =
                (InputMethodManager) activity.getSystemService(Context.INPUT_METHOD_SERVICE);
        if (manager != null) {
            manager.hideSoftInputFromWindow(input.getWindowToken(), 0);
        }
    }

    // ---------------- 检索 ----------------

    private void runSearch() {
        if (!visible) {
            return;
        }
        SearchQuery query = SearchQuery.of(input.getText().toString(), mode);
        if (query.empty()) {
            showHistory();
            return;
        }
        if (query.regexInvalid) {
            // 非法正则不能静默按「无结果」处理，明确告诉用户表达式本身有问题
            status.setText("正则表达式无效");
            showHint("正则表达式无效\n请检查括号、方括号与转义是否配对");
            return;
        }
        if (!store.isReady()) {
            showHint("正在索引编目全盘文件，稍候即可检索");
            status.setText("正在索引编目…");
            return;
        }
        if (searching) {
            // 在途查询还在扫：作废它的结果并让它尽快退场，别再等它把整库跑完
            dirty = true;
            generation++;
            SearchToken running = currentToken;
            if (running != null) {
                running.cancel();
            }
            return;
        }
        searching = true;
        dirty = false;
        final int gen = ++generation;
        final SearchToken token = new SearchToken();
        currentToken = token;
        final FileFilterSpec filter = buildFilter();
        final SortSpec sortSpec = buildSort();
        final boolean relevanceFirst = sortMode == 0;
        status.setText("检索中…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                long startedAt = System.currentTimeMillis();
                List<SearchHit> result;
                try {
                    result = store.search(query, filter, sortSpec, relevanceFirst, SEARCH_LIMIT,
                            new SearchEngine.StreamSink() {
                                @Override
                                public void onPartial(final List<SearchHit> snapshot, final int total) {
                                    activity.runOnUiThread(new Runnable() {
                                        @Override
                                        public void run() {
                                            applyPartial(gen, snapshot, total);
                                        }
                                    });
                                }
                            }, token, AccessLogStore.get(activity).boostAt(startedAt));
                } catch (Throwable error) {
                    // 正则回溯爆栈、OOM 等：必须在此复位 searching，
                    // 否则后续每次查询都卡在 searching==true 的分支直接返回，搜索页永久「检索中…」
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            searching = false;
                            if (currentToken == token) {
                                currentToken = null;
                            }
                            dirty = false;
                            status.setText("检索失败，请简化关键词后重试");
                        }
                    });
                    return;
                }
                final List<SearchHit> hits = result;
                final long cost = System.currentTimeMillis() - startedAt;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        searching = false;
                        if (currentToken == token) {
                            currentToken = null;
                        }
                        apply(gen, hits, cost);
                        if (dirty) {
                            dirty = false;
                            runSearch();
                        }
                    }
                });
            }
        }, "lanjuan-search").start();
    }

    /**
     * 流式中间态：扫描途中的磁盘序快照先上屏，让大库首字「首批即现」。
     * 不播入场动画、不写用时（那是终态的事），状态行报「已见 N 项」。
     */
    private void applyPartial(int gen, List<SearchHit> hits, int total) {
        if (gen != generation || !visible || hits.isEmpty()) {
            return;
        }
        results.clear();
        results.addAll(hits);
        if (selecting) {
            exitSelection();
        }
        historyScroll.setVisibility(View.GONE);
        adapter.setHits(hits);
        gridAdapter.setHits(hits);
        hint.setVisibility(View.GONE);
        resultList.setVisibility(viewMode == 0 ? View.VISIBLE : View.GONE);
        resultGrid.setVisibility(viewMode > 0 ? View.VISIBLE : View.GONE);
        status.setText("检索中…已见 " + total + " 项");
    }

    private void apply(int gen, List<SearchHit> hits, long cost) {
        if (gen != generation || !visible) {
            return;
        }
        results.clear();
        results.addAll(hits);
        if (selecting) {
            // 结果集已换，原选中项可能不复存在，统一退出多选
            exitSelection();
        }
        historyScroll.setVisibility(View.GONE);
        adapter.setHits(hits);
        gridAdapter.setHits(hits);
        if (hits.isEmpty()) {
            resultList.setVisibility(View.GONE);
            resultGrid.setVisibility(View.GONE);
            showHint("未检出匹配的卷册\n试试更短的关键词，或切换匹配模式");
            status.setText("未检出结果 · 用时 " + cost + " ms");
        } else {
            hint.setVisibility(View.GONE);
            AbsListView active = activeResultView();
            boolean wasHidden = active.getVisibility() != View.VISIBLE;
            resultList.setVisibility(viewMode == 0 ? View.VISIBLE : View.GONE);
            resultGrid.setVisibility(viewMode > 0 ? View.VISIBLE : View.GONE);
            if (wasHidden) {
                // 只在从「无结果 / 历史」转到结果时入场，连续输入不至于反复闪
                Ui.riseIn(active, 6);
            }
            active.setSelection(0);
            String suffix = hits.size() >= SEARCH_LIMIT ? " · 仅显示前 " + SEARCH_LIMIT + " 项" : "";
            status.setText("共 " + hits.size() + " 项 · 用时 " + cost + " ms" + suffix);
        }
    }

    /** 当前生效的结果视图：0 列表，其他为宫格 */
    private AbsListView activeResultView() {
        return viewMode > 0 ? resultGrid : resultList;
    }

    /** 列表 / 四宫格来回切 */
    private void toggleResultView() {
        if (viewMode == 0) {
            viewMode = lastGridMode;
        } else {
            lastGridMode = viewMode;
            viewMode = 0;
        }
        applyResultMode(true);
    }

    /** 按当前模式摆好两套视图；animate 为 true 时由交叉淡出接手 */
    private void applyResultMode(boolean animate) {
        boolean gridOn = viewMode > 0;
        if (gridOn) {
            resultGrid.setNumColumns(Math.max(2, viewMode + 2));
        }
        resultViewToggle.setImageResource(gridOn ? R.drawable.ic_list : R.drawable.ic_grid);
        View show = gridOn ? resultGrid : resultList;
        View hide = gridOn ? resultList : resultGrid;
        int index = hide.getVisibility() == View.VISIBLE
                ? ((AbsListView) hide).getFirstVisiblePosition() : 0;
        if (animate && show.getVisibility() != View.VISIBLE) {
            Ui.crossFade(hide, show);
        } else {
            show.setAlpha(1f);
            show.setVisibility(View.VISIBLE);
            hide.setVisibility(View.GONE);
        }
        ((AbsListView) show).setSelection(index);
    }

    private FileFilterSpec buildFilter() {
        FileFilterSpec filter = new FileFilterSpec();
        if (typeKind != null) {
            filter.kinds.add(typeKind);
        }
        if (dateMode > 0) {
            filter.dateFrom = dateFrom();
        }
        switch (sizeMode) {
            case 1:
                filter.maxSize = MB - 1;
                break;
            case 2:
                filter.minSize = MB;
                filter.maxSize = 10 * MB;
                break;
            case 3:
                filter.minSize = 10 * MB;
                filter.maxSize = 100 * MB;
                break;
            case 4:
                filter.minSize = 100 * MB;
                filter.maxSize = GB;
                break;
            case 5:
                filter.minSize = GB;
                break;
            default:
                break;
        }
        return filter;
    }

    private SortSpec buildSort() {
        switch (sortMode) {
            case 1:
                return new SortSpec(SortSpec.Field.DATE, false, true);
            case 2:
                return new SortSpec(SortSpec.Field.DATE, true, true);
            case 3:
                return new SortSpec(SortSpec.Field.SIZE, false, true);
            case 4:
                return new SortSpec(SortSpec.Field.SIZE, true, true);
            case 5:
                return new SortSpec(SortSpec.Field.NAME, true, true);
            default:
                return SortSpec.DEFAULT;
        }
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

    /** 文件夹单击：记住关键词、收起键盘后跳到文件页该目录 */
    private void openFolder(FileEntry entry) {
        remember(input.getText().toString());
        hideKeyboard();
        shell.openFolder(entry.path);
    }

    private void openFile(FileEntry entry) {
        remember(input.getText().toString());
        hideKeyboard();
        FileOps.open(activity, new File(entry.path));
    }

    /** 单条目操作菜单：单击文件、长按文件夹共用，与文件页同一套动作 */
    private void showEntryMenu(final FileEntry entry) {
        FileMenu.show(activity, entry, new FileMenu.Host() {
            @Override
            public void onOpen(FileEntry e) {
                if (e.directory) {
                    openFolder(e);
                } else {
                    openFile(e);
                }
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
                runSearch();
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

    /**
     * 「全选 / 取消全选」——同一枚芯片的两种状态。
     * 已全选时再点仅清空选中（保留多选态），退出多选交由「取消」按钮或返回键。
     */
    private void toggleSelectAll() {
        if (!results.isEmpty() && selection.size() >= results.size()) {
            selection.clear();
            updateSelectionBar();
            return;
        }
        for (SearchHit hit : results) {
            selection.add(hit.entry.path);
        }
        updateSelectionBar();
    }

    private void exitSelection() {
        selecting = false;
        selection.clear();
        updateSelectionBar();
    }

    /** 返回键调用：多选时退选并吃掉事件 */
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
        if (selecting) {
            // 全选芯片要看得到状态：整页选满 → 变「取消全选」并点亮
            selectionBar.show(selection.size(),
                    !results.isEmpty() && selection.size() >= results.size());
        } else {
            selectionBar.hide();
        }
        adapter.setSelection(selecting, selection);
        gridAdapter.setSelection(selecting, selection);
        // 底部操作条会盖住最后几条，按状态给列表留白
        int bottom = dp(selecting ? 96 : 8);
        resultList.setPadding(0, dp(2), 0, bottom);
        resultGrid.setPadding(dp(14), dp(4), dp(14), bottom);
    }

    private List<FileEntry> selectedEntries() {
        List<FileEntry> out = new ArrayList<>();
        for (SearchHit hit : results) {
            if (selection.contains(hit.entry.path)) {
                out.add(hit.entry);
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
            if (entry.directory) {
                openFolder(entry);
            } else {
                openFile(entry);
            }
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
                    runSearch();
                }
            });
        } else if (action == SelectionBar.ACTION_COPY || action == SelectionBar.ACTION_MOVE) {
            final List<File> files = new ArrayList<>();
            for (FileEntry entry : entries) {
                files.add(new File(entry.path));
            }
            final boolean move = action == SelectionBar.ACTION_MOVE;
            // 搜索结果没有「当前目录」，以首个选中项的父目录作为选择器起点
            File start = files.get(0).getParentFile();
            if (start == null || !start.isDirectory()) {
                shell.toast("无法定位所在目录");
                return;
            }
            exitSelection();
            DirPicker.show(activity, move ? "移动到" : "复制到", start,
                    new DirPicker.Listener() {
                        @Override
                        public void onPicked(File dir) {
                            if (!validateTargets(files, dir)) {
                                return;
                            }
                            FileOps.confirmTransfer(activity, files, dir, move, new FileOps.Done() {
                                @Override
                                public void onDone() {
                                    runSearch();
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
                    runSearch();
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

    // ---------------- 历史 ----------------

    private void showHistory() {
        generation++;
        results.clear();
        if (selecting) {
            exitSelection();
        }
        adapter.setHits(null);
        gridAdapter.setHits(null);
        resultList.setVisibility(View.GONE);
        resultGrid.setVisibility(View.GONE);
        hint.setVisibility(View.GONE);
        if (!store.isReady()) {
            historyScroll.setVisibility(View.GONE);
            showHint("正在索引编目全盘文件，稍候即可检索");
            status.setText("正在索引编目…");
            return;
        }
        historyScroll.setVisibility(View.VISIBLE);
        buildHistory();
        status.setText("索引 " + count(store.size()) + " 项 · 输入关键词开始检索");
    }

    private void buildHistory() {
        historyBox.removeAllViews();
        List<String> history = readHistory();
        if (history.isEmpty()) {
            TextView tip = new TextView(activity);
            tip.setText("尚无检索记录\n\n检索会同时匹配文件名、扩展名、路径与拼音首字母；\n支持多关键词、\"引号短语\" 与 -排除词。");
            tip.setTextSize(12);
            tip.setTextColor(color(R.color.ink3));
            tip.setLineSpacing(dp(5), 1f);
            tip.setPadding(0, dp(16), 0, 0);
            historyBox.addView(tip);
            return;
        }
        LinearLayout titleRow = new LinearLayout(activity);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(activity);
        title.setText("最近检索");
        title.setTextSize(11);
        title.setTextColor(color(R.color.ink3));
        title.setLetterSpacing(0.12f);
        titleRow.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView clearAll = new TextView(activity);
        clearAll.setText("清空");
        clearAll.setTextSize(11);
        clearAll.setTextColor(color(R.color.jade));
        clearAll.setPadding(dp(10), dp(4), dp(2), dp(4));
        clearAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                final int n = history == null ? 0 : history.size();
                if (n == 0) {
                    Ui.toast(activity, "暂无搜索历史");
                    return;
                }
                Dialogs.confirm(activity, "清空搜索历史 " + n + " 条？",
                        "将删除全部 " + n + " 条搜索历史，且无法恢复。",
                        "清空", new Runnable() {
                            @Override
                            public void run() {
                                saveHistory(new ArrayList<String>());
                                buildHistory();
                            }
                        });
            }
        });
        titleRow.addView(clearAll);
        historyBox.addView(titleRow, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        for (final String item : history) {
            View line = new View(activity);
            line.setBackgroundColor(color(R.color.lineSoft));
            LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, 1);
            lineParams.topMargin = dp(2);
            historyBox.addView(line, lineParams);

            TextView text = new TextView(activity);
            text.setText(item);
            text.setTextSize(14);
            text.setTextColor(color(R.color.ink2));
            text.setSingleLine(true);
            text.setEllipsize(android.text.TextUtils.TruncateAt.END);
            text.setPadding(dp(2), dp(11), dp(2), dp(11));
            text.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    input.setText(item);
                    input.setSelection(item.length());
                    handler.removeCallbacks(pendingSearch);
                    runSearch();
                }
            });

            // 逐条删除：文字占满剩余宽度，右侧一枚 × 只删这一条。
            // 不弹二次确认——删错重搜一次即可，为它弹窗反而是负担
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(text, new LinearLayout.LayoutParams(0,
                    LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            ImageView remove = new ImageView(activity);
            remove.setImageResource(R.drawable.ic_close);
            remove.setScaleType(ImageView.ScaleType.FIT_CENTER);
            remove.setPadding(dp(4), dp(4), dp(4), dp(4));
            remove.setContentDescription("移除这条检索记录");
            remove.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    List<String> left = readHistory();
                    left.remove(item);
                    saveHistory(left);
                    buildHistory();
                }
            });
            row.addView(remove, new LinearLayout.LayoutParams(dp(28), dp(28)));

            historyBox.addView(row, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
    }

    private List<String> readHistory() {
        List<String> list = new ArrayList<>();
        String raw = prefs.getString(KEY_HISTORY, "");
        if (raw == null || raw.isEmpty()) {
            return list;
        }
        for (String part : raw.split("\n")) {
            String item = part.trim();
            if (!item.isEmpty()) {
                list.add(item);
            }
        }
        return list;
    }

    private void remember(String text) {
        String item = text == null ? "" : text.trim();
        if (item.isEmpty()) {
            return;
        }
        List<String> list = readHistory();
        list.remove(item);
        list.add(0, item);
        while (list.size() > 10) {
            list.remove(list.size() - 1);
        }
        saveHistory(list);
    }

    private void saveHistory(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String item : list) {
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append(item);
        }
        prefs.edit().putString(KEY_HISTORY, sb.toString()).apply();
    }

    // ---------------- 芯片 ----------------

    private LinearLayout createModeChips() {
        SearchQuery.Mode[] modes = SearchQuery.Mode.values();
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < modes.length; i++) {
            final int index = i;
            TextView chip = chip(modes[i].label);
            modeChips[i] = chip;
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mode = SearchQuery.Mode.values()[index];
                    updateChips();
                    handler.removeCallbacks(pendingSearch);
                    runSearch();
                }
            });
            addChip(row, chip, 0, i == modes.length - 1 ? 0 : 7);
        }
        return row;
    }

    /** 一组芯片带分组标签：同类靠近、异类分离，靠标签而不是靠猜分清「怎么找 / 限定范围 / 怎么排」 */
    private View labeledRow(String label, LinearLayout inner, boolean scroll) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(2), dp(14), dp(2));

        TextView tag = new TextView(activity);
        tag.setText(label);
        tag.setTextSize(11);
        tag.setTextColor(color(R.color.ink3));
        tag.setLetterSpacing(0.12f);
        LinearLayout.LayoutParams tagParams = new LinearLayout.LayoutParams(
                dp(30), LinearLayout.LayoutParams.WRAP_CONTENT);
        tagParams.setMarginEnd(dp(4));
        row.addView(tag, tagParams);

        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        if (scroll) {
            row.addView(hScroll(inner), bodyParams);
        } else {
            row.addView(inner, bodyParams);
        }
        return row;
    }

    private HorizontalScrollView hScroll(LinearLayout inner) {
        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(inner, new HorizontalScrollView.LayoutParams(
                HorizontalScrollView.LayoutParams.WRAP_CONTENT,
                HorizontalScrollView.LayoutParams.WRAP_CONTENT));
        return scroll;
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

    /** 可展开的筛选芯片：右侧挂一枚下拉三角，点开弹选择 */
    private TextView chip(boolean dropdown) {
        TextView chip = chip("");
        if (dropdown) {
            chip.setCompoundDrawablesWithIntrinsicBounds(0, 0, R.drawable.ic_dropdown, 0);
            chip.setCompoundDrawablePadding(dp(2));
            chip.setPadding(dp(11), dp(5), dp(6), dp(5));
        }
        return chip;
    }

    /** 三角跟字走色：不选时淡墨，选中时青玉或金 */
    private void tintDropdown(TextView chip, int tint) {
        Drawable[] drawables = chip.getCompoundDrawables();
        if (drawables[2] == null) {
            return;
        }
        Drawable mark = drawables[2].mutate();
        mark.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
        chip.setCompoundDrawables(drawables[0], drawables[1], mark, drawables[3]);
    }

    private void addChip(LinearLayout row, TextView chip, int start, int gap) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMarginStart(dp(start));
        params.setMarginEnd(dp(gap));
        row.addView(chip, params);
    }

    private void bindFilters() {
        chipType.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int checked = 0;
                for (int i = 1; i < TYPE_KINDS.length; i++) {
                    if (TYPE_KINDS[i] == typeKind) {
                        checked = i;
                    }
                }
                Dialogs.choose(activity, "按类型筛选", TYPE_LABELS, checked, new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        typeKind = TYPE_KINDS[index];
                        updateChips();
                        rerun();
                    }
                });
            }
        });
        chipDate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Dialogs.choose(activity, "按日期筛选", DATE_LABELS, dateMode, new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        dateMode = index;
                        updateChips();
                        rerun();
                    }
                });
            }
        });
        chipSize.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Dialogs.choose(activity, "按大小筛选", SIZE_LABELS, sizeMode, new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        sizeMode = index;
                        updateChips();
                        rerun();
                    }
                });
            }
        });
        chipSort.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Dialogs.choose(activity, "结果排序", SORT_LABELS, sortMode, new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        sortMode = index;
                        updateChips();
                        rerun();
                    }
                });
            }
        });
    }

    private void rerun() {
        if (input.getText().length() == 0) {
            showHistory();
        } else {
            handler.removeCallbacks(pendingSearch);
            runSearch();
        }
    }

    private void updateChips() {
        for (int i = 0; i < modeChips.length; i++) {
            Ui.styleChip(modeChips[i], i == mode.ordinal());
        }
        // 芯片上回显当前值，而不是只写「类型」「日期」——系统状态要看得见
        // 「全部类型」是筛选的主入口，未筛时也走生效态的藕荷深底：它该看着像枚控件，
        // 而"筛没筛"由芯片上的字（全部类型 / 文件夹）直接说明，不靠底色深浅去区分；
        // 日期与大小两个未筛时保持白底，一排芯片才不会糊成一片
        setFilterChip(chipType, typeKind == null ? "全部类型" : typeKind.label, true);
        setFilterChip(chipDate, DATE_LABELS[dateMode], dateMode > 0);
        setFilterChip(chipSize, SIZE_LABELS[sizeMode], sizeMode > 0);
        setSortChip(SORT_LABELS[sortMode]);
    }

    /**
     * 筛选芯片一律走藕荷色，和「匹配」的玉青、「排序」的暖金分成三层语言。
     * 已生效用藕荷深底深藕字；未生效退回白底描边，让"筛过"与"没筛"分开。
     */
    private void setFilterChip(TextView chip, String value, boolean active) {
        chip.setText(value);
        if (active) {
            chip.setBackgroundResource(R.drawable.bg_chip_filter_on);
            chip.setTextColor(color(R.color.lilacDeep));
            tintDropdown(chip, color(R.color.lilac));
        } else {
            Ui.styleChip(chip, false);
            tintDropdown(chip, color(R.color.ink3));
        }
    }

    /** 排序恒有当前值，所以常带金底；描边与底色用金，字取深墨保证对比度 */
    private void setSortChip(String value) {
        chipSort.setText(value);
        chipSort.setBackground(Ui.roundRect(activity, color(R.color.goldSoft), 20,
                color(R.color.gold), 1));
        chipSort.setTextColor(color(R.color.ink));
        tintDropdown(chipSort, color(R.color.ink2));
    }

    private void showHint(String text) {
        resultList.setVisibility(View.GONE);
        resultGrid.setVisibility(View.GONE);
        historyScroll.setVisibility(View.GONE);
        hint.setText(text);
        hint.setVisibility(View.VISIBLE);
    }

    private int dp(float value) {
        return Ui.dp(activity, value);
    }

    private int color(int id) {
        return activity.getResources().getColor(id);
    }

    private static String count(int value) {
        return String.format(Locale.US, "%,d", value);
    }
}
