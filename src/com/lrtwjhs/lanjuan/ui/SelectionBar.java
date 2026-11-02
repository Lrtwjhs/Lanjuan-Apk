package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;

/**
 * 底部多选操作条：已选计数 + 取消 + 动作芯片 + 全选。
 *
 * 文件页、分类详情页、搜索页共用同一份实现，避免各写一套导致行为与样式漂移。
 * 页面只需实现 {@link Host} 并在自己的根 FrameLayout 上 {@link #attach}。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class SelectionBar {

    /** 动作序号：三页共用，与 {@link #LABELS} 一一对应 */
    public static final int ACTION_OPEN = 0;
    public static final int ACTION_SHARE = 1;
    public static final int ACTION_RENAME = 2;
    public static final int ACTION_COPY = 3;
    public static final int ACTION_MOVE = 4;
    public static final int ACTION_DELETE = 5;
    public static final int ACTION_INFO = 6;

    private static final String[] LABELS = {
            "打开", "分享", "重命名", "复制", "移动", "删除", "信息"};

    /** 操作条里动作芯片的展示顺序（值 = LABELS 下标），「全选」芯片固定在「分享」之后插入 */
    private static final int[] ORDER = {0, 2, 3, 4, 5, 6, 1};

    public interface Host {
        /** 点击某个动作芯片，action 取值见 ACTION_* 常量 */
        void onAction(int action);

        /** 点「取消」退出多选 */
        void onCancel();

        /**
         * 点「全选」芯片。这是**切换**语义：全部已选时该芯片写成「取消全选」，
         * 点它应清空选择。只实现「全选」不实现「取消」会让这枚芯片变成单向阀门。
         */
        void onToggleSelectAll();
    }

    private final Activity activity;
    private final Host host;
    private final LinearLayout bar;
    private final TextView count;
    private TextView selectAll;
    /** 当前是否全选，用于让芯片文案与配色跟选择状态一起变 */
    private boolean allSelected;

    public SelectionBar(Activity activity, Host host) {
        this.activity = activity;
        this.host = host;

        bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.VERTICAL);
        bar.setBackgroundColor(color(R.color.card));
        bar.setVisibility(View.GONE);

        View line = new View(activity);
        line.setBackgroundColor(color(R.color.line));
        bar.addView(line, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 1)));

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 12), Ui.dp(activity, 10), Ui.dp(activity, 2));

        count = new TextView(activity);
        count.setTextSize(13);
        count.setTextColor(color(R.color.ink));
        head.addView(count, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView cancel = new TextView(activity);
        cancel.setText("取消");
        cancel.setTextSize(12);
        cancel.setTextColor(color(R.color.jade));
        cancel.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 5),
                Ui.dp(activity, 10), Ui.dp(activity, 5));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.onCancel();
            }
        });
        head.addView(cancel);
        bar.addView(head);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 4), Ui.dp(activity, 12),
                Ui.dp(activity, 12));

        boolean selectAllInserted = false;
        int chipIndex = 0;
        for (int k = 0; k < ORDER.length; k++) {
            final int action = ORDER[k];
            // 「全选」固定在「打开」之后、「重命名」之前插入（即第 2 个芯片位）
            if (!selectAllInserted && action == 2) {
                addSelectAllChip(row, true);
                chipIndex++;
                selectAllInserted = true;
            }
            TextView chip = new TextView(activity);
            chip.setText(LABELS[action]);
            chip.setTextSize(12);
            chip.setSingleLine(true);
            chip.setGravity(Gravity.CENTER);
            // 内边距 10dp：八枚芯片在 1080px 内基本排得下，比 7dp 更宽；
            // 翻成「取消全选」时最宽，允许横向滑动补足
            chip.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 6),
                    Ui.dp(activity, 10), Ui.dp(activity, 6));
            Ui.styleChip(chip, false);
            if (action == ACTION_DELETE) {
                chip.setTextColor(color(R.color.vermilion));
            }
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    host.onAction(action);
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            // 芯片间距 3dp（原 6dp）：内边距放到 10dp 后靠间距回收几像素，
            // 首枚留 6dp 起头，与页面 18dp 的左基准对齐
            params.setMarginStart(Ui.dp(activity, chipIndex == 0 ? 6 : 3));
            row.addView(chip, params);
            chipIndex++;
        }
        if (!selectAllInserted) {
            addSelectAllChip(row, false);
        }

        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(row, new HorizontalScrollView.LayoutParams(
                HorizontalScrollView.LayoutParams.WRAP_CONTENT,
                HorizontalScrollView.LayoutParams.WRAP_CONTENT));
        bar.addView(scroll);
    }

    /** 创建「全选」芯片并加到 row（带前导间距与否由 leading 决定），只调用一次 */
    private void addSelectAllChip(LinearLayout row, boolean leading) {
        selectAll = new TextView(activity);
        selectAll.setText("全选");
        selectAll.setTextSize(12);
        selectAll.setGravity(Gravity.CENTER);
        selectAll.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 6),
                Ui.dp(activity, 10), Ui.dp(activity, 6));
        // 初始态是「未全选」，所以不带激活底色；全选后才点亮
        Ui.styleChip(selectAll, false);
        selectAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.onToggleSelectAll();
            }
        });
        LinearLayout.LayoutParams allParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (leading) {
            allParams.setMarginStart(Ui.dp(activity, 3));
        }
        row.addView(selectAll, allParams);
    }

    private int color(int resId) {
        return activity.getResources().getColor(resId);
    }

    /** 挂到页面根容器底部；只调用一次 */
    public void attach(FrameLayout parent) {
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.BOTTOM;
        parent.addView(bar, params);
    }

    /**
     * 更新计数与全选芯片，上滑出现，重复调用安全。
     *
     * @param selectedCount 已选条数
     * @param all           当前可见条目是否已全部选中
     */
    public void show(int selectedCount, boolean all) {
        count.setText("已选 " + selectedCount + " 项");
        setAllSelected(all);
        if (bar.getVisibility() != View.VISIBLE) {
            Ui.slideUpIn(bar);
        }
    }

    /** 全选即翻成「取消全选」并点亮；不再是全选就回落 */
    private void setAllSelected(boolean all) {
        if (all == allSelected) {
            return;
        }
        allSelected = all;
        selectAll.setText(all ? "取消全选" : "全选");
        Ui.styleChip(selectAll, all);
    }

    /** 下滑收起，重复调用安全 */
    public void hide() {
        Ui.slideDownOut(bar);
    }

    public boolean isVisible() {
        return bar.getVisibility() == View.VISIBLE;
    }

    /**
     * 条的真实高度，供页面给列表留出底部空白。
     * 首次显示前还没布局，按经验值 96dp 兜底。
     */
    public int heightPx() {
        int measured = bar.getHeight();
        return measured > 0 ? measured : Ui.dp(activity, 96);
    }
}
