package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.RestorePlan;
import com.lrtwjhs.lanjuan.core.FolderSize;
import com.lrtwjhs.lanjuan.core.TypeRegistry;
import com.lrtwjhs.lanjuan.util.Format;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 回收站子级页面：挂在主页内容区（存储栏之下、底部导航之上），
 * 与分类页详情同一交互模型——不是全屏弹窗，是主界面里的第二空间。
 *
 * <p>结构：标题栏（返回 / 标题 / 列表宫格切换）→ 统计行 → 列表或宫格（无原位置置顶）→ 空态插画。
 * 单击行弹「放回原处 / 彻底删除」菜单，长按进多选，底部操作条三枚居中芯片：
 * 放回原处（玉青） / 彻底删除（朱砂） / 全选（藕荷）；放回与彻底删除都要过二次确认。
 *
 * <p>确认文案遵循两条铁律：彻底删除必说「无法恢复」；
 * 批量里含无原位置项时，必须写清无原位置项的去向（无原位置，放到所在存储根目录）。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class TrashPage {

    /** 页面退场时回调，主页据此刷新设置页的回收站概览计数 */
    public interface Host {
        void onHidden();
    }

    private final Activity activity;
    private final Host host;
    private final FrameLayout page;

    private final TextView statLine;
    /**
     * 列表模式改用 ListView：自带 View 复用，几百条也只建屏幕上那十来行。
     * 早先是 ScrollView + LinearLayout 手工 addView，行数一多首帧就卡、内存也居高不下。
     */
    private final ListView list;
    private final GridView grid;
    private final FrameLayout emptyView;
    private final LinearLayout selBar;
    private LinearLayout chipRow;
    /** 第三枚芯片：「全选 ↔ 取消全选」，文案与底色随状态变 */
    private TextView selectAllChip;
    private boolean allSelected;
    private BaseAdapter listAdapter;
    private BaseAdapter gridAdapter;
    /** 换类型/日期/排序后，等新清单落位再把列表滚回顶部 */
    private boolean resetScrollPending = false;
    private ImageButton btnViewToggle;
    /** 升降序按钮，放在宫格按钮左边；图标随 sortAsc 切换 */
    private ImageButton btnSortDir;
    /** 「X 项无原位置」独立一行，从计数行拆出来，只在存在孤儿时显示 */
    private LinearLayout orphanLine;
    private TextView orphanTag;
    /** 空态主副文案随「真空 / 筛选无结果」切换，故提成字段 */
    private TextView emptyMain;
    private TextView emptySub;
    private TextView selCount;
    private boolean gridMode = false;

    private final List<Trash.Item> items = new ArrayList<>();
    private final List<Trash.Orphan> orphans = new ArrayList<>();
    /** 选中项的键：回收站内实际文件名（记录与孤儿不会重名，单字段够用） */
    private final Set<String> selection = new HashSet<>();
    private boolean selecting = false;
    private boolean visible = false;
    /** 宫格尺寸：回收站固定 4 列，底板与图标跟着列宽走，与文件页同一套算法 */
    private final Ui.GridMetrics gridMetrics;

    // ---------------- 筛选与排序（只作用于已登记条目，孤儿恒在列） ----------------

    /** 类型筛选：null = 全部类型 */
    private FileKind typeFilter;
    /** 日期筛选：0 全部 / 1 今天 / 2 近 7 天 / 3 近 30 天，按删除时间算 */
    private int dateFilter;
    /** 排序字段：0 删除时间 / 1 名称 / 2 类型 */
    private int sortField;
    /** 升降序：删除时间默认降序（新删的在前），名称与类型默认升序 */
    private boolean sortAsc;
    private static final String[] SORT_LABELS = {"按删除时间", "按名称", "按类型"};
    private static final String[] DATE_LABELS = {"全部日期", "今天", "近 7 天", "近 30 天"};
    private static final String[] TYPE_LABELS = {"全部类型", "图片", "视频", "音频", "文档",
            "压缩包", "安装包", "代码", "其他"};
    private static final FileKind[] TYPE_KINDS = {
            null, FileKind.IMAGE, FileKind.VIDEO, FileKind.AUDIO, FileKind.DOCUMENT,
            FileKind.ARCHIVE, FileKind.APK, FileKind.CODE, FileKind.OTHER};

    private TextView chipType;
    private TextView chipDate;
    private TextView chipSort;

    /** 筛选排序后的条目，列表与宫格都读这一份；孤儿不进这里，始终置顶全量显示 */
    private final List<Trash.Item> shown = new ArrayList<>();

    public TrashPage(Activity activity, FrameLayout contentHost, Host host) {
        this.activity = activity;
        this.host = host;
        this.gridMetrics = Ui.gridMetrics(activity, 4);

        page = new FrameLayout(activity);
        page.setBackgroundColor(color(R.color.paper));
        page.setVisibility(View.GONE);
        contentHost.addView(page, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        page.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        column.addView(buildHeader());
        column.addView(buildChips());
        statLine = new TextView(activity);
        statLine.setTextSize(11);
        statLine.setTextColor(color(R.color.ink3));
        statLine.setLetterSpacing(0.04f);
        statLine.setPadding(dp(20), dp(2), dp(20), dp(4));
        column.addView(statLine);

        orphanLine = buildOrphanLine();
        column.addView(orphanLine);

        FrameLayout body = new FrameLayout(activity);
        list = new ListView(activity);
        list.setBackgroundColor(color(R.color.paper));
        // 与原先手搓行一致：行间不画分隔线，靠行内 9dp 上下内边距分开
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setVerticalScrollBarEnabled(false);
        // 行自己带涟漪底；ListView 默认的选中高亮会盖掉那层配色
        list.setSelector(android.R.color.transparent);
        list.setClipToPadding(false);
        listAdapter = buildListAdapter();
        list.setAdapter(listAdapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (selecting) {
                    toggle(keyAt(position));
                    return;
                }
                if (position < orphans.size()) {
                    showOrphanMenu(orphans.get(position));
                } else {
                    showItemMenu(shown.get(position - orphans.size()));
                }
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            @Override
            public boolean onItemLongClick(AdapterView<?> parent, View view, int position, long id) {
                enterSelection(keyAt(position));
                return true;
            }
        });
        body.addView(list, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        grid = new GridView(activity);
        grid.setNumColumns(4);
        grid.setHorizontalSpacing(dp(6));
        grid.setVerticalSpacing(dp(2));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        grid.setPadding(dp(14), dp(4), dp(14), dp(8));
        grid.setClipToPadding(false);
        grid.setVerticalScrollBarEnabled(false);
        grid.setBackgroundColor(color(R.color.paper));
        grid.setSelector(android.R.color.transparent);
        gridAdapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return orphans.size() + shown.size();
            }

            @Override
            public Object getItem(int position) {
                return position;
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                if (position < orphans.size()) {
                    return gridCell(orphans.get(position), null);
                }
                return gridCell(null, shown.get(position - orphans.size()));
            }
        };
        grid.setAdapter(gridAdapter);
        body.addView(grid, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        emptyView = buildEmptyView();
        body.addView(emptyView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        column.addView(body, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        selBar = buildSelBar();
        page.addView(selBar, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
    }

    // ---------------- 头部 ----------------

    private LinearLayout buildHeader() {
        LinearLayout header = new LinearLayout(activity);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(12), dp(6), dp(14), dp(6));

        // 与分类页详情同一枚返回钮：44dp 触控热区 / 26dp 视觉圆底
        ImageButton back = new ImageButton(activity);
        back.setImageResource(R.drawable.ic_back);
        back.setScaleType(ImageView.ScaleType.FIT_CENTER);
        back.setPadding(dp(14), dp(14), dp(14), dp(14));
        back.setContentDescription("返回");
        back.setColorFilter(color(R.color.jade));
        back.setBackgroundResource(R.drawable.bg_back_btn);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                handleBack();
            }
        });
        header.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));

        TextView title = new TextView(activity);
        title.setText("回收站");
        title.setTextSize(15);
        title.setTextColor(color(R.color.ink));
        header.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        // 升降序：与文件页 pathRow 最左那枚同一个图标语义，紧挨宫格左侧
        btnSortDir = new ImageButton(activity);
        btnSortDir.setImageResource(R.drawable.ic_sort_asc);
        btnSortDir.setScaleType(ImageView.ScaleType.FIT_CENTER);
        btnSortDir.setPadding(dp(9), dp(9), dp(9), dp(9));
        btnSortDir.setContentDescription("切换升降序");
        btnSortDir.setColorFilter(color(R.color.ink2));
        Dialogs.pressable(btnSortDir, activity);
        btnSortDir.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sortAsc = !sortAsc;
                refreshSortDirIcon();
                resetScrollPending = true;
                rebuildShown();
            }
        });
        header.addView(btnSortDir, new LinearLayout.LayoutParams(dp(40), dp(40)));

        // 列表 / 宫格切换：与文件页同一个图标语义，点按在两态之间来回
        btnViewToggle = new ImageButton(activity);
        btnViewToggle.setImageResource(R.drawable.ic_grid);
        btnViewToggle.setScaleType(ImageView.ScaleType.FIT_CENTER);
        btnViewToggle.setPadding(dp(9), dp(9), dp(9), dp(9));
        btnViewToggle.setContentDescription("切换列表或宫格");
        btnViewToggle.setColorFilter(color(R.color.ink2));
        Dialogs.pressable(btnViewToggle, activity);
        btnViewToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleView();
            }
        });
        header.addView(btnViewToggle, new LinearLayout.LayoutParams(dp(40), dp(40)));
        return header;
    }

    // ---------------- 筛选芯片 ----------------

    /** 类型 / 日期 / 排序三枚芯片，与文件页筛选条同一外观；数量少，不做成可横滑也行，留着防窄屏 */
    private View buildChips() {
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), 0, dp(14), dp(4));

        chipType = filterChip("全部类型", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Dialogs.choose(activity, "类型筛选", TYPE_LABELS, typeIndex(), new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        typeFilter = TYPE_KINDS[index];
                        resetScrollPending = true;
                        rebuildShown();
                    }
                });
            }
        });
        row.addView(chipType);

        chipDate = filterChip("全部日期", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Dialogs.choose(activity, "删除时间", DATE_LABELS, dateFilter, new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        dateFilter = index;
                        resetScrollPending = true;
                        rebuildShown();
                    }
                });
            }
        });
        row.addView(chipDate);

        chipSort = filterChip("按删除时间", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Dialogs.choose(activity, "排序方式", SORT_LABELS, sortField, new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        sortField = index;
                        // 删除时间惯用倒序（新删的在前），名称与类型惯用正序
                        sortAsc = index != 0;
                        resetScrollPending = true;
                        rebuildShown();
                    }
                });
            }
        });
        row.addView(chipSort);

        scroll.addView(row);
        return scroll;
    }

    private TextView filterChip(String text, View.OnClickListener listener) {
        TextView chip = new TextView(activity);
        chip.setText(text);
        chip.setTextSize(11.5f);
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setPadding(dp(12), dp(6), dp(12), dp(6));
        chip.setOnClickListener(listener);
        Ui.styleChip(chip, false);
        Dialogs.pressable(chip, activity);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.rightMargin = dp(8);
        chip.setLayoutParams(lp);
        return chip;
    }

    private int typeIndex() {
        for (int i = 0; i < TYPE_KINDS.length; i++) {
            if (TYPE_KINDS[i] == typeFilter) {
                return i;
            }
        }
        return 0;
    }

    /** 「X 项无原位置」独立一行：决定放回落点，比混在计数行里更该被看见 */
    private LinearLayout buildOrphanLine() {
        LinearLayout line = new LinearLayout(activity);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(dp(20), 0, dp(20), dp(4));
        line.setVisibility(View.GONE);

        orphanTag = new TextView(activity);
        orphanTag.setTextSize(10);
        orphanTag.setTextColor(color(R.color.vermilion));
        orphanTag.setBackgroundResource(R.drawable.bg_tag_orphan);
        orphanTag.setPadding(dp(7), dp(1), dp(7), dp(1));
        line.addView(orphanTag);

        TextView note = new TextView(activity);
        note.setText("放回将落到存储根目录");
        note.setTextSize(10);
        note.setTextColor(color(R.color.ink3));
        LinearLayout.LayoutParams noteLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        noteLp.leftMargin = dp(7);
        line.addView(note, noteLp);
        return line;
    }

    private void refreshSortDirIcon() {
        if (btnSortDir != null) {
            btnSortDir.setImageResource(sortAsc ? R.drawable.ic_sort_asc : R.drawable.ic_sort_desc);
        }
    }

    /**
     * 按当前筛选与排序重建 {@link #shown}。
     *
     * <p>孤儿不参与筛选：它们没有删除时间（也就无法按日期判断），而且藏起来才是最糟的
     * 结果——用户看不见就永远清不掉，所以始终置顶全量显示。
     */
    private void rebuildShown() {
        shown.clear();
        long since = 0L;
        if (dateFilter == 1) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.set(java.util.Calendar.HOUR_OF_DAY, 0);
            c.set(java.util.Calendar.MINUTE, 0);
            c.set(java.util.Calendar.SECOND, 0);
            c.set(java.util.Calendar.MILLISECOND, 0);
            since = c.getTimeInMillis();
        } else if (dateFilter == 2) {
            since = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000;
        } else if (dateFilter == 3) {
            since = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000;
        }
        for (Trash.Item item : items) {
            if (typeFilter != null && kindOf(item) != typeFilter) {
                continue;
            }
            if (since > 0 && item.deletedAt < since) {
                continue;
            }
            shown.add(item);
        }
        java.util.Collections.sort(shown, itemOrder());

        if (chipType != null) {
            chipType.setText(TYPE_LABELS[typeIndex()]);
            Ui.styleChip(chipType, typeFilter != null);
        }
        if (chipDate != null) {
            chipDate.setText(DATE_LABELS[dateFilter]);
            Ui.styleChip(chipDate, dateFilter != 0);
        }
        if (chipSort != null) {
            chipSort.setText(SORT_LABELS[sortField]);
            Ui.styleChip(chipSort, sortField != 0);
        }
        refreshSortDirIcon();
        updateStatLine();
        if (listAdapter != null) {
            listAdapter.notifyDataSetChanged();
        }
        if (gridAdapter != null) {
            gridAdapter.notifyDataSetChanged();
        }
        if (resetScrollPending) {
            resetScrollPending = false;
            list.setSelectionFromTop(0, 0);
            grid.setSelectionFromTop(0, 0);
        }
        updateContentVisibility();
        updateSelectionBar();
    }

    private java.util.Comparator<Trash.Item> itemOrder() {
        return new java.util.Comparator<Trash.Item>() {
            @Override
            public int compare(Trash.Item a, Trash.Item b) {
                int r;
                if (sortField == 1) {
                    r = nameOf(a).compareToIgnoreCase(nameOf(b));
                } else if (sortField == 2) {
                    r = kindOf(a).label.compareTo(kindOf(b).label);
                } else {
                    r = Long.compare(a.deletedAt, b.deletedAt);
                }
                return sortAsc ? r : -r;
            }
        };
    }

    private static String nameOf(Trash.Item item) {
        return fileName(item.originalPath == null ? item.trashName : item.originalPath);
    }

    private static FileKind kindOf(Trash.Item item) {
        return TypeRegistry.kindOfExtension(extensionOf(
                item.originalPath == null ? "" : item.originalPath));
    }

    private void updateStatLine() {
        int total = items.size();
        int visible = shown.size();
        if (total == 0 && orphans.isEmpty()) {
            statLine.setVisibility(View.GONE);
        } else {
            statLine.setVisibility(View.VISIBLE);
            statLine.setText(visible == total
                    ? total + " 项 · 保留 60 天"
                    : "筛选后 " + visible + " 项 / 共 " + total + " 项 · 保留 60 天");
        }
        if (orphanLine != null) {
            if (orphans.isEmpty()) {
                orphanLine.setVisibility(View.GONE);
            } else {
                orphanLine.setVisibility(View.VISIBLE);
                orphanTag.setText(orphans.size() + " 项无原位置");
            }
        }
    }

    /**
     * 空态：图标 + 主文案 + 两行说明，整块垂直居中。
     *
     * <p>宽度必须撑满、文字必须居中——容器若用 WRAP_CONTENT，宽度会被最宽子项
     * （图标 76dp 或某行文字的理论宽度）贴死，中文在「测量宽 = 文字宽」的临界点上
     * 会因按字取整而多换一行，而高度是按测量时的行数定的，多出的行就被整行裁掉，
     * 出现过「回收站是」而丢了「空的」、说明文案第三行整行不见的故障。
     */
    private FrameLayout buildEmptyView() {
        FrameLayout host = new FrameLayout(activity);

        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);

        ImageView icon = new ImageView(activity);
        icon.setImageResource(R.drawable.ic_trash);
        icon.setPadding(dp(18), dp(18), dp(18), dp(18));
        Ui.tint(icon, color(R.color.ink3));
        box.addView(icon, new LinearLayout.LayoutParams(dp(76), dp(76)));

        TextView main = new TextView(activity);
        main.setText("回收站是空的");
        main.setTextSize(15);
        main.setTextColor(color(R.color.ink2));
        main.setLetterSpacing(0.2f);
        main.setGravity(Gravity.CENTER);
        main.setSingleLine(true);
        main.setPadding(0, dp(6), 0, 0);
        emptyMain = main;
        box.addView(main, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView sub = new TextView(activity);
        sub.setText("删除的文件会先来到这里\n保留 60 天，可随时放回");
        sub.setTextSize(12);
        sub.setTextColor(color(R.color.ink3));
        sub.setGravity(Gravity.CENTER);
        sub.setLineSpacing(dp(5), 1f);
        sub.setPadding(0, dp(10), 0, 0);
        emptySub = sub;
        box.addView(sub, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        host.addView(box, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER));
        return host;
    }

    // ---------------- 底部多选操作条 ----------------

    private LinearLayout buildSelBar() {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(color(R.color.card));
        bar.setVisibility(View.GONE);
        bar.addView(divider());

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(dp(16), dp(8), dp(16), 0);
        selCount = new TextView(activity);
        selCount.setTextSize(13);
        selCount.setTextColor(color(R.color.ink));
        head.addView(selCount, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView cancel = new TextView(activity);
        cancel.setText("返回");
        cancel.setTextSize(12);
        cancel.setTextColor(color(R.color.jade));
        cancel.setPadding(dp(10), dp(5), dp(10), dp(5));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exitSelection();
            }
        });
        head.addView(cancel);
        bar.addView(head);

        // 三枚芯片整组居中：三枚不同色块（放回玉青 / 删除朱砂 / 全选藕荷），摆中间最稳
        chipRow = new LinearLayout(activity);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setGravity(Gravity.CENTER);
        chipRow.setPadding(dp(12), dp(2), dp(12), dp(10));
        chipRow.addView(actionChip("放回原处", color(R.color.jadeSoft), color(R.color.jade),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmBatch(false);
                    }
                }));
        chipRow.addView(actionChip("彻底删除", color(R.color.vermilionSoft), color(R.color.vermilion),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        confirmBatch(true);
                    }
                }), marginParams());
        selectAllChip = actionChip("全选", color(R.color.lilacSoft), color(R.color.lilacDeep),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        toggleSelectAll();
                    }
                });
        chipRow.addView(selectAllChip, marginParams());
        bar.addView(chipRow);
        return bar;
    }

    private LinearLayout.LayoutParams marginParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMarginStart(dp(6));
        return params;
    }

    private TextView actionChip(String label, int bg, int fg, View.OnClickListener click) {
        TextView chip = new TextView(activity);
        chip.setText(label);
        chip.setTextSize(12);
        chip.setSingleLine(true);
        chip.setGravity(Gravity.CENTER);
        chip.setMinWidth(dp(84));
        chip.setPadding(dp(12), dp(6), dp(12), dp(6));
        chip.setBackground(Ui.roundRect(activity, bg, 10, 0, 0));
        chip.setTextColor(fg);
        chip.setOnClickListener(click);
        return chip;
    }

    // ---------------- 显隐与返回 ----------------

    public void show() {
        visible = true;
        exitSelection();
        reload();
        page.setVisibility(View.VISIBLE);
        Ui.riseIn(page, 6);
    }

    public void hide() {
        if (!visible) {
            return;
        }
        visible = false;
        exitSelection();
        page.setVisibility(View.GONE);
        if (host != null) {
            host.onHidden();
        }
    }

    public boolean isVisible() {
        return visible;
    }

    /** 返回键/返回按钮：多选时先退选，否则退页；吃掉事件返回 true */
    public boolean handleBack() {
        if (!visible) {
            return false;
        }
        if (selecting) {
            exitSelection();
            return true;
        }
        hide();
        return true;
    }

    // ---------------- 视图切换 ----------------

    /**
     * 列表 ↔ 宫格：只换图标与内容。
     * 切换结果当场就看得见，不再弹提示条——重复报一遍反而打断视线。
     */
    private void toggleView() {
        gridMode = !gridMode;
        if (btnViewToggle != null) {
            btnViewToggle.setImageResource(gridMode ? R.drawable.ic_list : R.drawable.ic_grid);
        }
        updateContentVisibility();
        Ui.riseIn(gridMode ? grid : list, 6);
    }

    private void updateContentVisibility() {
        boolean noData = items.isEmpty() && orphans.isEmpty();
        // 筛选把已登记的条目全挡住了、又没有孤儿可显示：给「没有符合条件的项」，
        // 不能沿用「回收站是空的」——那会让用户以为东西已经没了
        boolean noMatch = !noData && shown.isEmpty() && orphans.isEmpty();
        if (noData || noMatch) {
            if (emptyMain != null) {
                emptyMain.setText(noData ? "回收站是空的" : "没有符合条件的项");
            }
            if (emptySub != null) {
                emptySub.setText(noData ? "删除的文件会先来到这里\n保留 60 天，可随时放回"
                        : "试试放宽类型或删除时间筛选");
            }
            emptyView.setVisibility(View.VISIBLE);
            list.setVisibility(View.GONE);
            grid.setVisibility(View.GONE);
            return;
        }
        emptyView.setVisibility(View.GONE);
        list.setVisibility(gridMode ? View.GONE : View.VISIBLE);
        grid.setVisibility(gridMode ? View.VISIBLE : View.GONE);
    }

    // ---------------- 数据与列表 ----------------

    /** 重读回收站记录与实体（回到前台时由 MainActivity 调用，不退出多选） */
    public void reload() {
        // 先摘掉「记录在、文件不在」的幽灵记录（外部清理工具删了 .lanjuan_trash 里的文件）：
        // 不摘的话面板数字永远虚高，行点进去是空壳。卷未就绪与正在彻底删除的项由内部保留
        Trash.pruneGhosts(activity);
        items.clear();
        items.addAll(Trash.items(activity));
        orphans.clear();
        orphans.addAll(Trash.orphans(activity));

        // 批量放回/彻底删除之后，选中集里会留下已不存在的键：
        // 不清掉的话「已选 N 项」会虚高，全选芯片也会误判
        pruneSelection();
        if (selecting && selection.isEmpty()) {
            selecting = false;
        }
        rebuildShown();
    }

    /**
     * 列表适配器：无原位置项在前、已登记项在后，与宫格同一取序。
     *
     * <p>行 View 由 ListView 复用：只建屏幕上那十来行，滚动时回收重绑。
     * 两类行分开复用（{@link #getViewTypeCount()} = 2），免得朱红小签串到下一行。
     */
    private BaseAdapter buildListAdapter() {
        return new BaseAdapter() {
            @Override
            public int getCount() {
                return orphans.size() + shown.size();
            }

            @Override
            public Object getItem(int position) {
                return keyAt(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public int getViewTypeCount() {
                return 2;
            }

            @Override
            public int getItemViewType(int position) {
                return position < orphans.size() ? 0 : 1;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                LinearLayout row = convertView instanceof LinearLayout
                        ? (LinearLayout) convertView : rowShell();
                RowHolder holder = (RowHolder) row.getTag();
                if (position < orphans.size()) {
                    Trash.Orphan orphan = orphans.get(position);
                    bindRow(row, holder, orphan.trashName, extensionOf(orphan.originalName),
                            orphan.isDirectory(), orphan.originalName,
                            "恢复将放到 " + orphan.rootLabel + " 根目录", true);
                } else {
                    Trash.Item item = shown.get(position - orphans.size());
                    String path = item.originalPath == null ? "" : item.originalPath;
                    bindRow(row, holder, item.trashName, extensionOf(path),
                            item.isDirectory(activity), fileName(path),
                            "原位置 " + parentPath(path) + " · 剩 " + item.daysLeft() + " 天", false);
                }
                return row;
            }
        };
    }

    /** 位置 → 选择键（与宫格、选中集同一套键：回收站内实际文件名） */
    private String keyAt(int position) {
        return position < orphans.size() ? orphans.get(position).trashName
                : shown.get(position - orphans.size()).trashName;
    }

    /** 列表行各槽位，随 convertView 缓存；绑定时只改内容，不重建 View */
    private static final class RowHolder {
        FrameLayout host;
        TextView badge;
        ImageView folder;
        TextView name;
        TextView meta;
        TextView tag;
        ImageView check;
    }

    /**
     * 行骨架：徽标位（文字徽标 / 线稿文件夹二选一）、名称与副行、行末小签位、对勾。
     * 尺寸与边距逐项对齐原先手搓的行，换容器不改视觉。
     */
    private LinearLayout rowShell() {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), dp(9), dp(20), dp(9));

        RowHolder h = new RowHolder();

        FrameLayout badgeHost = new FrameLayout(activity);
        h.host = badgeHost;
        h.badge = new TextView(activity);
        h.badge.setTextSize(11);
        h.badge.setGravity(Gravity.CENTER);
        badgeHost.addView(h.badge, new FrameLayout.LayoutParams(dp(40), dp(40)));
        h.folder = new ImageView(activity);
        h.folder.setImageResource(R.drawable.ic_folder);
        Ui.tint(h.folder, TypeRegistry.colorOf(FileKind.FOLDER));
        h.folder.setPadding(dp(8), dp(8), dp(8), dp(8));
        h.folder.setVisibility(View.GONE);
        badgeHost.addView(h.folder, new FrameLayout.LayoutParams(dp(40), dp(40)));
        row.addView(badgeHost, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        h.name = new TextView(activity);
        h.name.setTextSize(14);
        h.name.setTextColor(color(R.color.ink));
        h.name.setSingleLine(true);
        h.name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        text.addView(h.name);
        h.meta = new TextView(activity);
        h.meta.setTextSize(11);
        h.meta.setTextColor(color(R.color.ink3));
        h.meta.setSingleLine(true);
        h.meta.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        h.meta.setPadding(0, dp(2), 0, 0);
        text.addView(h.meta);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        textParams.setMarginStart(dp(11));
        row.addView(text, textParams);

        h.tag = new TextView(activity);
        h.tag.setText("无原位置");
        h.tag.setTextSize(9.5f);
        h.tag.setTextColor(color(R.color.vermilion));
        h.tag.setBackgroundResource(R.drawable.bg_tag_orphan);
        h.tag.setPadding(dp(5), dp(1), dp(5), dp(1));
        LinearLayout.LayoutParams tagParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        tagParams.gravity = Gravity.CENTER_VERTICAL;
        tagParams.setMarginStart(dp(8));
        tagParams.setMarginEnd(dp(8));
        h.tag.setVisibility(View.GONE);
        row.addView(h.tag, tagParams);

        h.check = new ImageView(activity);
        h.check.setImageResource(R.drawable.ic_check);
        h.check.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        h.check.setBackgroundResource(R.drawable.bg_check_circle);
        h.check.setPadding(dp(4), dp(4), dp(4), dp(4));
        h.check.setVisibility(View.GONE);
        row.addView(h.check, new LinearLayout.LayoutParams(dp(18), dp(18)));

        row.setTag(h);
        Dialogs.pressable(row, activity);
        return row;
    }

    /**
     * 把一条回收站数据绑到骨架行上：徽标二选一、两行文字、小签有无、选中底色与对勾。
     * 全部槽位都显式赋值——复用行不能留下上一条的痕迹。
     */
    private void bindRow(LinearLayout row, RowHolder h, String key, String ext, boolean directory,
                         String name, String meta, boolean orphanTag) {
        if (directory) {
            h.badge.setVisibility(View.GONE);
            h.folder.setVisibility(View.VISIBLE);
        } else {
            h.folder.setVisibility(View.GONE);
            h.badge.setVisibility(View.VISIBLE);
            FileKind kind = TypeRegistry.kindOfExtension(ext);
            h.badge.setText(shortExt(ext));
            h.badge.setTextColor(kind == FileKind.OTHER ? color(R.color.ink3)
                    : TypeRegistry.colorOf(kind));
        }
        // 图标底色与文件页同源：类型色 10% 淡染
        FileKind tileKind = directory ? FileKind.FOLDER : TypeRegistry.kindOfExtension(ext);
        h.host.setBackground(Ui.roundRect(activity,
                Ui.blend(TypeRegistry.colorOf(tileKind), color(R.color.paper), 0.90f), 10, 0, 0));
        h.name.setText(name);
        h.meta.setText(meta);
        h.tag.setVisibility(orphanTag ? View.VISIBLE : View.GONE);

        boolean on = selecting && selection.contains(key);
        if (on) {
            row.setBackgroundColor(color(R.color.jadeSoft));
        } else {
            Dialogs.pressable(row, activity);
        }
        h.check.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    // ---------------- 宫格 ----------------

    /** 宫格单元：56dp 徽标（目录给线稿文件夹）+ 名称（居中、超长换行）+ 可选小签 + 副行，全部居中 */
    private View gridCell(final Trash.Orphan orphan, final Trash.Item item) {
        final boolean isOrphan = orphan != null;
        final String name = isOrphan ? orphan.originalName : fileName(item.originalPath);
        final String key = isOrphan ? orphan.trashName : item.trashName;
        final String ext = isOrphan ? extensionOf(orphan.originalName)
                : extensionOf(item.originalPath);
        final boolean directory = isOrphan ? orphan.isDirectory() : item.isDirectory(activity);

        LinearLayout cell = new LinearLayout(activity);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(2), dp(8), dp(2), dp(8));

        FrameLayout iconHost = new FrameLayout(activity);
        FileKind kind = directory ? FileKind.FOLDER : TypeRegistry.kindOfExtension(ext);
        iconHost.setBackground(Ui.roundRect(activity,
                Ui.blend(TypeRegistry.colorOf(kind), color(R.color.paper), 0.90f),
                gridMetrics.radius, 0, 0));
        if (directory) {
            ImageView folder = new ImageView(activity);
            folder.setImageResource(R.drawable.ic_folder);
            Ui.tint(folder, TypeRegistry.colorOf(FileKind.FOLDER));
            folder.setPadding(dp(gridMetrics.iconPad), dp(gridMetrics.iconPad),
                    dp(gridMetrics.iconPad), dp(gridMetrics.iconPad));
            iconHost.addView(folder, new FrameLayout.LayoutParams(dp(gridMetrics.tile), dp(gridMetrics.tile)));
        } else {
            final TextView badge = new TextView(activity);
            badge.setText(shortExt(ext));
            badge.setTextSize(gridMetrics.badgeSp);
            badge.setGravity(Gravity.CENTER);
            badge.setTextColor(kind == FileKind.OTHER ? color(R.color.ink3)
                    : TypeRegistry.colorOf(kind));
            iconHost.addView(badge, new FrameLayout.LayoutParams(dp(gridMetrics.tile), dp(gridMetrics.tile)));

            // 图片走缩略图（同文件页 ThumbCache），非图片保留文字徽标
            if (kind == FileKind.IMAGE) {
                File real = isOrphan ? orphan.file : item.trashFile(activity);
                if (real != null && real.isFile()) {
                    final ImageView thumb = new ImageView(activity);
                    thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    thumb.setBackgroundResource(R.drawable.bg_icon_tile);
                    thumb.setClipToOutline(true);
                    thumb.setVisibility(View.GONE);
                    iconHost.addView(thumb, new FrameLayout.LayoutParams(dp(gridMetrics.tile), dp(gridMetrics.tile)));
                    final String path = real.getAbsolutePath();
                    final long mod = real.lastModified();
                    Bitmap cached = ThumbCache.peek(path, mod);
                    if (cached != null) {
                        thumb.setImageBitmap(cached);
                        thumb.setVisibility(View.VISIBLE);
                        badge.setVisibility(View.GONE);
                    } else {
                        ThumbCache.request(path, mod, dp(gridMetrics.tile), new ThumbCache.Callback() {
                            @Override
                            public void onThumb(String p, Bitmap bmp) {
                                if (bmp != null && p.equals(path)) {
                                    thumb.setImageBitmap(bmp);
                                    thumb.setVisibility(View.VISIBLE);
                                    badge.setVisibility(View.GONE);
                                }
                            }
                        });
                    }
                }
            }
        }
        cell.addView(iconHost, new LinearLayout.LayoutParams(dp(gridMetrics.tile), dp(gridMetrics.tile)));

        TextView nameView = new TextView(activity);
        nameView.setText(name);
        nameView.setTextSize(gridMetrics.nameSp);
        nameView.setTextColor(color(R.color.ink));
        nameView.setGravity(Gravity.CENTER);
        nameView.setMaxLines(2);
        nameView.setMinHeight(dp(gridMetrics.nameBox));
        nameView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        nameParams.topMargin = dp(5);
        cell.addView(nameView, nameParams);

        if (isOrphan) {
            TextView tag = new TextView(activity);
            tag.setText("无原位置");
            tag.setTextSize(9.5f);
            tag.setTextColor(color(R.color.vermilion));
            tag.setBackgroundResource(R.drawable.bg_tag_orphan);
            tag.setPadding(dp(5), dp(1), dp(5), dp(1));
            LinearLayout.LayoutParams tagParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            tagParams.topMargin = dp(3);
            cell.addView(tag, tagParams);
        }

        TextView meta = new TextView(activity);
        meta.setText(isOrphan ? "放 " + orphan.rootLabel + " 根目录" : "剩 " + item.daysLeft() + " 天");
        meta.setTextSize(10);
        meta.setTextColor(color(R.color.ink3));
        meta.setGravity(Gravity.CENTER);
        meta.setSingleLine(true);
        meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = dp(2);
        cell.addView(meta, metaParams);

        if (selecting && selection.contains(key)) {
            cell.setBackgroundColor(color(R.color.jadeSoft));
        } else {
            Dialogs.pressable(cell, activity);
        }

        cell.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selecting) {
                    toggle(key);
                    return;
                }
                if (isOrphan) {
                    showOrphanMenu(orphan);
                } else {
                    showItemMenu(item);
                }
            }
        });
        cell.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                enterSelection(key);
                return true;
            }
        });
        return cell;
    }

    // ---------------- 单条操作 ----------------

    private void showItemMenu(final Trash.Item item) {
        final String name = fileName(item.originalPath);
        final File file = item.trashFile(activity);
        Dialogs.ItemCard card = Dialogs.actionCard(activity, name,
                itemSubtitle("原位置 " + parentPath(item.originalPath), item.daysLeft()),
                itemRows(name, file, item.deletedAt),
                new String[]{"放回原处", "彻底删除"},
                new int[]{R.drawable.ic_restore, R.drawable.ic_trash}, 1,
                new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        if (index == 0) {
                            confirmRestoreOne(item, null);
                        } else {
                            confirmDeleteOne(item, null);
                        }
                    }
                });
        fillFolderSize(card, file);
    }

    private void showOrphanMenu(final Trash.Orphan orphan) {
        Dialogs.ItemCard card = Dialogs.actionCard(activity, orphan.originalName,
                itemSubtitle("无原位置 · 将放到「" + orphan.rootLabel + "」根目录", -1),
                itemRows(orphan.originalName, orphan.file, 0),
                new String[]{"放回原处", "彻底删除"},
                new int[]{R.drawable.ic_restore, R.drawable.ic_trash}, 1,
                new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        if (index == 0) {
                            confirmRestoreOne(null, orphan);
                        } else {
                            confirmDeleteOne(null, orphan);
                        }
                    }
                });
        fillFolderSize(card, orphan.file);
    }

    /**
     * 单条卡的副标题：首行「原位置 …」，第二行「剩 N 天」独占——路径再长也挤不掉它。
     *
     * <p>斜杠后补零宽空格，让 TextView 只在路径分隔处折行，不把英文单词或路径段切成两半；
     * 数字 N 着朱砂，扫一眼就知道还剩几天。daysLeft 传负数表示没有保留期（回收站孤儿）。
     */
    private CharSequence itemSubtitle(String origin, long daysLeft) {
        String days = daysLeft < 0 ? null : String.valueOf(daysLeft);
        String text = breakable(origin) + (days == null ? "" : "\n剩 " + days + " 天");
        SpannableString span = new SpannableString(text);
        if (days != null) {
            int start = text.length() - days.length() - 2;
            span.setSpan(new ForegroundColorSpan(color(R.color.vermilion)), start,
                    start + days.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return span;
    }

    /** 路径的「/」后补零宽空格：只在这里折行，不切英文词 */
    private static String breakable(String text) {
        return text.replace("/", "/\u200B");
    }

    /** 单条卡的字段：类型 / 大小 / 删除时间；文件夹的大小走两段式，先占位 */
    private String[][] itemRows(String name, File file, long deletedAt) {
        String type;
        String size;
        if (file == null) {
            type = FolderSizeFill.UNREADABLE;
            size = "—";
        } else if (file.isDirectory()) {
            type = "文件夹";
            size = FolderSizeFill.PENDING;
        } else {
            String ext = TypeRegistry.extensionOf(name);
            FileKind kind = TypeRegistry.kindOfExtension(ext);
            type = kind.label + (ext.isEmpty() ? "" : "（" + ext.toUpperCase(Locale.US) + "）");
            size = Format.size(file.length());
        }
        String time = deletedAt > 0 ? Format.fullTime(deletedAt) : "—";
        return new String[][]{{"类型", type}, {"大小", size}, {"删除时间", time}};
    }

    /** 文件夹的体积：两段式，算完回填「大小」那一行 */
    private void fillFolderSize(Dialogs.ItemCard card, File file) {
        if (file == null || !file.isDirectory()) {
            return;
        }
        final TextView sizeView = card.value(1);
        if (sizeView == null) {
            return;
        }
        FolderSizeFill.fill(activity, file, new FolderSizeFill.Alive() {
            @Override
            public boolean isOpen() {
                return card.isOpen();
            }
        }, new FolderSizeFill.Sink() {
            @Override
            public void apply(FolderSize.Result result) {
                sizeView.setText(result.readable
                        ? Format.size(result.bytes) : FolderSizeFill.UNREADABLE);
            }
        });
    }

    /** 单条放回的二次确认；无原位置项没有原位置，必须把真实落点说清 */
    private void confirmRestoreOne(final Trash.Item item, final Trash.Orphan orphan) {
        // 用户定案（2026-10-30）：单条与多选用同一张放回确认卡
        List<RestorePrompt.Row> rows = new ArrayList<>();
        rows.add(restoreRow(item, orphan));
        RestorePrompt.show(activity, rows, new RestorePrompt.Callback() {
            @Override
            public void onDone(boolean skipped) {
                // 单条要么全放要么取消，不存在跳过
                if (item != null) {
                    Trash.restore(activity, item, reloadDone());
                } else {
                    Trash.restoreOrphan(activity, orphan, reloadDone());
                }
            }
        });
    }

    /** 名单一行：按 RestorePlan 互斥判定类别（孤儿 > 路径不可解析 > 目录缺失 > 重名） */
    private RestorePrompt.Row restoreRow(Trash.Item item, Trash.Orphan orphan) {
        if (orphan != null) {
            return new RestorePrompt.Row(orphan.originalName, orphan.file,
                    RestorePlan.classify(true, null), restoreSubLine(null, orphan));
        }
        File target = item.originalPath == null ? null : new File(item.originalPath);
        return new RestorePrompt.Row(fileName(item.originalPath), item.trashFile(activity),
                RestorePlan.classify(false, target), restoreSubLine(item, null));
    }

    /** 名单副行：原位置父目录；无原位置项给恢复落点 */
    private String restoreSubLine(Trash.Item item, Trash.Orphan orphan) {
        if (orphan != null) {
            return "恢复将放到 " + orphan.rootLabel + " 根目录";
        }
        if (item.originalPath == null) {
            return "恢复将放到所在存储根目录";
        }
        return "原位置 " + parentPath(item.originalPath);
    }

    private void confirmDeleteOne(final Trash.Item item, final Trash.Orphan orphan) {
        String name = item != null ? fileName(item.originalPath) : orphan.originalName;
        String text = item != null
                ? "将永久删除该文件，无法恢复。"
                : "该文件无原位置，将永久删除，无法恢复。";
        Dialogs.confirm(activity, "彻底删除「" + name + "」？", text, "删除", new Runnable() {
            @Override
            public void run() {
                if (item != null) {
                    Trash.deleteForever(activity, item, reloadDone());
                } else {
                    Trash.deleteOrphan(activity, orphan, reloadDone());
                }
            }
        });
    }

    private Trash.Done reloadDone() {
        return new Trash.Done() {
            @Override
            public void onDone() {
                reload();
                // 设置页概览的「N 项」要跟着变：面板关闭时 onHidden 只跑一次，
                // 那一刻后台恢复/删除可能还没落盘，所以操作完成后再通知一次刷新
                if (host != null) {
                    host.onHidden();
                }
            }
        };
    }

    // ---------------- 多选 ----------------

    private void enterSelection(String key) {
        selecting = true;
        selection.clear();
        selection.add(key);
        updateSelectionBar();
        refreshSelectionLooks();
    }

    private void toggle(String key) {
        if (!selection.remove(key)) {
            selection.add(key);
        }
        if (selection.isEmpty()) {
            exitSelection();
            return;
        }
        updateSelectionBar();
        refreshSelectionLooks();
    }

    private void exitSelection() {
        selecting = false;
        selection.clear();
        updateSelectionBar();
        refreshSelectionLooks();
    }

    /**
     * 「全选 / 取消全选」——同一枚芯片的两种状态。
     * 已全选时再点即清空并退出多选：留一条「已选 0 项」的操作条没有意义，
     * 与点「取消」等价，也是各家文件管理器的通行做法。
     */
    private void toggleSelectAll() {
        if (isAllSelected()) {
            exitSelection();
            return;
        }
        for (Trash.Item item : shown) {
            selection.add(item.trashName);
        }
        for (Trash.Orphan orphan : orphans) {
            selection.add(orphan.trashName);
        }
        updateSelectionBar();
        refreshSelectionLooks();
    }

    /** 逐项核对而不是比数量：记录可能已被外部清理，selection 里会留下不存在的键 */
    private boolean isAllSelected() {
        if (shown.isEmpty() && orphans.isEmpty()) {
            return false;
        }
        for (Trash.Item item : shown) {
            if (!selection.contains(item.trashName)) {
                return false;
            }
        }
        for (Trash.Orphan orphan : orphans) {
            if (!selection.contains(orphan.trashName)) {
                return false;
            }
        }
        return true;
    }

    /** 芯片跟着状态翻：全选时写「取消全选」并加深底色，取消后回落 */
    private void updateSelectAllChip() {
        if (selectAllChip == null) {
            return;
        }
        boolean all = isAllSelected();
        if (all == allSelected) {
            return;
        }
        allSelected = all;
        selectAllChip.setText(all ? "取消全选" : "全选");
        selectAllChip.setBackground(Ui.roundRect(activity,
                color(all ? R.color.lilacMid : R.color.lilacSoft), 10, 0, 0));
    }

    private void updateSelectionBar() {
        if (selecting) {
            selCount.setText("已选 " + selection.size() + " 项");
            selBar.setVisibility(View.VISIBLE);
        } else {
            selBar.setVisibility(View.GONE);
        }
        updateSelectAllChip();
        // 操作条浮在列表/宫格上，多选时给末尾留出不被遮住的空间。
        // 只在状态真变了才设 padding —— 每次点选都设一遍会让整个列表重新测量
        int listBottom = dp(selecting ? 108 : 0);
        if (list.getPaddingBottom() != listBottom) {
            list.setPadding(0, 0, 0, listBottom);
        }
        int gridBottom = dp(selecting ? 108 : 8);
        if (grid.getPaddingBottom() != gridBottom) {
            grid.setPadding(dp(14), dp(4), dp(14), gridBottom);
        }
    }

    /**
     * 选中态变了：只让适配器重绑**屏幕上可见的那几行**。
     * 早先这里逐个遍历 ScrollView 的全部子 View，行数上百时每点一下都要跑几百次。
     */
    private void refreshSelectionLooks() {
        if (listAdapter != null) {
            listAdapter.notifyDataSetChanged();
        }
        if (gridAdapter != null) {
            gridAdapter.notifyDataSetChanged();
        }
    }

    /** 剔掉已不在回收站里的选中键 */
    private void pruneSelection() {
        if (selection.isEmpty()) {
            return;
        }
        Set<String> alive = new HashSet<>();
        for (Trash.Item item : items) {
            alive.add(item.trashName);
        }
        for (Trash.Orphan orphan : orphans) {
            alive.add(orphan.trashName);
        }
        selection.retainAll(alive);
    }

    private List<Trash.Item> selectedItems() {
        List<Trash.Item> out = new ArrayList<>();
        for (Trash.Item item : items) {
            if (selection.contains(item.trashName)) {
                out.add(item);
            }
        }
        return out;
    }

    private List<Trash.Orphan> selectedOrphans() {
        List<Trash.Orphan> out = new ArrayList<>();
        for (Trash.Orphan orphan : orphans) {
            if (selection.contains(orphan.trashName)) {
                out.add(orphan);
            }
        }
        return out;
    }

    /** 批量二次确认：彻底删除沿用旧确认弹窗；放回走 RestorePrompt（与单条同一张卡） */
    private void confirmBatch(final boolean delete) {
        final List<Trash.Item> chosen = selectedItems();
        final List<Trash.Orphan> chosenOrphans = selectedOrphans();
        int total = chosen.size() + chosenOrphans.size();
        if (total == 0) {
            exitSelection();
            return;
        }
        if (!delete) {
            List<RestorePrompt.Row> rows = new ArrayList<>();
            for (Trash.Item item : chosen) {
                rows.add(restoreRow(item, null));
            }
            for (Trash.Orphan orphan : chosenOrphans) {
                rows.add(restoreRow(null, orphan));
            }
            RestorePrompt.show(activity, rows, new RestorePrompt.Callback() {
                @Override
                public void onDone(boolean skipped) {
                    exitSelection();
                    if (skipped) {
                        // 跳过 = 忽略全部带签项（重名 / 重建 / 无原位置），只放回正常项
                        List<Trash.Item> keep = new ArrayList<>();
                        for (Trash.Item item : chosen) {
                            File target = item.originalPath == null
                                    ? null : new File(item.originalPath);
                            if (RestorePlan.classify(false, target) == RestorePlan.NORMAL) {
                                keep.add(item);
                            }
                        }
                        runBatch(keep, new ArrayList<Trash.Orphan>(), false);
                    } else {
                        runBatch(chosen, chosenOrphans, false);
                    }
                }
            });
            return;
        }
        StringBuilder text = new StringBuilder();
        text.append("将永久删除选中的 ").append(total).append(" 项，无法恢复。");
        if (!chosenOrphans.isEmpty()) {
            text.append("\n含 ").append(chosenOrphans.size())
                    .append(" 项无原位置文件，将一并删除。");
        }
        Dialogs.confirm(activity, "彻底删除 " + total + " 项？", text.toString(), "删除",
                new Runnable() {
                    @Override
                    public void run() {
                        exitSelection();
                        runBatch(chosen, chosenOrphans, true);
                    }
                });
    }

    /**
     * 批量执行：<b>整批是一个事务</b>——串行做完，失败整批退回，结果只用一条信息条汇报。
     *
     * <p>旧实现是「每项各起一个后台任务、各自弹一条 toast」：10 项就弹 10 条，成败还不同步，
     * 中途失败也没有回退。现在统一交给 {@link Trash#restoreAll} / {@link Trash#deleteAllForever}。
     */
    private void runBatch(List<Trash.Item> chosen, List<Trash.Orphan> chosenOrphans,
                          final boolean delete) {
        final Trash.Done done = new Trash.Done() {
            @Override
            public void onDone() {
                reload();
                // 同 reloadDone：批量收尾后让设置页概览同步新计数
                if (host != null) {
                    host.onHidden();
                }
            }
        };
        if (delete) {
            Trash.deleteAllForever(activity, chosen, chosenOrphans, done);
        } else {
            Trash.restoreAll(activity, chosen, chosenOrphans, done);
        }
    }

    // ---------------- 小工具 ----------------

    /**
     * 操作条顶端的 1px 分隔线。
     *
     * <p>高度必须显式给死。裸 View 的 onMeasure 走 getDefaultSize()，而它在
     * AT_MOST 与 EXACTLY 下都直接返回 specSize——selBar 高度是 WRAP_CONTENT、
     * 父级传下 AT_MOST(内容区高度) 时，这条线会被测成整个内容区那么高，
     * 把标题栏、列表和三枚芯片全盖住，表现为「长按后整页变空白」。
     */
    private View divider() {
        View line = new View(activity);
        line.setBackgroundColor(color(R.color.lineSoft));
        line.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
        return line;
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

    /** 小写后缀；无后缀给空串，由 kindOfExtension 落到其他类 */
    private static String extensionOf(String path) {
        if (path == null) {
            return "";
        }
        int dot = path.lastIndexOf('.');
        int slash = path.lastIndexOf('/');
        if (dot < 0 || dot < slash) {
            return "";
        }
        return path.substring(dot + 1).toLowerCase(Locale.US);
    }

    /** 徽标用短后缀：无后缀给「·」，最长 4 字，与分类页同一规则 */
    private static String shortExt(String ext) {
        if (ext == null || ext.isEmpty()) {
            return "·";
        }
        String upper = ext.toUpperCase(Locale.US);
        return upper.length() <= 4 ? upper : upper.substring(0, 4);
    }

    private int dp(float value) {
        return Ui.dp(activity, value);
    }

    private int color(int resource) {
        return activity.getResources().getColor(resource);
    }
}
