package com.lrtwjhs.lanjuan.core;

/**
 * 文件大类：用于分类页、类型筛选与图标配色。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public enum FileKind {
    FOLDER("文件夹"),
    IMAGE("图片"),
    VIDEO("视频"),
    AUDIO("音频"),
    DOCUMENT("文档"),
    ARCHIVE("压缩包"),
    APK("安装包"),
    CODE("代码"),
    OTHER("其他");

    public final String label;

    FileKind(String label) {
        this.label = label;
    }
}
