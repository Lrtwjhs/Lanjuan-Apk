package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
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
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class DirPicker {

    public interface Listener {
        void onPicked(File dir);
    }

    private DirPicker() {
    }

    public static void show(final Activity activity, String title, File start,
                            final Listener listener) {
        final File[] current = {start};
        final List<File> dirs = new ArrayList<>();
        final List<StorageRoots.Root> roots = StorageRoots.list(activity);

        int pad = Ui.dp(activity, 16);
        LinearLayout box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(pad, Ui.dp(activity, 6), pad, 0);

        final TextView pathView = new TextView(activity);
        pathView.setTextSize(11);
        pathView.setSingleLine(true);
        pathView.setEllipsize(android.text.TextUtils.TruncateAt.START);
        pathView.setTextColor(activity.getResources().getColor(R.color.ink3));
        pathView.setText(start == null ? "" : start.getAbsolutePath());
        box.addView(pathView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return dirs.size() + 1;
            }

            @Override
            public Object getItem(int position) {
                return position == 0 ? null : dirs.get(position - 1);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView row = convertView instanceof TextView
                        ? (TextView) convertView : new TextView(activity);
                row.setTextSize(14);
                row.setSingleLine(true);
                row.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
                row.setPadding(Ui.dp(activity, 4), Ui.dp(activity, 11),
                        Ui.dp(activity, 4), Ui.dp(activity, 11));
                if (position == 0) {
                    row.setText("↑ 上一级");
                    row.setTextColor(activity.getResources().getColor(R.color.jade));
                } else {
                    row.setText(dirs.get(position - 1).getName());
                    row.setTextColor(activity.getResources().getColor(R.color.ink));
                }
                return row;
            }
        };

        final ListView list = new ListView(activity);
        list.setAdapter(adapter);
        list.setDividerHeight(0);
        box.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 280)));

        LinearLayout actions = new LinearLayout(activity);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(0, Ui.dp(activity, 10), 0, 0);

        TextView newFolder = new TextView(activity);
        newFolder.setText("新建文件夹");
        newFolder.setTextSize(12);
        newFolder.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 7),
                Ui.dp(activity, 12), Ui.dp(activity, 7));
        Ui.styleChip(newFolder, false);
        actions.addView(newFolder);

        TextView pick = new TextView(activity);
        pick.setText("选此目录");
        pick.setTextSize(12);
        pick.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 7),
                Ui.dp(activity, 14), Ui.dp(activity, 7));
        Ui.styleChip(pick, true);
        LinearLayout.LayoutParams pickParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        pickParams.setMarginStart(Ui.dp(activity, 8));
        actions.addView(pick, pickParams);
        box.addView(actions);

        TextView heading = new TextView(activity);
        heading.setText(title);
        heading.setTextSize(16);
        heading.setTextColor(activity.getResources().getColor(R.color.ink));
        heading.setTypeface(android.graphics.Typeface.create(
                "serif", android.graphics.Typeface.NORMAL));
        heading.setGravity(Gravity.CENTER);
        heading.setSingleLine(true);
        heading.setPadding(Ui.dp(activity, 20), Ui.dp(activity, 18),
                Ui.dp(activity, 20), Ui.dp(activity, 12));

        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setCustomTitle(heading)
                .setView(box)
                .setNegativeButton("取消", null)
                .create();

        final Runnable reload = new Runnable() {
            @Override
            public void run() {
                File dir = current[0];
                if (dir == null) {
                    return;
                }
                pathView.setText(dir.getAbsolutePath());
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
                list.setSelection(0);
            }
        };

        list.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(android.widget.AdapterView<?> parent, View view,
                                    int position, long id) {
                if (position > 0) {
                    current[0] = dirs.get(position - 1);
                    reload.run();
                    return;
                }
                File parentDir = current[0] == null ? null : current[0].getParentFile();
                if (parentDir != null && withinRoots(parentDir, roots)
                        && parentDir.isDirectory() && parentDir.canRead()) {
                    current[0] = parentDir;
                    reload.run();
                }
            }
        });

        newFolder.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (current[0] == null) {
                    return;
                }
                Dialogs.input(activity, "新建文件夹", "新建文件夹", "文件夹名称",
                        new Dialogs.InputHandler() {
                            @Override
                            public boolean onInput(String text) {
                                String name = text.trim();
                                if (name.isEmpty() || name.indexOf('/') >= 0) {
                                    Ui.toast(activity, "名称无效");
                                    return false;
                                }
                                File target = new File(current[0], name);
                                if (target.exists()) {
                                    Ui.toast(activity, "同名文件夹已存在");
                                    return false;
                                }
                                final File created = target;
                                new Thread(new Runnable() {
                                    @Override
                                    public void run() {
                                        final boolean ok = created.mkdirs();
                                        if (ok) {
                                            IndexStore index = IndexStore.get(activity);
                                            index.addSubtree(created);
                                            index.persist();
                                        }
                                        activity.runOnUiThread(new Runnable() {
                                            @Override
                                            public void run() {
                                                if (ok) {
                                                    reload.run();
                                                } else {
                                                    Ui.toast(activity, "新建失败，可能无权限");
                                                }
                                            }
                                        });
                                    }
                                }, "lanjuan-mkdir").start();
                                return true;
                            }
                        });
            }
        });

        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (current[0] == null) {
                    Ui.toast(activity, "尚未选择目录");
                    return;
                }
                dialog.dismiss();
                listener.onPicked(current[0]);
            }
        });

        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override
            public void onShow(DialogInterface d) {
                reload.run();
            }
        });
        dialog.show();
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
}
