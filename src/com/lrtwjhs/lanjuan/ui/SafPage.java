package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.NaturalComparator;
import com.lrtwjhs.lanjuan.core.TypeRegistry;
import com.lrtwjhs.lanjuan.util.Format;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * SAF 目录浏览：在未获全盘权限时，通过系统文件选择器挑选目录并只读浏览。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class SafPage {

    public interface Shell {
        void pickTree();

        void toast(String text);
    }

    private static final String PREFS = "lanjuan_saf";
    private static final String KEY_TREE = "tree";

    private final Activity activity;
    private final Shell shell;
    private final SharedPreferences prefs;
    private final FrameLayout page;
    private final TextView pathView;
    private final TextView hintView;
    private final ListView listView;
    private final List<SafEntry> entries = new ArrayList<>();
    private final List<String[]> stack = new ArrayList<>();
    private final NaturalComparator names = new NaturalComparator();
    private final BaseAdapter adapter;
    private Uri treeUri;
    private boolean visible = false;
    /** 目录加载序号：只允许最后一次请求的结果上屏 */
    private int loadGeneration = 0;

    public SafPage(Activity activity, Shell shell, FrameLayout contentHost) {
        this.activity = activity;
        this.shell = shell;
        this.prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);

        page = new FrameLayout(activity);
        page.setBackgroundColor(color(R.color.paper));
        page.setVisibility(View.GONE);
        contentHost.addView(page, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setPadding(dp(16), dp(10), dp(16), 0);
        page.addView(column, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(activity);
        title.setText("SAF 目录浏览");
        title.setTextSize(15);
        title.setTextColor(color(R.color.ink));
        head.addView(title, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView pick = new TextView(activity);
        pick.setText("选择目录");
        pick.setTextSize(12);
        pick.setPadding(dp(12), dp(6), dp(12), dp(6));
        Ui.styleChip(pick, true);
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shell.pickTree();
            }
        });
        head.addView(pick);
        column.addView(head);

        pathView = new TextView(activity);
        pathView.setTextSize(11);
        pathView.setSingleLine(true);
        pathView.setEllipsize(android.text.TextUtils.TruncateAt.START);
        pathView.setTextColor(color(R.color.ink3));
        pathView.setPadding(0, dp(6), 0, dp(4));
        column.addView(pathView);

        hintView = new TextView(activity);
        hintView.setTextSize(12);
        hintView.setTextColor(color(R.color.ink3));
        hintView.setPadding(0, dp(12), 0, 0);
        hintView.setText("尚未选择目录。\n全盘权限不可用时，可在此挑选一个目录只读浏览。");
        column.addView(hintView);

        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return entries.size();
            }

            @Override
            public SafEntry getItem(int position) {
                return entries.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                return buildRow(entries.get(position));
            }
        };

        listView = new ListView(activity);
        listView.setAdapter(adapter);
        listView.setDividerHeight(0);
        listView.setVisibility(View.GONE);
        column.addView(listView, new LinearLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        listView.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, View view,
                                    int position, long id) {
                SafEntry entry = entries.get(position);
                if (entry.directory) {
                    open(entry.documentId, entry.name);
                } else {
                    openFile(entry);
                }
            }
        });

        String saved = prefs.getString(KEY_TREE, null);
        if (saved != null) {
            treeUri = Uri.parse(saved);
        }
    }

    public boolean isVisible() {
        return visible;
    }

    public void show() {
        visible = true;
        boolean wasHidden = page.getVisibility() != View.VISIBLE;
        page.setVisibility(View.VISIBLE);
        if (wasHidden) {
            Ui.fadeIn(page);
        }
        if (treeUri == null) {
            stack.clear();
            entries.clear();
            adapter.notifyDataSetChanged();
            pathView.setText("");
            listView.setVisibility(View.GONE);
            hintView.setVisibility(View.VISIBLE);
        } else if (stack.isEmpty()) {
            hintView.setVisibility(View.GONE);   // 已有目录，别还挂着「尚未选择目录」的旧文案
            open(DocumentsContract.getTreeDocumentId(treeUri), "所选目录");
        } else {
            hintView.setVisibility(View.GONE);
            load(stack.get(stack.size() - 1)[0]);
        }
    }

    public void hide() {
        visible = false;
        page.setVisibility(View.GONE);
    }

    /** 返回键处理：子目录逐级上退，根目录则关闭页面 */
    public boolean handleBack() {
        if (stack.size() > 1) {
            stack.remove(stack.size() - 1);
            load(stack.get(stack.size() - 1)[0]);
            return true;
        }
        hide();
        return true;
    }

    public void onTreePicked(Uri uri) {
        if (uri == null) {
            shell.toast("未选择目录");
            return;
        }
        try {
            activity.getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception ignored) {
            // 部分来源不支持持久授权，仅本次有效
        }
        treeUri = uri;
        prefs.edit().putString(KEY_TREE, uri.toString()).apply();
        stack.clear();
        open(DocumentsContract.getTreeDocumentId(uri), "所选目录");
    }

    private void open(String documentId, String name) {
        stack.add(new String[]{documentId, name});
        load(documentId);
    }

    private void load(final String documentId) {
        if (treeUri == null) {
            return;
        }
        final int generation = ++loadGeneration;
        final Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId);
        final ContentResolver resolver = activity.getContentResolver();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<SafEntry> result = new ArrayList<>();
                String message = null;
                Cursor cursor = null;
                try {
                    cursor = resolver.query(children, new String[]{
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            DocumentsContract.Document.COLUMN_MIME_TYPE,
                            DocumentsContract.Document.COLUMN_SIZE,
                            DocumentsContract.Document.COLUMN_LAST_MODIFIED}, null, null, null);
                    while (cursor != null && cursor.moveToNext()) {
                        String mime = cursor.getString(2);
                        boolean directory = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime);
                        result.add(new SafEntry(cursor.getString(0), cursor.getString(1), mime,
                                directory, cursor.getLong(3), cursor.getLong(4)));
                    }
                } catch (Exception e) {
                    message = "读取目录失败，请重新选择";
                } finally {
                    if (cursor != null) {
                        cursor.close();
                    }
                }
                final String error = message;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        // 连续点击不同目录时只认最后一次请求的结果
                        if (generation != loadGeneration) {
                            return;
                        }
                        applyLoaded(result, error);
                    }
                });
            }
        }, "lanjuan-saf-load").start();
    }

    private void applyLoaded(List<SafEntry> result, String error) {
        if (error != null) {
            stack.clear();
            entries.clear();
            treeUri = null;
            prefs.edit().remove(KEY_TREE).apply();
            adapter.notifyDataSetChanged();
            pathView.setText("");
            listView.setVisibility(View.GONE);
            hintView.setVisibility(View.VISIBLE);
            hintView.setText("尚未选择目录。\n全盘权限不可用时，可在此挑选一个目录只读浏览。");
            shell.toast(error);
            return;
        }
        Collections.sort(result, new Comparator<SafEntry>() {
            @Override
            public int compare(SafEntry a, SafEntry b) {
                if (a.directory != b.directory) {
                    return a.directory ? -1 : 1;
                }
                return names.compare(a.name, b.name);
            }
        });
        entries.clear();
        entries.addAll(result);
        adapter.notifyDataSetChanged();

        StringBuilder path = new StringBuilder();
        for (int i = 0; i < stack.size(); i++) {
            if (i > 0) {
                path.append(" / ");
            }
            path.append(stack.get(i)[1]);
        }
        pathView.setText(path);
        boolean empty = entries.isEmpty();
        listView.setVisibility(empty ? View.GONE : View.VISIBLE);
        hintView.setVisibility(empty ? View.VISIBLE : View.GONE);
        hintView.setText("此目录下没有可显示的条目");
        listView.setSelection(0);
    }

    private void openFile(final SafEntry entry) {
        Uri uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, entry.documentId);
        String mime = entry.mime == null || entry.mime.isEmpty() ? "*/*" : entry.mime;
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(uri, mime);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(intent);
        } catch (Exception e) {
            shell.toast("没有可打开此文件的程序");
        }
    }

    private View buildRow(SafEntry entry) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(11), 0, dp(11));

        FrameLayout iconHost = new FrameLayout(activity);
        int size = dp(40);
        FileKind kind = entry.directory ? FileKind.FOLDER
                : TypeRegistry.kindOfExtension(TypeRegistry.extensionOf(entry.name));
        int iconColor = TypeRegistry.colorOf(kind);
        iconHost.setBackground(Ui.roundRect(activity,
                Ui.blend(iconColor, color(R.color.paper), 0.90f), 10, 0, 0));
        iconHost.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        if (entry.directory) {
            ImageView folder = new ImageView(activity);
            folder.setImageResource(R.drawable.ic_folder);
            Ui.tint(folder, iconColor);
            folder.setPadding(dp(8), dp(8), dp(8), dp(8));
            iconHost.addView(folder, new FrameLayout.LayoutParams(size, size));
        } else {
            TextView badge = new TextView(activity);
            badge.setTextSize(11);
            badge.setGravity(Gravity.CENTER);
            badge.setSingleLine(true);
            String ext = TypeRegistry.extensionOf(entry.name).toUpperCase(Locale.ROOT);
            // 与文件页 / 分类页的后缀徽标同一口径：最多四个字符，40dp 的方框才容得下
            badge.setText(ext.isEmpty() ? "·" : ext.length() <= 4 ? ext : ext.substring(0, 4));
            badge.setTextColor(iconColor);
            iconHost.addView(badge, new FrameLayout.LayoutParams(size, size));
        }
        row.addView(iconHost);

        LinearLayout text = new LinearLayout(activity);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setPadding(dp(12), 0, 0, 0);
        TextView name = new TextView(activity);
        name.setText(entry.name);
        name.setTextSize(14);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        name.setTextColor(color(R.color.ink));
        text.addView(name);
        TextView meta = new TextView(activity);
        meta.setTextSize(11);
        meta.setTextColor(color(R.color.ink3));
        meta.setText(entry.directory ? "文件夹" : Format.size(entry.size));
        text.addView(meta);
        row.addView(text, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return row;
    }

    private static final class SafEntry {
        final String documentId;
        final String name;
        final String mime;
        final boolean directory;
        final long size;
        final long modified;

        SafEntry(String documentId, String name, String mime, boolean directory,
                 long size, long modified) {
            this.documentId = documentId;
            this.name = name == null ? "" : name;
            this.mime = mime;
            this.directory = directory;
            this.size = size;
            this.modified = modified;
        }
    }

    private int dp(float value) {
        return Ui.dp(activity, value);
    }

    private int color(int id) {
        return activity.getResources().getColor(id);
    }
}
