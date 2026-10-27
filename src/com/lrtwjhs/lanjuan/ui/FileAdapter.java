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
import android.widget.ImageView;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.SearchHit;
import com.lrtwjhs.lanjuan.core.TypeRegistry;
import com.lrtwjhs.lanjuan.util.Format;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 文件列表 / 宫格适配器：类型色签、图片缩略图、名称与元信息。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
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
    private final Set<String> selectedPaths = new HashSet<>();
    private boolean selectionMode = false;
    private final int selectionColor;
    private final int thumbPx;
    private final int paperColor;
    private final int highlightColor;
    private long now = System.currentTimeMillis();

    public FileAdapter(Activity activity, boolean grid, Listener listener) {
        this(activity, grid, listener, false);
    }

    public FileAdapter(Activity activity, boolean grid, Listener listener, boolean showParent) {
        this.activity = activity;
        this.grid = grid;
        this.showParent = showParent;
        this.listener = listener;
        this.thumbPx = Ui.dp(activity, grid ? 56 : 44);
        this.paperColor = activity.getResources().getColor(R.color.paper);
        this.highlightColor = activity.getResources().getColor(R.color.vermilion);
        this.selectionColor = activity.getResources().getColor(R.color.jadeSoft);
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
        bind(holder, entry);
        if (selectionMode && selectedPaths.contains(entry.path)) {
            convertView.setBackgroundColor(selectionColor);
        } else {
            convertView.setBackgroundColor(Color.TRANSPARENT);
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
        holder.kindIcon.setVisibility(View.GONE);

        FileKind kind = entry.kind();
        if (entry.directory) {
            holder.folderIcon.setVisibility(View.VISIBLE);
            Ui.tint(holder.folderIcon, TypeRegistry.colorOf(FileKind.FOLDER));
            holder.badge.setVisibility(View.GONE);
            holder.meta.setText(metaText(entry, hit));
        } else {
            int color = TypeRegistry.colorOf(kind);
            // 类型图标取代文字徽标：底色块保留，图标着类型色居中
            holder.badge.setBackground(Ui.roundRect(activity,
                    Ui.blend(color, paperColor, 0.86f), grid ? 12 : 11, 0, 0));
            holder.badge.setText("");
            holder.kindIcon.setImageResource(kindIconOf(kind));
            Ui.tint(holder.kindIcon, color);
            holder.kindIcon.setVisibility(View.VISIBLE);
            holder.meta.setText(metaText(entry, hit));
            if (kind == FileKind.IMAGE) {
                loadThumb(holder, entry);
            }
        }
    }

    /** 大类 → 类型图标；图片在缩略图就绪前也先用图标顶着 */
    private static int kindIconOf(FileKind kind) {
        switch (kind) {
            case VIDEO:
                return R.drawable.ic_kind_video;
            case AUDIO:
                return R.drawable.ic_kind_audio;
            case DOCUMENT:
                return R.drawable.ic_kind_doc;
            case ARCHIVE:
                return R.drawable.ic_kind_archive;
            case APK:
                return R.drawable.ic_kind_apk;
            case CODE:
                return R.drawable.ic_kind_code;
            case IMAGE:
                return R.drawable.ic_kind_image;
            default:
                return R.drawable.ic_kind_other;
        }
    }

    private String metaText(FileEntry entry, SearchHit hit) {
        String base;
        if (entry.directory) {
            base = grid ? "文件夹" : "文件夹 · " + Format.relativeTime(entry.modified, now);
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

    /** 摘要图取代类型图标：图片淡入、图标同步淡出，避免中间出现空白 */
    private void showThumb(final Holder holder, final String path, Bitmap bitmap, boolean animated) {
        holder.thumb.setImageBitmap(bitmap);
        holder.thumb.setVisibility(View.VISIBLE);
        holder.thumb.animate().cancel();
        holder.badge.animate().cancel();
        holder.kindIcon.animate().cancel();
        if (!animated) {
            holder.thumb.setAlpha(1f);
            holder.badge.setAlpha(1f);
            holder.badge.setVisibility(View.GONE);
            holder.kindIcon.setVisibility(View.GONE);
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
        holder.kindIcon.animate().alpha(0f)
                .setDuration(Ui.NORMAL_MS)
                .withEndAction(new Runnable() {
                    @Override
                    public void run() {
                        if (path.equals(holder.thumb.getTag())) {
                            holder.kindIcon.setVisibility(View.GONE);
                        }
                        holder.kindIcon.setAlpha(1f);
                    }
                })
                .start();
    }

    private static final class Holder {
        final TextView badge;
        final ImageView thumb;
        final ImageView folderIcon;
        final ImageView kindIcon;
        final TextView name;
        final TextView meta;

        Holder(View root) {
            badge = root.findViewById(R.id.badge);
            thumb = root.findViewById(R.id.thumb);
            folderIcon = root.findViewById(R.id.folderIcon);
            kindIcon = root.findViewById(R.id.kindIcon);
            name = root.findViewById(R.id.name);
            meta = root.findViewById(R.id.meta);
        }
    }
}
