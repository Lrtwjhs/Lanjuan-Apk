package com.lrtwjhs.lanjuan.core;

import java.util.List;

/**
 * 一条命中结果：记录相关度得分、命中方式与需要高亮的字符区间。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class SearchHit {

    public final FileEntry entry;
    public final int score;
    public final List<int[]> ranges;
    public final boolean viaPinyin;
    public final boolean viaPath;
    /**
     * 常开文件权重：只在相关度<b>同分</b>时决定先后，不并入 {@link #score}。
     * 相邻档位最小只差 2（首字母 62 与全拼 60），任何并入都会让低档压过高档。
     */
    public final int boost;

    public SearchHit(FileEntry entry, int score, List<int[]> ranges,
                     boolean viaPinyin, boolean viaPath) {
        this(entry, score, ranges, viaPinyin, viaPath, 0);
    }

    public SearchHit(FileEntry entry, int score, List<int[]> ranges,
                     boolean viaPinyin, boolean viaPath, int boost) {
        this.entry = entry;
        this.score = score;
        this.ranges = ranges;
        this.viaPinyin = viaPinyin;
        this.viaPath = viaPath;
        this.boost = boost;
    }

    /** 命中理由，用于列表右侧的淡色说明 */
    public String reason() {
        if (viaPinyin) {
            return "首字母";
        }
        if (viaPath) {
            return "路径命中";
        }
        return "";
    }
}
