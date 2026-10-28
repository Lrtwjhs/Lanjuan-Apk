package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.ImageView;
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
 * 视觉与弹窗规范一致——标题居中、路径下置、目录列表、双按钮（取消朱红，执行退墨）。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class DirPicker {

    public interface Listener {
        void onPicked(File dir);
    }

    private DirPicker() {
    }

    public static void show(final Activity activity, final String title, File start,
                            final Listener listener) {
        final File[] current = {start};
        final List<File> dirs = new ArrayList<>();
        final List<StorageRoots.Root> roots = StorageRoots.list(activity);

        final Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCanceledOnTouchOutside(true);
        final Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = window.getAttributes();
            params.dimAmount = 0.45f;
            window.setAttributes(params);
        }

        final LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setBackgroundResource(R.drawable.bg_dialog);
        column.setClipToOutline(true);
        dialog.setContentView(column, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 标题：居中，宋体
        TextView heading = new TextView(activity);
        heading.setText(title);
        heading.setTextSize(16);
        heading.setTextColor(activity.getResources().getColor(R.color.ink));
        heading.setTypeface(Typeface.create("serif", Typeface.NORMAL));
        heading.setGravity(Gravity.CENTER);
        heading.setSingleLine(true);
        // 上下留白相等（原 18/12 不等会让文字偏上），与 Dialogs 的弹窗标题同尺度
        heading.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 16),
                Ui.dp(activity, 22), Ui.dp(activity, 16));
        column.addView(heading, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        column.addView(divider(activity));

        // 当前路径：小字、起首省略，紧贴上方标题
        final TextView pathView = new TextView(activity);
        pathView.setTextSize(11);
        pathView.setSingleLine(true);
        pathView.setEllipsize(android.text.TextUtils.TruncateAt.START);
        pathView.setTextColor(activity.getResources().getColor(R.color.ink3));
        pathView.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 10),
                Ui.dp(activity, 22), Ui.dp(activity, 4));
        pathView.setText(start == null ? "" : start.getAbsolutePath());
        column.addView(pathView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 目录列表：上一级 + 各子目录，48dp 行高，行间不画线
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
                LinearLayout row = (LinearLayout) convertView;
                if (row == null) {
                    row = new LinearLayout(activity);
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setMinimumHeight(Ui.dp(activity, 48));
                    row.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 10),
                            Ui.dp(activity, 22), Ui.dp(activity, 10));

                    ImageView icon = new ImageView(activity);
                    icon.setImageResource(R.drawable.ic_folder);
                    icon.setTag("icon");
                    LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(
                            Ui.dp(activity, 20), Ui.dp(activity, 20));
                    iconParams.setMarginEnd(Ui.dp(activity, 15));
                    row.addView(icon, iconParams);

                    TextView label = new TextView(activity);
                    label.setTextSize(14.5f);
                    label.setSingleLine(true);
                    label.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
                    label.setTag("label");
                    row.addView(label, new LinearLayout.LayoutParams(0,
                            ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                }
                ImageView icon = (ImageView) row.findViewWithTag("icon");
                TextView label = (TextView) row.findViewWithTag("label");
                if (position == 0) {
                    // 上一级给淡玉青底，避免与下方子目录行同形而被淹没
                    row.setBackgroundColor(activity.getResources().getColor(R.color.jadeSoft));
                    icon.setColorFilter(activity.getResources().getColor(R.color.jade));
                    label.setText("↑ 上一级");
                    label.setTextColor(activity.getResources().getColor(R.color.jade));
                } else {
                    row.setBackgroundColor(Color.TRANSPARENT);
                    File dir = dirs.get(position - 1);
                    icon.setColorFilter(activity.getResources().getColor(R.color.ink3));
                    label.setText(dir.getName());
                    label.setTextColor(activity.getResources().getColor(R.color.ink));
                }
                return row;
            }
        };

        final ListView list = new ListView(activity);
        list.setAdapter(adapter);
        list.setDividerHeight(0);
        list.setVerticalScrollBarEnabled(false);
        column.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 264)));

        // 就地新建文件夹：挂在目录列表上方的独立动作行
        LinearLayout newFolder = new LinearLayout(activity);
        newFolder.setOrientation(LinearLayout.HORIZONTAL);
        newFolder.setGravity(Gravity.CENTER_VERTICAL);
        newFolder.setMinimumHeight(Ui.dp(activity, 48));
        newFolder.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 10),
                Ui.dp(activity, 22), Ui.dp(activity, 10));
        ImageView addIcon = new ImageView(activity);
        addIcon.setImageResource(R.drawable.ic_folder_add);
        addIcon.setColorFilter(activity.getResources().getColor(R.color.jade));
        LinearLayout.LayoutParams addIconParams = new LinearLayout.LayoutParams(
                Ui.dp(activity, 20), Ui.dp(activity, 20));
        addIconParams.setMarginEnd(Ui.dp(activity, 15));
        newFolder.addView(addIcon, addIconParams);
        TextView addLabel = new TextView(activity);
        addLabel.setText("新建文件夹");
        addLabel.setTextSize(14.5f);
        addLabel.setTextColor(activity.getResources().getColor(R.color.jade));
        newFolder.addView(addLabel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final Runnable reload = reload(activity, current, dirs, pathView, adapter, list);

        newFolder.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                promptNewFolder(activity, current[0], reload);
            }
        });
        column.addView(newFolder, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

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

        dialog.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            @Override
            public void onShow(android.content.DialogInterface d) {
                reload.run();
            }
        });

        column.addView(divider(activity));

        // 底部双按钮：取消朱红（退路），「选此目录」为执行确认
        // 该按钮自初版即有，改弹窗风格时只换皮肤、不得删并；
        // 此前一度用标题文字（"复制到"）充当按钮，与顶部标题重复，让人以为只是标题而点不下去
        LinearLayout buttons = new LinearLayout(activity);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        buttons.setGravity(Gravity.CENTER_VERTICAL);

        TextView cancel = new TextView(activity);
        cancel.setText("取消");
        cancel.setTextSize(15);
        cancel.setTextColor(activity.getResources().getColor(R.color.vermilion));
        cancel.setGravity(Gravity.CENTER);
        cancel.setPadding(0, Ui.dp(activity, 15), 0, Ui.dp(activity, 15));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        buttons.addView(cancel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        View vsep = new View(activity);
        vsep.setBackgroundColor(activity.getResources().getColor(R.color.lineSoft));
        buttons.addView(vsep, new LinearLayout.LayoutParams(Ui.dp(activity, 1),
                ViewGroup.LayoutParams.MATCH_PARENT));

        TextView confirm = new TextView(activity);
        confirm.setText("选此目录");
        confirm.setTextSize(15);
        confirm.setTextColor(activity.getResources().getColor(R.color.ink));
        confirm.setGravity(Gravity.CENTER);
        confirm.setPadding(0, Ui.dp(activity, 15), 0, Ui.dp(activity, 15));
        confirm.setOnClickListener(new View.OnClickListener() {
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
        buttons.addView(confirm, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        buttons.setMinimumHeight(Ui.dp(activity, 50));
        column.addView(buttons, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        dialog.show();

        int screen = activity.getResources().getDisplayMetrics().widthPixels;
        int width = Math.min(Ui.dp(activity, 400), screen - Ui.dp(activity, 48));
        if (window != null) {
            window.setLayout(width, WindowManager.LayoutParams.WRAP_CONTENT);
        }
    }

    private static Runnable reload(final Activity activity, final File[] current,
                                   final List<File> dirs, final TextView pathView,
                                   final BaseAdapter adapter, final ListView list) {
        return new Runnable() {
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
    }

    private static void promptNewFolder(final Activity activity, final File current,
                                        final Runnable after) {
        if (current == null) {
            return;
        }
        Dialogs.input(activity, "新建文件夹", "新建文件夹", "文件夹名称", FileOps.NAME_MAX,
                new Dialogs.InputHandler() {
                    @Override
                    public boolean onInput(String text) {
                        String name = text.trim();
                        if (name.isEmpty() || name.indexOf('/') >= 0) {
                            Ui.toast(activity, "名称无效");
                            return false;
                        }
                        File target = new File(current, name);
                        if (target.exists()) {
                            Ui.toast(activity, "同名文件夹已存在");
                            return false;
                        }
                        new Thread(new Runnable() {
                            @Override
                            public void run() {
                                final boolean ok = target.mkdirs();
                                if (ok) {
                                    IndexStore index = IndexStore.get(activity);
                                    index.addSubtree(target);
                                    index.persist();
                                }
                                activity.runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (ok) {
                                            after.run();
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

    private static View divider(Activity activity) {
        View v = new View(activity);
        v.setBackgroundColor(activity.getResources().getColor(R.color.lineSoft));
        v.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 1)));
        return v;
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
