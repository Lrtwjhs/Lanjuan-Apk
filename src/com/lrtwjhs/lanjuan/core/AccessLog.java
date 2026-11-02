package com.lrtwjhs.lanjuan.core;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 常开文件记录（frecency）：记「打开过」的文件，检索同分时给它们靠前的位置。
 *
 * <p>定位很克制：<b>不参与相关度分数</b>。相邻档位最小只差 2 分（拼音首字母 62 与
 * 全拼 60），任何加分都会让「刚打开过的全拼命中」压过「首字母命中」，把匹配语义搅乱。
 * 所以这里只产出一个同分排序键（0~49），由 {@code SearchEngine} 在 score 相等时才比较。
 *
 * <p>容量固定 2000 条，按插入序淘汰最旧（note 时 remove+put 把该条移到末尾）。
 * 线程安全：note 在主线程、weight 在检索线程，全部 synchronized。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class AccessLog {

    /** 最多记多少条，超出淘汰最久未打开的一条 */
    public static final int MAX_ENTRIES = 2000;

    private static final long HOUR = 60L * 60 * 1000;
    private static final long DAY = 24 * HOUR;

    private static final class Record {
        long lastAccess;
        int count;
    }

    private final LinkedHashMap<String, Record> records = new LinkedHashMap<>();

    /** 记一次打开；同一路径累加次数并刷新时间 */
    public synchronized void note(String path, long now) {
        if (path == null || path.isEmpty()) {
            return;
        }
        Record record = records.remove(path);
        if (record == null) {
            record = new Record();
        }
        record.lastAccess = now;
        if (record.count < 999) {
            record.count++;
        }
        records.put(path, record);
        trim();
    }

    private void trim() {
        Iterator<Map.Entry<String, Record>> it = records.entrySet().iterator();
        while (records.size() > MAX_ENTRIES && it.hasNext()) {
            it.next();
            it.remove();
        }
    }

    /**
     * 同分排序权重：次数主导、新近次之，取值 0~49。
     * 打开 5 次以内每多一次加 5；同一次数下越新越靠前。
     */
    public synchronized int weight(String path, long now) {
        if (path == null) {
            return 0;
        }
        Record record = records.get(path);
        if (record == null) {
            return 0;
        }
        long age = now - record.lastAccess;
        int bucket;
        if (age <= HOUR) {
            bucket = 4;
        } else if (age <= DAY) {
            bucket = 3;
        } else if (age <= 7 * DAY) {
            bucket = 2;
        } else if (age <= 30 * DAY) {
            bucket = 1;
        } else {
            bucket = 0;
        }
        return Math.min(record.count, 9) * 5 + bucket;
    }

    public synchronized int size() {
        return records.size();
    }

    public synchronized void clear() {
        records.clear();
    }

    /** 落盘文本：每行 {@code path \t lastAccess \t count} */
    public synchronized String toText() {
        StringBuilder text = new StringBuilder(records.size() * 48);
        for (Map.Entry<String, Record> entry : records.entrySet()) {
            Record record = entry.getValue();
            text.append(entry.getKey()).append('\t')
                    .append(record.lastAccess).append('\t')
                    .append(record.count).append('\n');
        }
        return text.toString();
    }

    /** 装载：坏行跳过，绝不因一行损坏丢掉整份记录 */
    public synchronized void fromText(String text) {
        records.clear();
        if (text == null || text.isEmpty()) {
            return;
        }
        int from = 0;
        int length = text.length();
        while (from < length) {
            int to = text.indexOf('\n', from);
            if (to < 0) {
                to = length;
            }
            String line = text.substring(from, to);
            from = to + 1;
            if (line.isEmpty()) {
                continue;
            }
            int first = line.indexOf('\t');
            int second = first < 0 ? -1 : line.indexOf('\t', first + 1);
            if (first <= 0 || second < 0) {
                continue;
            }
            try {
                Record record = new Record();
                record.lastAccess = Long.parseLong(line.substring(first + 1, second));
                record.count = Integer.parseInt(line.substring(second + 1));
                records.put(line.substring(0, first), record);
            } catch (NumberFormatException ignored) {
                // 坏行跳过
            }
        }
        trim();
    }
}
