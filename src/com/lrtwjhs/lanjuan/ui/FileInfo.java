package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;

import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.util.Format;

import java.util.Locale;

/**
 * 文件信息弹窗：类型、大小、时间与路径。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class FileInfo {

    private FileInfo() {
    }

    public static void show(Activity activity, FileEntry entry) {
        StringBuilder info = new StringBuilder();
        info.append("类型：").append(entry.kind().label);
        if (!entry.directory && !entry.ext.isEmpty()) {
            info.append("（").append(entry.ext.toUpperCase(Locale.US)).append("）");
        }
        info.append("\n大小：").append(entry.directory ? "—" : Format.size(entry.size));
        info.append("\n修改时间：").append(Format.fullTime(entry.modified));
        info.append("\n所在目录：").append(entry.parentPath());
        info.append("\n完整路径：").append(entry.path);
        Dialogs.message(activity, entry.name, info.toString());
    }
}
