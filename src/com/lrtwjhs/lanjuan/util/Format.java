package com.lrtwjhs.lanjuan.util;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * 数值与时间的统一格式化（纯 Java，可桌面测试）。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class Format {

    private static final String[] SIZE_UNITS = {"B", "KB", "MB", "GB", "TB"};

    /**
     * 列表每行都要格式化一次时间，{@link SimpleDateFormat} 的构造（解析 pattern）是主要开销，
     * 按线程复用即可。时区在每次取用时刷新——系统改时区后仍要立刻跟手。
     */
    private static final ThreadLocal<SimpleDateFormat> TIME = format("HH:mm");
    private static final ThreadLocal<SimpleDateFormat> DAY = format("yyyy-MM-dd");
    private static final ThreadLocal<SimpleDateFormat> MINUTE = format("yyyy-MM-dd HH:mm");
    private static final ThreadLocal<SimpleDateFormat> SECOND = format("yyyy-MM-dd HH:mm:ss");

    private Format() {
    }

    private static ThreadLocal<SimpleDateFormat> format(final String pattern) {
        return new ThreadLocal<SimpleDateFormat>() {
            @Override
            protected SimpleDateFormat initialValue() {
                return new SimpleDateFormat(pattern, Locale.US);
            }
        };
    }

    /** 取本线程的格式化器并同步到设备当前时区 */
    private static SimpleDateFormat current(ThreadLocal<SimpleDateFormat> holder) {
        SimpleDateFormat formatter = holder.get();
        TimeZone zone = TimeZone.getDefault();
        if (!zone.equals(formatter.getTimeZone())) {
            formatter.setTimeZone(zone);
        }
        return formatter;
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
        return current(MINUTE).format(new Date(millis));
    }

    public static String date(long millis) {
        return current(DAY).format(new Date(millis));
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
            return "今天 " + current(TIME).format(new Date(millis));
        }
        // 用日历回退一天而不是减 24 小时：夏令时切换当天仍是「昨天」
        calendar.add(Calendar.DAY_OF_YEAR, -1);
        if (millis >= calendar.getTimeInMillis()) {
            return "昨天 " + current(TIME).format(new Date(millis));
        }
        return date(millis);
    }

    /** 2026-10-26 21:03:11 */
    public static String fullTime(long millis) {
        return current(SECOND).format(new Date(millis));
    }
}
