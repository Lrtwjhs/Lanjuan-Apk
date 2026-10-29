package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;

import com.lrtwjhs.lanjuan.core.FileEntry;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 文件 / 文件夹的操作菜单，文件页、分类详情页、搜索页共用同一套动作。
 *
 * 手势分流由调用方负责，三页统一为：
 * 文件夹 —— 单击进入下一级，长按弹此菜单；
 * 文件   —— 单击弹此菜单，长按进多选（底部 SelectionBar）。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class FileMenu {

    public interface Host {
        /** 打开该项：文件走系统打开，目录则进入该目录 */
        void onOpen(FileEntry entry);

        /** 打开指定目录（「回到所在目录」跳转） */
        void onOpenFolder(String path);

        /** 操作完成后的刷新 */
        void onChanged();

        /** 「全选」：选中该文件夹本身及其全部内容，并触发多选状态栏（仅目录菜单可见） */
        void onSelectAll(FileEntry entry);
    }

    /** 通用动作（文件与目录共用） */
    private static final String[] ACTIONS = {
            "打开", "重命名", "复制", "移动", "删除", "详细信息", "回到所在目录", "复制路径", "分享"};

    private FileMenu() {
    }

    public static void show(final Activity activity, final FileEntry entry, final Host host) {
        // 目录菜单在「重命名」之后插入「全选」；文件菜单不含此项
        final String[] items;
        if (entry.directory) {
            items = new String[]{
                    "打开", "重命名", "全选", "复制", "移动", "删除", "详细信息", "回到所在目录", "复制路径", "分享"};
        } else {
            items = ACTIONS;
        }
        Dialogs.choose(activity, entry.name, items, -1, new Dialogs.Chooser() {
            @Override
            public void onChosen(int index) {
                final File file = new File(entry.path);
                // 「回到所在目录」「复制路径」不依赖文件存在（路径字符串本身有效），跳过存在性检查
                boolean skipCheck = "回到所在目录".equals(items[index]) || "复制路径".equals(items[index]);
                if (!skipCheck && !file.exists()) {
                    Ui.toast(activity, "文件已不存在，请刷新索引");
                    return;
                }
                String action = items[index];
                if ("打开".equals(action)) {
                    host.onOpen(entry);
                } else if ("重命名".equals(action)) {
                    FileOps.rename(activity, entry, new FileOps.Done() {
                        @Override
                        public void onDone() {
                            host.onChanged();
                        }
                    });
                } else if ("全选".equals(action)) {
                    host.onSelectAll(entry);
                } else if ("复制".equals(action) || "移动".equals(action)) {
                    transfer(activity, file, "移动".equals(action), host);
                } else if ("删除".equals(action)) {
                    List<File> files = new ArrayList<>();
                    files.add(file);
                    FileOps.delete(activity, files, new FileOps.Done() {
                        @Override
                        public void onDone() {
                            host.onChanged();
                        }
                    });
                } else if ("详细信息".equals(action)) {
                    FileInfo.show(activity, file);
                } else if ("回到所在目录".equals(action)) {
                    host.onOpenFolder(entry.parentPath());
                } else if ("复制路径".equals(action)) {
                    ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) {
                        cm.setPrimaryClip(ClipData.newPlainText("path", entry.path));
                    }
                    Ui.toast(activity, "已复制完整路径");
                } else {
                    if (entry.directory) {
                        Ui.toast(activity, "文件夹无法分享");
                    } else {
                        FileOps.share(activity, file);
                    }
                }
            }
        });
    }

    private static void transfer(final Activity activity, final File file, final boolean move,
                                 final Host host) {
        File start = file.getParentFile();
        if (start == null || !start.isDirectory()) {
            Ui.toast(activity, "无法定位所在目录");
            return;
        }
        DirPicker.show(activity, move ? "移动到" : "复制到", start, new DirPicker.Listener() {
            @Override
            public void onPicked(File dir) {
                if (file.isDirectory() && FileOps.isInside(dir, file)) {
                    Ui.toast(activity, "不能复制或移动到自身目录内");
                    return;
                }
                List<File> files = new ArrayList<>();
                files.add(file);
                FileOps.transfer(activity, files, dir, move, new FileOps.Done() {
                    @Override
                    public void onDone() {
                        host.onChanged();
                    }
                });
            }
        });
    }
}
