package com.lrtwjhs.lanjuan.core;

import java.util.List;

/**
 * 一条命中结果：记录相关度得分、命中方式与需要高亮的字符区间。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class SearchHit {

    public final FileEntry entry;
    public final int score;
    public final List<int[]> ranges;
    public final boolean viaPinyin;
    public final boolean viaPath;

    public SearchHit(FileEntry entry, int score, List<int[]> ranges,
                     boolean viaPinyin, boolean viaPath) {
        this.entry = entry;
        this.score = score;
        this.ranges = ranges;
        this.viaPinyin = viaPinyin;
        this.viaPath = viaPath;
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
