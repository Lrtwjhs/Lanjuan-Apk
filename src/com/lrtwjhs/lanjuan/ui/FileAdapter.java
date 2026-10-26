package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.graphics.Bitmap;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.TypeRegistry;
import com.lrtwjhs.lanjuan.util.Format;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 文件列表 / 宫格适配器：类型色签、图片缩略图、名称与元信息。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class FileAdapter extends BaseAdapter {

    public interface Listener {
        void onOpen(FileEntry entry);
    }

    private final Activity activity;
    private final boolean grid;
    private final Listener listener;
    private final List<FileEntry> entries = new ArrayList<>();
    private final int thumbPx;
    private final int paperColor;
    private final int ink3Color;
    private long now = System.currentTimeMillis();

    public FileAdapter(Activity activity, boolean grid, Listener listener) {
        this.activity = activity;
        this.grid = grid;
        this.listener = listener;
        this.thumbPx = Ui.dp(activity, grid ? 56 : 44);
        this.paperColor = activity.getResources().getColor(R.color.paper);
        this.ink3Color = activity.getResources().getColor(R.color.ink3);
    }

    public void setEntries(List<FileEntry> data) {
        entries.clear();
        if (data != null) {
            entries.addAll(data);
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
        convertView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onOpen(entry);
            }
        });
        return convertView;
    }

    private void bind(Holder holder, FileEntry entry) {
        holder.name.setText(entry.name);
        holder.badge.setVisibility(View.VISIBLE);
        holder.thumb.setVisibility(View.GONE);
        holder.thumb.setImageDrawable(null);
        holder.thumb.setTag(null);
        holder.folderIcon.setVisibility(View.GONE);

        FileKind kind = entry.kind();
        if (entry.directory) {
            holder.folderIcon.setVisibility(View.VISIBLE);
            Ui.tint(holder.folderIcon, TypeRegistry.colorOf(FileKind.FOLDER));
            holder.badge.setVisibility(View.GONE);
            holder.meta.setText("文件夹 · " + Format.relativeTime(entry.modified, now));
            if (holder.kindTag != null) {
                holder.kindTag.setText("");
            }
        } else {
            int color = TypeRegistry.colorOf(kind);
            holder.badge.setBackground(Ui.roundRect(activity,
                    Ui.blend(color, paperColor, 0.86f), grid ? 12 : 11, 0, 0));
            holder.badge.setTextColor(kind == FileKind.OTHER ? ink3Color : color);
            holder.badge.setText(shortExtension(entry.ext));
            holder.meta.setText(grid
                    ? Format.size(entry.size)
                    : Format.size(entry.size) + " · " + Format.relativeTime(entry.modified, now));
            if (holder.kindTag != null) {
                holder.kindTag.setText(kind.label);
            }
            if (kind == FileKind.IMAGE) {
                loadThumb(holder, entry);
            }
        }
    }

    private void loadThumb(final Holder holder, final FileEntry entry) {
        Bitmap cached = ThumbCache.peek(entry.path, entry.modified);
        if (cached != null) {
            showThumb(holder, cached);
            return;
        }
        holder.thumb.setTag(entry.path);
        ThumbCache.request(entry.path, entry.modified, thumbPx, new ThumbCache.Callback() {
            @Override
            public void onThumb(String path, Bitmap bitmap) {
                if (path.equals(holder.thumb.getTag())) {
                    showThumb(holder, bitmap);
                }
            }
        });
    }

    private void showThumb(Holder holder, Bitmap bitmap) {
        holder.thumb.setImageBitmap(bitmap);
        holder.thumb.setVisibility(View.VISIBLE);
        holder.badge.setVisibility(View.GONE);
    }

    private static String shortExtension(String ext) {
        if (ext == null || ext.isEmpty()) {
            return "·";
        }
        String upper = ext.toUpperCase(Locale.US);
        return upper.length() <= 4 ? upper : upper.substring(0, 4);
    }

    private static final class Holder {
        final TextView badge;
        final ImageView thumb;
        final ImageView folderIcon;
        final TextView name;
        final TextView meta;
        final TextView kindTag;

        Holder(View root) {
            badge = root.findViewById(R.id.badge);
            thumb = root.findViewById(R.id.thumb);
            folderIcon = root.findViewById(R.id.folderIcon);
            name = root.findViewById(R.id.name);
            meta = root.findViewById(R.id.meta);
            kindTag = root.findViewById(R.id.kindTag);
        }
    }
}
