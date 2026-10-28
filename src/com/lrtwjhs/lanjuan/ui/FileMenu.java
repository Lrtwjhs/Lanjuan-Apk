package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;

import com.lrtwjhs.lanjuan.core.FileEntry;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 文件 / 文件夹的操作菜单，供文件页、分类页、搜索页共用，保证长按弹出同一套动作。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class FileMenu {

    public interface Host {
        /** 打开该项：文件走系统打开，目录则进入该目录 */
        void onOpen(FileEntry entry);

        /** 打开指定目录（「所在目录」与上级跳转） */
        void onOpenFolder(String path);

        /** 操作完成后的刷新 */
        void onChanged();
    }

    private FileMenu() {
    }

    public static void show(final Activity activity, final FileEntry entry, final Host host) {
        show(activity, entry, host, null, null);
    }

    /** extraLabel 非空时在末尾追加一项动作（文件页用于保留「选择」入口） */
    public static void show(final Activity activity, final FileEntry entry, final Host host,
                            final String extraLabel, final Runnable extraAction) {
        final String[] actions = extraLabel == null
                ? new String[]{"打开", "重命名", "复制", "移动", "删除", "所在目录", "详细信息", "分享"}
                : new String[]{"打开", "重命名", "复制", "移动", "删除", "所在目录", "详细信息", "分享", extraLabel};

        Dialogs.choose(activity, entry.name, actions, -1, new Dialogs.Chooser() {
            @Override
            public void onChosen(int index) {
                final File file = new File(entry.path);
                if (index != 0 && index != 5 && !file.exists()) {
                    Ui.toast(activity, "文件已不存在，请刷新索引");
                    return;
                }
                if (index == 0) {
                    host.onOpen(entry);
                } else if (index == 1) {
                    FileOps.rename(activity, entry, new FileOps.Done() {
                        @Override
                        public void onDone() {
                            host.onChanged();
                        }
                    });
                } else if (index == 2 || index == 3) {
                    transfer(activity, file, index == 3, host);
                } else if (index == 4) {
                    List<File> files = new ArrayList<>();
                    files.add(file);
                    FileOps.delete(activity, files, new FileOps.Done() {
                        @Override
                        public void onDone() {
                            host.onChanged();
                        }
                    });
                } else if (index == 5) {
                    host.onOpenFolder(entry.parentPath());
                } else if (index == 6) {
                    FileInfo.show(activity, file);
                } else if (extraLabel != null && index == actions.length - 1) {
                    // 末尾追加项：「分享」恒为倒数第二项，不能写死下标 7
                    extraAction.run();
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
