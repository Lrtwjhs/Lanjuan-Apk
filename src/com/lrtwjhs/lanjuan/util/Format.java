package com.lrtwjhs.lanjuan.util;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/**
 * 数值与时间的统一格式化（纯 Java，可桌面测试）。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class Format {

    private static final String[] SIZE_UNITS = {"B", "KB", "MB", "GB", "TB"};

    private Format() {
    }

    /** 1.2 MB 这类紧凑写法；小于 1KB 时直接给出字节数 */
    public static String size(long bytes) {
        if (bytes < 0) {
            return "—";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        double value = bytes;
        int unit = 0;
        while (value >= 1024 && unit < SIZE_UNITS.length - 1) {
            value /= 1024;
            unit++;
        }
        if (value >= 100) {
            return String.format(Locale.US, "%.0f %s", value, SIZE_UNITS[unit]);
        }
        if (value >= 10) {
            return String.format(Locale.US, "%.1f %s", value, SIZE_UNITS[unit]);
        }
        return String.format(Locale.US, "%.2f %s", value, SIZE_UNITS[unit]);
    }

    /** 1250 → 1,250：条目数这类大数字加千分位，扫一眼就能读 */
    public static String number(long value) {
        return String.format(Locale.US, "%,d", value);
    }

    public static String dateTime(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(millis));
    }

    public static String date(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(millis));
    }

    /** 列表里的相对时间：今天 14:20 / 昨天 / 2026-09-01 */
    public static String relativeTime(long millis, long now) {
        // 以设备本地时区的当天零点为界；旧写法写死 UTC+8，出境或改时区后「今天/昨天」会整体错位
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(now);
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        long startOfToday = calendar.getTimeInMillis();
        if (millis >= startOfToday) {
            return "今天 " + new SimpleDateFormat("HH:mm", Locale.US).format(new Date(millis));
        }
        // 用日历回退一天而不是减 24 小时：夏令时切换当天仍是「昨天」
        calendar.add(Calendar.DAY_OF_YEAR, -1);
        if (millis >= calendar.getTimeInMillis()) {
            return "昨天 " + new SimpleDateFormat("HH:mm", Locale.US).format(new Date(millis));
        }
        return date(millis);
    }

    /** 2026-10-26 21:03:11 */
    public static String fullTime(long millis) {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(new Date(millis));
    }
}
