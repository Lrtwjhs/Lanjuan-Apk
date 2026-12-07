package com.lrtwjhs.lanjuan;

import java.util.Calendar;

/**
 * 版本信息：build.ps1 从这里读取版本号与版本码。
 * 本项目为原生 Java Android 应用，不依赖 Gradle。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class BuildInfo {
    public static final String APP_VER = "1.2.1 Beta";
    public static final int APP_CODE = 12001;
    /** 版权行：年份取系统当前年份，跨年后自动更新，不必改代码 */
    public static final String AUTHOR = "一苇杭之 · Copyright ©"
            + Calendar.getInstance().get(Calendar.YEAR) + " Lrtwjhs";

    private BuildInfo() {
    }
}
