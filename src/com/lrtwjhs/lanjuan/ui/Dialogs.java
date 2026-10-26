package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;

/**
 * 统一的对话框封装：单项选择、文字输入、确认与信息提示。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class Dialogs {

    public interface Chooser {
        void onChosen(int index);
    }

    /** 返回 true 表示输入有效并关闭对话框，false 则保留对话框 */
    public interface InputHandler {
        boolean onInput(String text);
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

    public static void confirm(Activity activity, String title, String text, String positive,
                               final Runnable action) {
        new AlertDialog.Builder(activity)
                .setTitle(title)
                .setMessage(text)
                .setPositiveButton(positive, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        action.run();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** 单行文字输入，确定后走校验回调 */
    public static void input(Activity activity, String title, String initial, String hint,
                             final InputHandler handler) {
        final EditText edit = new EditText(activity);
        edit.setSingleLine(true);
        edit.setText(initial);
        edit.setHint(hint);
        edit.setSelection(edit.getText().length());

        int pad = Ui.dp(activity, 20);
        FrameLayout box = new FrameLayout(activity);
        box.setPadding(pad, Ui.dp(activity, 6), pad, 0);
        box.addView(edit, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("确定", null)
                .setNegativeButton("取消", null)
                .create();
        dialog.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override
            public void onShow(DialogInterface d) {
                dialog.getButton(DialogInterface.BUTTON_POSITIVE)
                        .setOnClickListener(new View.OnClickListener() {
                            @Override
                            public void onClick(View v) {
                                if (handler.onInput(edit.getText().toString())) {
                                    dialog.dismiss();
                                }
                            }
                        });
                edit.requestFocus();
                InputMethodManager imm = (InputMethodManager) activity
                        .getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null) {
                    imm.showSoftInput(edit, InputMethodManager.SHOW_IMPLICIT);
                }
            }
        });
        dialog.show();
    }
}
