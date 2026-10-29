package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.TypeRegistry;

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

    /** 列表行上「选中对勾」视图的 tag key（用 setTag(int,Object) 与 trashName 的 String tag 并存） */
    private static final int TAG_CHECK = 0x7f010001;

    private final Activity activity;
    private final Host host;
    private final FrameLayout page;

    private final TextView statLine;
    private final ScrollView scroll;
    private final LinearLayout list;
    private final GridView grid;
    private final FrameLayout emptyView;
    private final LinearLayout selBar;
    private LinearLayout chipRow;
    /** 第三枚芯片：「全选 ↔ 取消全选」，文案与底色随状态变 */
    private TextView selectAllChip;
    private boolean allSelected;
    private BaseAdapter gridAdapter;
    private ImageButton btnViewToggle;
    private TextView selCount;
    private boolean gridMode = false;

    private final List<Trash.Item> items = new ArrayList<>();
    private final List<Trash.Orphan> orphans = new ArrayList<>();
    /** 选中项的键：回收站内实际文件名（记录与孤儿不会重名，单字段够用） */
    private final Set<String> selection = new HashSet<>();
    private boolean selecting = false;
    private boolean visible = false;

    public TrashPage(Activity activity, FrameLayout contentHost, Host host) {
        this.activity = activity;
        this.host = host;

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
        statLine = new TextView(activity);
        statLine.setTextSize(11);
        statLine.setTextColor(color(R.color.ink3));
        statLine.setLetterSpacing(0.04f);
        statLine.setPadding(dp(20), dp(2), dp(20), dp(4));
        column.addView(statLine);

        FrameLayout body = new FrameLayout(activity);
        scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        body.addView(scroll, new FrameLayout.LayoutParams(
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
                return orphans.size() + items.size();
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
                return gridCell(null, items.get(position - orphans.size()));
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
        box.addView(main, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView sub = new TextView(activity);
        sub.setText("删除的文件会先来到这里\n保留 60 天，可随时放回");
        sub.setTextSize(12);
        sub.setTextColor(color(R.color.ink3));
        sub.setGravity(Gravity.CENTER);
        sub.setLineSpacing(dp(5), 1f);
        sub.setPadding(0, dp(10), 0, 0);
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
        Ui.riseIn(gridMode ? grid : scroll, 6);
    }

    private void updateContentVisibility() {
        boolean empty = items.isEmpty() && orphans.isEmpty();
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        if (empty) {
            scroll.setVisibility(View.GONE);
            grid.setVisibility(View.GONE);
            return;
        }
        scroll.setVisibility(gridMode ? View.GONE : View.VISIBLE);
        grid.setVisibility(gridMode ? View.VISIBLE : View.GONE);
    }

    // ---------------- 数据与列表 ----------------

    private void reload() {
        items.clear();
        items.addAll(Trash.items(activity));
        orphans.clear();
        orphans.addAll(Trash.orphans(activity));

        int total = items.size() + orphans.size();
        if (total == 0) {
            statLine.setVisibility(View.GONE);
        } else {
            statLine.setVisibility(View.VISIBLE);
            statLine.setText(orphans.isEmpty() ? total + " 项 · 保留 60 天"
                    : total + " 项 · 保留 60 天 · " + orphans.size() + " 项无原位置");
        }

        list.removeAllViews();
        // 无原位置置顶：最需要用户处置的放最上面，带朱红小签一眼可见
        for (Trash.Orphan orphan : orphans) {
            list.addView(orphanRow(orphan));
        }
        for (Trash.Item item : items) {
            list.addView(itemRow(item));
        }
        if (gridAdapter != null) {
            gridAdapter.notifyDataSetChanged();
        }
        updateContentVisibility();
        applySelectionLooks();
        updateSelectionBar();
    }

    /** 已登记项的行：徽标 + 名称 + 「原位置 · 剩 N 天」 */
    private View itemRow(final Trash.Item item) {
        final LinearLayout row = baseRow();
        row.setTag(item.trashName);

        String path = item.originalPath == null ? "" : item.originalPath;
        addBadge(row, extensionOf(path), false);
        addTexts(row, fileName(path),
                "原位置 " + parentPath(path) + " · 剩 " + item.daysLeft() + " 天");
        row.setTag(TAG_CHECK, addCheckMark(row));

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selecting) {
                    toggle(item.trashName);
                    return;
                }
                showItemMenu(item);
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                enterSelection(item.trashName);
                return true;
            }
        });
        return row;
    }

    /** 无原位置项的行：朱红「无原位置」小签贴行最右、垂直居中，副行写明恢复落点 */
    private View orphanRow(final Trash.Orphan orphan) {
        final LinearLayout row = baseRow();
        row.setTag(orphan.trashName);

        addBadge(row, extensionOf(orphan.originalName), orphan.isDirectory());
        addTexts(row, orphan.originalName,
                "恢复将放到 " + orphan.rootLabel + " 根目录");
        addOrphanTag(row);
        row.setTag(TAG_CHECK, addCheckMark(row));

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (selecting) {
                    toggle(orphan.trashName);
                    return;
                }
                showOrphanMenu(orphan);
            }
        });
        row.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                enterSelection(orphan.trashName);
                return true;
            }
        });
        return row;
    }

    private LinearLayout baseRow() {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(20), dp(9), dp(20), dp(9));
        return row;
    }

    /** 列表行右端的玉色圆圈对勾：默认隐藏，选中时由 applySelectionLooks 点亮 */
    private ImageView addCheckMark(LinearLayout row) {
        ImageView check = new ImageView(activity);
        check.setImageResource(R.drawable.ic_check);
        check.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        check.setBackgroundResource(R.drawable.bg_check_circle);
        check.setPadding(dp(4), dp(4), dp(4), dp(4));
        check.setVisibility(View.GONE);
        row.addView(check, new LinearLayout.LayoutParams(dp(18), dp(18)));
        return check;
    }

    /** 36dp 类型徽标，与文件页 / 分类页同一套体例；目录给线稿文件夹图标 */
    private void addBadge(LinearLayout row, String ext, boolean directory) {
        FrameLayout host = new FrameLayout(activity);
        if (directory) {
            ImageView folder = new ImageView(activity);
            folder.setImageResource(R.drawable.ic_folder);
            Ui.tint(folder, TypeRegistry.colorOf(FileKind.FOLDER));
            folder.setPadding(dp(3), dp(3), dp(3), dp(3));
            host.addView(folder, new FrameLayout.LayoutParams(dp(36), dp(36)));
        } else {
            FileKind kind = TypeRegistry.kindOfExtension(ext);
            TextView badge = new TextView(activity);
            badge.setText(shortExt(ext));
            badge.setTextSize(11);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(Ui.roundRect(activity,
                    Ui.blend(TypeRegistry.colorOf(kind), color(R.color.paper), 0.86f), 10, 0, 0));
            badge.setTextColor(kind == FileKind.OTHER ? color(R.color.ink3)
                    : TypeRegistry.colorOf(kind));
            host.addView(badge, new FrameLayout.LayoutParams(dp(36), dp(36)));
        }
        row.addView(host, new LinearLayout.LayoutParams(dp(36), dp(36)));
    }

    /** 行的名称 + 副行；小签不再挤在名称右侧，交由 addOrphanTag 摆到行末 */
    private void addTexts(LinearLayout row, String name, String meta) {
        LinearLayout text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);

        TextView nameView = new TextView(activity);
        nameView.setText(name);
        nameView.setTextSize(14);
        nameView.setTextColor(color(R.color.ink));
        nameView.setSingleLine(true);
        nameView.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        text.addView(nameView);

        TextView metaView = new TextView(activity);
        metaView.setText(meta);
        metaView.setTextSize(11);
        metaView.setTextColor(color(R.color.ink3));
        metaView.setSingleLine(true);
        metaView.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        metaView.setPadding(0, dp(2), 0, 0);
        text.addView(metaView);

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        params.setMarginStart(dp(11));
        row.addView(text, params);
    }

    /** 行末「无原位置」小签：贴行最右、垂直居中；进多选时让位于对勾，彼此留 8dp */
    private void addOrphanTag(LinearLayout row) {
        TextView tag = new TextView(activity);
        tag.setText("无原位置");
        tag.setTextSize(9.5f);
        tag.setTextColor(color(R.color.vermilion));
        tag.setBackgroundResource(R.drawable.bg_tag_orphan);
        tag.setPadding(dp(5), dp(1), dp(5), dp(1));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.CENTER_VERTICAL;
        params.setMarginStart(dp(8));
        params.setMarginEnd(dp(8));
        row.addView(tag, params);
    }

    // ---------------- 宫格 ----------------

    /** 宫格单元：56dp 徽标（目录给线稿文件夹）+ 名称（居中、超长换行）+ 可选小签 + 副行，全部居中 */
    private View gridCell(final Trash.Orphan orphan, final Trash.Item item) {
        final boolean isOrphan = orphan != null;
        final String name = isOrphan ? orphan.originalName : fileName(item.originalPath);
        final String key = isOrphan ? orphan.trashName : item.trashName;
        final String ext = isOrphan ? extensionOf(orphan.originalName)
                : extensionOf(item.originalPath);
        final boolean directory = isOrphan && orphan.isDirectory();

        LinearLayout cell = new LinearLayout(activity);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER_HORIZONTAL);
        cell.setPadding(dp(2), dp(8), dp(2), dp(8));

        FrameLayout iconHost = new FrameLayout(activity);
        if (directory) {
            ImageView folder = new ImageView(activity);
            folder.setImageResource(R.drawable.ic_folder);
            Ui.tint(folder, TypeRegistry.colorOf(FileKind.FOLDER));
            folder.setPadding(dp(13), dp(13), dp(13), dp(13));
            iconHost.addView(folder, new FrameLayout.LayoutParams(dp(56), dp(56)));
        } else {
            FileKind kind = TypeRegistry.kindOfExtension(ext);
            final TextView badge = new TextView(activity);
            badge.setText(shortExt(ext));
            badge.setTextSize(12);
            badge.setGravity(Gravity.CENTER);
            badge.setBackground(Ui.roundRect(activity,
                    Ui.blend(TypeRegistry.colorOf(kind), color(R.color.paper), 0.86f), 12, 0, 0));
            badge.setTextColor(kind == FileKind.OTHER ? color(R.color.ink3)
                    : TypeRegistry.colorOf(kind));
            iconHost.addView(badge, new FrameLayout.LayoutParams(dp(56), dp(56)));

            // 图片走缩略图（同文件页 ThumbCache），非图片保留文字徽标
            if (kind == FileKind.IMAGE) {
                File real = isOrphan ? orphan.file : item.trashFile(activity);
                if (real != null && real.isFile()) {
                    final ImageView thumb = new ImageView(activity);
                    thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    thumb.setVisibility(View.GONE);
                    iconHost.addView(thumb, new FrameLayout.LayoutParams(dp(56), dp(56)));
                    final String path = real.getAbsolutePath();
                    final long mod = real.lastModified();
                    Bitmap cached = ThumbCache.peek(path, mod);
                    if (cached != null) {
                        thumb.setImageBitmap(cached);
                        thumb.setVisibility(View.VISIBLE);
                        badge.setVisibility(View.GONE);
                    } else {
                        ThumbCache.request(path, mod, dp(56), new ThumbCache.Callback() {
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
        cell.addView(iconHost, new LinearLayout.LayoutParams(dp(56), dp(56)));

        TextView nameView = new TextView(activity);
        nameView.setText(name);
        nameView.setTextSize(12);
        nameView.setTextColor(color(R.color.ink));
        nameView.setGravity(Gravity.CENTER);
        nameView.setMaxLines(2);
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
        String name = fileName(item.originalPath);
        Dialogs.menuItem(activity, name,
                "原位置 " + parentPath(item.originalPath) + " · 剩 " + item.daysLeft() + " 天",
                new String[]{"放回原处", "彻底删除"},
                new int[]{R.drawable.ic_restore, R.drawable.ic_trash},
                1, new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        if (index == 0) {
                            confirmRestoreOne(item, null);
                        } else {
                            confirmDeleteOne(item, null);
                        }
                    }
                });
    }

    private void showOrphanMenu(final Trash.Orphan orphan) {
        Dialogs.menuItem(activity, orphan.originalName,
                "无原位置 · 将放到 " + orphan.rootLabel + " 根目录",
                new String[]{"放回原处", "彻底删除"},
                new int[]{R.drawable.ic_restore, R.drawable.ic_trash},
                1, new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        if (index == 0) {
                            confirmRestoreOne(null, orphan);
                        } else {
                            confirmDeleteOne(null, orphan);
                        }
                    }
                });
    }

    /** 单条放回的二次确认；无原位置项没有原位置，必须把真实落点说清 */
    private void confirmRestoreOne(final Trash.Item item, final Trash.Orphan orphan) {
        String name = item != null ? fileName(item.originalPath) : orphan.originalName;
        String text;
        if (item != null) {
            text = "将恢复到原位置：\n" + parentPath(item.originalPath);
        } else {
            text = "该文件无原位置可回，\n将放到「" + orphan.rootLabel + "」根目录。";
        }
        Dialogs.confirm(activity, "放回原处「" + name + "」？", text, "放回", new Runnable() {
            @Override
            public void run() {
                if (item != null) {
                    Trash.restore(activity, item, reloadDone());
                } else {
                    Trash.restoreOrphan(activity, orphan, reloadDone());
                }
            }
        });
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
            }
        };
    }

    // ---------------- 多选 ----------------

    private void enterSelection(String key) {
        selecting = true;
        selection.clear();
        selection.add(key);
        updateSelectionBar();
        applySelectionLooks();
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
        applySelectionLooks();
    }

    private void exitSelection() {
        selecting = false;
        selection.clear();
        updateSelectionBar();
        applySelectionLooks();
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
        for (Trash.Item item : items) {
            selection.add(item.trashName);
        }
        for (Trash.Orphan orphan : orphans) {
            selection.add(orphan.trashName);
        }
        updateSelectionBar();
        applySelectionLooks();
    }

    /** 逐项核对而不是比数量：记录可能已被外部清理，selection 里会留下不存在的键 */
    private boolean isAllSelected() {
        if (items.isEmpty() && orphans.isEmpty()) {
            return false;
        }
        for (Trash.Item item : items) {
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
        // 操作条浮在列表/宫格上，多选时给末尾留出不被遮住的空间
        list.setPadding(0, 0, 0, dp(selecting ? 108 : 0));
        grid.setPadding(dp(14), dp(4), dp(14), dp(selecting ? 108 : 8));
    }

    /** 选中行垫一层浅玉底；未选中行恢复涟漪底。逐行比对 tag（回收站内实际文件名） */
    private void applySelectionLooks() {
        for (int i = 0; i < list.getChildCount(); i++) {
            View child = list.getChildAt(i);
            Object tag = child.getTag();
            if (!(tag instanceof String)) {
                continue;
            }
            boolean on = selecting && selection.contains(tag);
            if (on) {
                child.setBackgroundColor(color(R.color.jadeSoft));
            } else {
                Dialogs.pressable(child, activity);
            }
            Object check = child.getTag(TAG_CHECK);
            if (check instanceof View) {
                ((View) check).setVisibility(on ? View.VISIBLE : View.GONE);
            }
        }
        if (gridAdapter != null) {
            gridAdapter.notifyDataSetChanged();
        }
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

    /** 批量放回 / 彻底删除的二次确认；含无原位置项时补一句去向说明 */
    private void confirmBatch(final boolean delete) {
        final List<Trash.Item> chosen = selectedItems();
        final List<Trash.Orphan> chosenOrphans = selectedOrphans();
        int total = chosen.size() + chosenOrphans.size();
        if (total == 0) {
            exitSelection();
            return;
        }
        String title = (delete ? "彻底删除 " : "放回原处 ") + total + " 项？";
        StringBuilder text = new StringBuilder();
        if (delete) {
            text.append("将永久删除选中的 ").append(total).append(" 项，无法恢复。");
            if (!chosenOrphans.isEmpty()) {
                text.append("\n含 ").append(chosenOrphans.size())
                        .append(" 项无原位置文件，将一并删除。");
            }
        } else {
            if (!chosen.isEmpty()) {
                text.append(chosen.size()).append(" 项将恢复到各自原位置。");
            }
            if (!chosenOrphans.isEmpty()) {
                text.append(chosen.isEmpty() ? "全部 " : "其中 ");
                text.append(chosenOrphans.size())
                        .append(" 项无原位置，将放到所在存储根目录。");
            }
        }
        String positive = delete ? "删除" : "放回";
        Dialogs.confirm(activity, title, text.toString(), positive, new Runnable() {
            @Override
            public void run() {
                exitSelection();
                runBatch(chosen, chosenOrphans, delete);
            }
        });
    }

    /** 逐项执行（各自在后台线程），全部收尾后统一刷新一次列表 */
    private void runBatch(List<Trash.Item> chosen, List<Trash.Orphan> chosenOrphans,
                          final boolean delete) {
        final int total = chosen.size() + chosenOrphans.size();
        final AtomicInteger finished = new AtomicInteger(0);
        final Trash.Done done = new Trash.Done() {
            @Override
            public void onDone() {
                if (finished.incrementAndGet() >= total) {
                    reload();
                }
            }
        };
        for (Trash.Item item : chosen) {
            if (delete) {
                Trash.deleteForever(activity, item, done);
            } else {
                Trash.restore(activity, item, done);
            }
        }
        for (Trash.Orphan orphan : chosenOrphans) {
            if (delete) {
                Trash.deleteOrphan(activity, orphan, done);
            } else {
                Trash.restoreOrphan(activity, orphan, done);
            }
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
