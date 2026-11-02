package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.SearchHit;
import com.lrtwjhs.lanjuan.core.TypeRegistry;
import com.lrtwjhs.lanjuan.util.Format;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 文件列表 / 宫格适配器：类型色签、图片缩略图、名称与元信息。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class FileAdapter extends BaseAdapter {

    public interface Listener {
        void onOpen(FileEntry entry);
    }

    public interface LongPressListener {
        void onLongPress(FileEntry entry);
    }

    private final Activity activity;
    private final boolean grid;
    private final boolean showParent;
    private final Listener listener;
    private LongPressListener longPressListener;
    private final List<FileEntry> entries = new ArrayList<>();
    private final Map<String, SearchHit> hitMap = new HashMap<>();
    /** 文件夹直接子项数缓存：一次读目录表的结果留着，滚动重建行时不再重复读盘 */
    private final Map<String, Integer> childCounts = new HashMap<>();
    private final Set<String> selectedPaths = new HashSet<>();
    private boolean selectionMode = false;
    private final int selectionColor;
    private int thumbPx;
    private final int paperColor;
    private final int ink3Color;
    private final int highlightColor;
    private long now = System.currentTimeMillis();
    /** 宫格列数与随列数缩放的尺寸（列表模式不用） */
    private int gridColumns = 3;
    private Ui.GridMetrics metrics;

    public FileAdapter(Activity activity, boolean grid, Listener listener) {
        this(activity, grid, listener, false);
    }

    public FileAdapter(Activity activity, boolean grid, Listener listener, boolean showParent) {
        this.activity = activity;
        this.grid = grid;
        this.showParent = showParent;
        this.listener = listener;
        this.metrics = Ui.gridMetrics(activity, gridColumns);
        this.thumbPx = Ui.dp(activity, grid ? metrics.tile : 40);
        this.paperColor = activity.getResources().getColor(R.color.paper);
        this.ink3Color = activity.getResources().getColor(R.color.ink3);
        this.highlightColor = activity.getResources().getColor(R.color.vermilion);
        this.selectionColor = activity.getResources().getColor(R.color.jadeSoft);
    }

    /**
     * 切换宫格列数。底板、图标、字号、勾选框都按新列数重算，
     * 复用池里的旧 View 靠 {@link #applyMetrics} 的尺寸比对逐个改回来。
     */
    public void setColumns(int columns) {
        if (columns == gridColumns) {
            return;
        }
        gridColumns = columns;
        metrics = Ui.gridMetrics(activity, columns);
        thumbPx = Ui.dp(activity, metrics.tile);
        notifyDataSetChanged();
    }

    public void setSelection(boolean on, Set<String> paths) {
        selectionMode = on;
        selectedPaths.clear();
        if (paths != null) {
            selectedPaths.addAll(paths);
        }
        notifyDataSetChanged();
    }

    public void setLongPressListener(LongPressListener listener) {
        this.longPressListener = listener;
    }

    public void setEntries(List<FileEntry> data) {
        entries.clear();
        hitMap.clear();
        childCounts.clear();
        if (data != null) {
            entries.addAll(data);
        }
        now = System.currentTimeMillis();
        notifyDataSetChanged();
    }

    /** 搜索结果：保留命中区间，用于名称高亮与命中理由 */
    public void setHits(List<SearchHit> hits) {
        entries.clear();
        hitMap.clear();
        childCounts.clear();
        if (hits != null) {
            for (SearchHit hit : hits) {
                entries.add(hit.entry);
                hitMap.put(hit.entry.path, hit);
            }
        }
        now = System.currentTimeMillis();
        notifyDataSetChanged();
    }

    public List<FileEntry> entries() {
        return entries;
    }

    @Override
    public int getCount() {
        return entries.size();
    }

    @Override
    public FileEntry getItem(int position) {
        return entries.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        final Holder holder;
        if (convertView == null) {
            convertView = LayoutInflater.from(activity)
                    .inflate(grid ? R.layout.item_file_grid : R.layout.item_file_list, parent, false);
            holder = new Holder(convertView);
            convertView.setTag(holder);
        } else {
            holder = (Holder) convertView.getTag();
        }
        final FileEntry entry = entries.get(position);
        applyMetrics(holder);
        bind(holder, entry);
        if (selectionMode && selectedPaths.contains(entry.path)) {
            convertView.setBackgroundColor(selectionColor);
        } else {
            convertView.setBackgroundColor(Color.TRANSPARENT);
        }
        // 多选模式：行右侧（列表）/ 图标右上角（宫格）露出勾选框，选中打勾、未选中空心
        if (holder.check != null) {
            if (selectionMode) {
                holder.check.setVisibility(View.VISIBLE);
                boolean on = selectedPaths.contains(entry.path);
                // 选中：白勾叠青玉实心圆；未选中：只留灰描边空心圆，不给对勾
                holder.check.setImageResource(on ? R.drawable.ic_check_white : 0);
                holder.check.setBackgroundResource(on ? R.drawable.bg_check_on : R.drawable.bg_check_off);
            } else {
                holder.check.setVisibility(View.GONE);
            }
        }
        convertView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onOpen(entry);
            }
        });
        if (longPressListener != null) {
            convertView.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    longPressListener.onLongPress(entry);
                    return true;
                }
            });
        } else {
            convertView.setOnLongClickListener(null);
        }
        return convertView;
    }

    /**
     * 把当前列数的尺寸套到这一行上。
     *
     * <p>列数变化时 GridView 不会重建已回收的 View，所以按 {@code appliedTile}
     * 比对：只有尺寸真变了才重设，滚动时不会每帧触发 requestLayout。
     */
    private void applyMetrics(Holder holder) {
        if (!grid || holder.appliedTile == metrics.tile) {
            return;
        }
        holder.appliedTile = metrics.tile;
        int tilePx = Ui.dp(activity, metrics.tile);
        holder.iconHost.setLayoutParams(new LinearLayout.LayoutParams(tilePx, tilePx));
        holder.iconHost.setClipToOutline(true);

        // 文件夹线稿：铺满底板，用内边距把图形收到 icon 尺寸
        holder.folderIcon.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        int pad = Ui.dp(activity, metrics.iconPad);
        holder.folderIcon.setPadding(pad, pad, pad, pad);

        holder.thumb.setLayoutParams(new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        holder.badge.setTextSize(metrics.badgeSp);

        int checkPx = Ui.dp(activity, metrics.check);
        FrameLayout.LayoutParams checkLp = new FrameLayout.LayoutParams(checkPx, checkPx);
        checkLp.gravity = android.view.Gravity.TOP | android.view.Gravity.END;
        holder.check.setLayoutParams(checkLp);

        holder.name.setTextSize(metrics.nameSp);
        holder.name.setMinHeight(Ui.dp(activity, metrics.nameBox));
        holder.meta.setTextSize(metrics.metaSp);
    }

    private void bind(Holder holder, FileEntry entry) {
        SearchHit hit = hitMap.get(entry.path);
        if (hit != null && !grid) {
            holder.name.setText(highlight(entry.name, hit.ranges));
        } else {
            holder.name.setText(entry.name);
        }
        // 回收复用：先掐掉上一项残留的过渡，否则会看到旧图淡出
        holder.thumb.animate().cancel();
        holder.badge.animate().cancel();
        holder.badge.setAlpha(1f);
        holder.badge.setVisibility(View.VISIBLE);
        holder.thumb.setAlpha(1f);
        holder.thumb.setVisibility(View.GONE);
        holder.thumb.setImageDrawable(null);
        holder.thumb.setTag(null);
        holder.folderIcon.setVisibility(View.GONE);

        FileKind kind = entry.kind();
        // 图标底色：类型色 10% 淡染，列表与宫格同源，对应预览页的 icon 底板
        int tintColor = TypeRegistry.colorOf(entry.directory ? FileKind.FOLDER : kind);
        holder.iconHost.setBackground(Ui.roundRect(activity,
                Ui.blend(tintColor, paperColor, 0.90f), grid ? metrics.radius : 10, 0, 0));
        if (entry.directory) {
            holder.folderIcon.setVisibility(View.VISIBLE);
            Ui.tint(holder.folderIcon, TypeRegistry.colorOf(FileKind.FOLDER));
            holder.badge.setVisibility(View.GONE);
            holder.meta.setText(metaText(entry, hit));
        } else {
            int color = TypeRegistry.colorOf(kind);
            holder.badge.setTextColor(kind == FileKind.OTHER ? ink3Color : color);
            holder.badge.setText(shortExtension(entry.ext));
            holder.meta.setText(metaText(entry, hit));
            if (kind == FileKind.IMAGE) {
                loadThumb(holder, entry);
            }
        }
    }

    /**
     * 行内元信息。定案（2026-10-30）：文件夹给「文件夹 · N 项 · 相对时间」（网格只写「文件夹」），
     * 不给体积——项数只读一次目录表、不递归，体积要递归整棵子树，放进滚动列表会把翻页拖垮；
     * 体积只在「详细信息」弹窗里按需算（见 FileInfo）。N 项 = 直接子项数，文件与子文件夹合计。
     */
    private String metaText(FileEntry entry, SearchHit hit) {
        String base;
        if (entry.directory) {
            if (grid) {
                base = "文件夹";
            } else {
                int n = childCount(entry);
                String time = Format.relativeTime(entry.modified, now);
                base = n < 0 ? "文件夹 · " + time : "文件夹 · " + n + " 项 · " + time;
            }
        } else {
            base = grid
                    ? Format.size(entry.size)
                    : Format.size(entry.size) + " · " + Format.relativeTime(entry.modified, now);
        }
        if (showParent && !grid) {
            base = entry.parentPath() + " · " + base;
        }
        if (hit != null && !grid) {
            String reason = hit.reason();
            if (!reason.isEmpty()) {
                base = base + " · " + reason;
            }
        }
        return base;
    }

    /**
     * 文件夹的直接子项数（文件与子文件夹合计，不递归）；读不动返回 -1。
     *
     * <p>用 {@code File.list()} 而不是 {@code listFiles()}：只要个数，不必给每个子项建对象。
     * 结果按路径缓存到适配器换数据为止——滚动时行会被反复重建，不缓存就会反复读盘。
     */
    private int childCount(FileEntry entry) {
        Integer cached = childCounts.get(entry.path);
        if (cached != null) {
            return cached;
        }
        String[] names = new File(entry.path).list();
        int count = names == null ? -1 : names.length;
        childCounts.put(entry.path, count);
        return count;
    }

    private SpannableString highlight(String name, List<int[]> ranges) {
        SpannableString text = new SpannableString(name);
        if (ranges == null) {
            return text;
        }
        for (int[] range : ranges) {
            if (range == null || range.length < 2) {
                continue;
            }
            int start = Math.max(0, Math.min(range[0], name.length()));
            int end = Math.max(0, Math.min(range[1], name.length()));
            if (end <= start) {
                continue;
            }
            text.setSpan(new ForegroundColorSpan(highlightColor), start, end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new StyleSpan(Typeface.BOLD), start, end,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return text;
    }

    private void loadThumb(final Holder holder, final FileEntry entry) {
        holder.thumb.setTag(entry.path);
        Bitmap cached = ThumbCache.peek(entry.path, entry.modified);
        if (cached != null) {
            // 缓存命中直接落图：此时没有等待过程，淡入反而像多了一次闪
            showThumb(holder, entry.path, cached, false);
            return;
        }
        ThumbCache.request(entry.path, entry.modified, thumbPx, new ThumbCache.Callback() {
            @Override
            public void onThumb(String path, Bitmap bitmap) {
                if (!path.equals(holder.thumb.getTag())) {
                    return;
                }
                if (bitmap == null) {
                    // 解码失败：清掉标记，保留后缀徽标，等下次绑定再试
                    holder.thumb.setTag(null);
                    return;
                }
                showThumb(holder, path, bitmap, true);
            }
        });
    }

    /** 摘要图取代后缀徽标：图片淡入、徽标同步淡出，避免中间出现空白 */
    private void showThumb(final Holder holder, final String path, Bitmap bitmap, boolean animated) {
        holder.thumb.setImageBitmap(bitmap);
        holder.thumb.setVisibility(View.VISIBLE);
        holder.thumb.animate().cancel();
        holder.badge.animate().cancel();
        if (!animated) {
            holder.thumb.setAlpha(1f);
            holder.badge.setAlpha(1f);
            holder.badge.setVisibility(View.GONE);
            return;
        }
        holder.thumb.setAlpha(0f);
        holder.thumb.animate().alpha(1f)
                .setDuration(Ui.NORMAL_MS)
                .setInterpolator(new DecelerateInterpolator())
                .start();
        holder.badge.animate().alpha(0f)
                .setDuration(Ui.NORMAL_MS)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        // 期间可能已滚出屏幕被复用，标记不符就不要动新内容
                        if (path.equals(holder.thumb.getTag())) {
                            holder.badge.setVisibility(View.GONE);
                        }
                        holder.badge.setAlpha(1f);
                    }
                })
                .start();
    }

    private static String shortExtension(String ext) {
        if (ext == null || ext.isEmpty()) {
            return "·";
        }
        String upper = ext.toUpperCase(Locale.US);
        return upper.length() <= 4 ? upper : upper.substring(0, 4);
    }

    private static final class Holder {
        final FrameLayout iconHost;
        final TextView badge;
        final ImageView thumb;
        final ImageView folderIcon;
        final TextView name;
        final TextView meta;
        final ImageView check;
        /** 已套用的底板尺寸，-1 表示还没套过 */
        int appliedTile = -1;

        Holder(View root) {
            iconHost = root.findViewById(R.id.iconHost);
            badge = root.findViewById(R.id.badge);
            thumb = root.findViewById(R.id.thumb);
            folderIcon = root.findViewById(R.id.folderIcon);
            name = root.findViewById(R.id.name);
            meta = root.findViewById(R.id.meta);
            check = root.findViewById(R.id.check);
        }
    }
}
