package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.os.Process;

import com.lrtwjhs.lanjuan.core.FolderSize;

import java.io.File;

/**
 * 文件夹体积的两段式填充，文件详情卡与回收站单条卡共用。
 *
 * <p>第一段在 UI 线程带 {@link #BUDGET_MS} 预算当场算：普通文件夹（几十到几千项）几毫秒就完，
 * 数字和弹窗同一帧出现；预算用尽说明是几万文件的大目录，才落到第二段——后台低优先级线程
 * 接着算，先占位「计算中…」，算完回 UI 线程回填，弹窗关掉立刻中止。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
final class FolderSizeFill {

    /** 第一段预算：10ms 比一帧（16.7ms）还短，用户看不到「计算中」 */
    private static final long BUDGET_MS = 10;

    /** 未算出前的占位文案 */
    static final String PENDING = "计算中…";

    /** 目录读不动时的文案 */
    static final String UNREADABLE = "无法读取";

    /** 弹窗是否还开着——后台任务据此判断值不值得算完 */
    interface Alive {
        boolean isOpen();
    }

    /** 结果回填：调用方各自决定往哪个控件写什么格式 */
    interface Sink {
        void apply(FolderSize.Result result);
    }

    private FolderSizeFill() {
    }

    static void fill(final Activity activity, final File folder, final Alive alive,
                     final Sink sink) {
        FolderSize.Result quick = FolderSize.measure(folder, FolderSize.deadline(BUDGET_MS));
        if (!quick.cancelled) {
            sink.apply(quick);
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                // 后台优先级：扫描大目录时把 CPU / IO 让给界面，宁可算慢一点
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                final FolderSize.Result result = FolderSize.measure(folder, new FolderSize.Probe() {
                    @Override
                    public boolean cancelled() {
                        return !alive.isOpen();
                    }
                });
                if (result.cancelled || !alive.isOpen()) {
                    return;
                }
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        sink.apply(result);
                    }
                });
            }
        }, "lanjuan-folder-size").start();
    }
}
