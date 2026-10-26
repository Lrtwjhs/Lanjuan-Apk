package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;

/**
 * 统一的对话框封装：单选项与信息提示。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class Dialogs {

    public interface Chooser {
        void onChosen(int index);
    }

    private Dialogs() {
    }

    /** 单选列表，checked 为当前项（-1 表示无） */
    public static void choose(Activity activity, String title, String[] items, int checked,
                              final Chooser chooser) {
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setSingleChoiceItems(items, checked, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        dialog.dismiss();
                        chooser.onChosen(which);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    public static void message(Activity activity, String title, String text) {
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(text)
                .setPositiveButton("知道了", null)
                .show();
    }
}
