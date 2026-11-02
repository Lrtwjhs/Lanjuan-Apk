package com.lrtwjhs.lanjuan.data;

/**
 * 应用在用户存储上自建的内部目录名（单一来源）。
 *
 * <p>这两个目录不是用户数据：索引不收录（点开头目录），目录选择器本来就不列，
 * 但<b>「显示隐藏文件」打开后它们会真的出现在文件页列表里</b>。用户一旦进去删改，
 * 回收站记录立刻与实际脱节——文件被移走、或被再删一次嵌进二级回收站
 * {@code .lanjuan_trash/.lanjuan_trash}，而面板条目还在，放回时只会得到
 * 「文件已不在回收站」。所以浏览侧要显式把它们当不存在，无论隐藏开关怎么设。
 *
 * <p>名字集中在这里，是为了让「改名时漏掉一处」不再可能：Trash 与 LocalBrowser 都引这里。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class AppDirs {

    /** 回收站：与源同卷，删除就是把文件 rename 进来（不搬字节） */
    public static final String TRASH = ".lanjuan_trash";
    /** 彻底删除的两段式暂存区：先全部改名进来，全都搬得动才真删 */
    public static final String STAGING = ".lanjuan_txn";

    /** 名字是否就是内部目录 */
    public static boolean isInternal(String name) {
        return TRASH.equals(name) || STAGING.equals(name);
    }

    /** 路径是否落在内部目录内（含暂存区下的时间戳子目录） */
    public static boolean isInternalPath(String path) {
        if (path == null || path.isEmpty()) {
            return false;
        }
        return path.contains("/" + TRASH + "/") || path.endsWith("/" + TRASH)
                || path.contains("/" + STAGING + "/") || path.endsWith("/" + STAGING);
    }

    private AppDirs() {
    }
}
