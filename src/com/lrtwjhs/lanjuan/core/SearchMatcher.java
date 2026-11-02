package com.lrtwjhs.lanjuan.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;

/**
 * 搜索匹配器：五种模式共用一套打分与高亮逻辑。
 *
 * 打分上限：完全同名 100、前缀 85、包含 70、扩展名 55、首字母 40~62、路径 25。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class SearchMatcher {

    private SearchMatcher() {
    }

    /** 单条候选的正则/通配匹配预算：超过即视为该表达式有问题，整次检索收手 */
    private static final long MATCH_BUDGET_NANOS = 15L * 1000 * 1000;

    /** 未命中返回 null */
    public static SearchHit match(SearchQuery query, FileEntry entry) {
        if (query.empty()) {
            return new SearchHit(entry, 0, Collections.<int[]>emptyList(), false, false);
        }
        switch (query.mode) {
            case CONTAINS:
                return containsMatch(query, entry);
            case WILDCARD:
                return wildcardMatch(query, entry);
            case REGEX:
                return regexMatch(query, entry);
            case PINYIN_INITIALS:
                return pinyinMatch(query, entry);
            default:
                return smartMatch(query, entry);
        }
    }

    /**
     * 一条记录在一次检索里的复用上下文。
     * 小写名、小写路径、首字母原本在「每个关键词各算一遍」时被重复计算，
     * 40 万条 × 多个关键词就是上百万次重复；这里每条只算一次，用完即弃。
     */
    private static final class Scan {
        final FileEntry entry;
        final SearchFold nameFold;
        final String lowerName;
        private String lowerPath;
        private boolean pathReady;
        private String initials;
        private boolean initialsReady;
        private String fullPinyin;
        private boolean fullPinyinReady;

        Scan(FileEntry entry) {
            this.entry = entry;
            this.nameFold = SearchFold.of(entry.name);
            this.lowerName = nameFold.text;
        }

        /** 路径只在名字与首字母都没命中时才需要，别提前给每条都拷一遍长串 */
        String path() {
            if (!pathReady) {
                lowerPath = SearchFold.fold(entry.path);
                pathReady = true;
            }
            return lowerPath;
        }

        String initials() {
            if (!initialsReady) {
                initials = PinyinInitials.of(entry.name);
                initialsReady = true;
            }
            return initials;
        }

        /** 全拼与首字母一样按需计算：只有首字母没命中的条目才算，算一次缓存住 */
        String fullPinyin() {
            if (!fullPinyinReady) {
                fullPinyin = PinyinFull.of(entry.name);
                fullPinyinReady = true;
            }
            return fullPinyin;
        }
    }

    private static SearchHit containsMatch(SearchQuery query, FileEntry entry) {
        SearchFold fold = SearchFold.of(entry.name);
        int at = fold.text.indexOf(query.lower);
        if (at < 0) {
            return null;
        }
        int score = fold.text.equals(query.lower) ? 100 : (at == 0 ? 85 : 70);
        List<int[]> ranges = new ArrayList<>();
        addOccurrences(ranges, fold, query.lower);
        return new SearchHit(entry, score, ranges, false, false);
    }

    private static SearchHit wildcardMatch(SearchQuery query, FileEntry entry) {
        if (query.pattern == null) {
            return containsMatch(query, entry);
        }
        if (query.poisoned()) {
            return null;
        }
        SearchFold fold = SearchFold.of(entry.name);
        if (!matchesWithinBudget(query, fold.text)) {
            return null;
        }
        List<int[]> ranges = new ArrayList<>();
        ranges.add(new int[]{0, entry.name.length()});
        return new SearchHit(entry, 90, ranges, false, false);
    }

    private static SearchHit regexMatch(SearchQuery query, FileEntry entry) {
        if (query.pattern == null) {
            return containsMatch(query, entry);
        }
        if (query.poisoned()) {
            return null;
        }
        SearchFold fold = SearchFold.of(entry.name);
        Matcher matcher;
        try {
            matcher = query.pattern.matcher(new DeadlineCharSequence(fold.text));
        } catch (MatchTimeout timeout) {
            return null;
        }
        List<int[]> ranges = new ArrayList<>();
        // 命中判定与高亮范围要分开看：`^`、`\b`、`(?=a)` 这类零长度模式确实匹配，
        // 但匹配区间是空的。旧写法只把「非空区间」当成命中，于是用户搜 `^` 得到「无结果」，
        // 明明每一条都该命中。空区间不算高亮，但必须算命中。
        boolean found = false;
        try {
            while (matcher.find() && ranges.size() < 8) {
                found = true;
                if (matcher.end() > matcher.start()) {
                    ranges.add(originalRange(fold, matcher.start(), matcher.end()));
                }
            }
        } catch (MatchTimeout timeout) {
            query.poison();
            return null;
        }
        if (!found) {
            return null;
        }
        return new SearchHit(entry, 88, ranges, false, false);
    }

    /** 通配与正则统一走预算包装；超时就把表达式标记为有问题，后续候选直接跳过 */
    private static boolean matchesWithinBudget(SearchQuery query, String text) {
        try {
            return query.pattern.matcher(new DeadlineCharSequence(text)).matches();
        } catch (MatchTimeout timeout) {
            query.poison();
            return false;
        }
    }

    /** 折叠串上的区间回映到原文：按簇边界向外取，避免把一个字符高亮成半截 */
    private static int[] originalRange(SearchFold fold, int start, int end) {
        return new int[]{fold.mapStart(start), fold.mapEnd(end - 1)};
    }

    private static SearchHit pinyinMatch(SearchQuery query, FileEntry entry) {
        String letters = query.letters;
        if (letters.isEmpty()) {
            return containsMatch(query, entry);
        }
        String initials = PinyinInitials.of(entry.name);
        if (initials.isEmpty()) {
            return null;
        }
        int score = 0;
        if (initials.equals(letters)) {
            score = 100;
        } else if (initials.startsWith(letters)) {
            score = 78;
        } else if (initials.contains(letters)) {
            score = 58;
        }
        if (score == 0) {
            return null;
        }
        return new SearchHit(entry, score, Collections.<int[]>emptyList(), true, false);
    }

    private static SearchHit smartMatch(SearchQuery query, FileEntry entry) {
        Scan scan = new Scan(entry);
        for (String blocked : query.excluded) {
            if (scoreToken(scan, blocked) > 0) {
                return null;
            }
        }
        if (query.tokens.isEmpty()) {
            return new SearchHit(entry, 1, Collections.<int[]>emptyList(), false, false);
        }
        int total = 0;
        boolean viaPinyin = false;
        boolean viaPath = false;
        List<int[]> ranges = new ArrayList<>();
        String lowerName = scan.lowerName;
        for (String token : query.tokens) {
            int score = scoreToken(scan, token);
            if (score == 0) {
                return null;
            }
            total += score;
            if (lowerName.contains(token)) {
                addOccurrences(ranges, scan.nameFold, token);
            } else {
                String initials = scan.initials();
                if (!initials.isEmpty() && initials.contains(token)) {
                    viaPinyin = true;
                } else if (scan.fullPinyin().contains(token)) {
                    viaPinyin = true;
                } else if (scan.path().contains(token)) {
                    viaPath = true;
                }
            }
        }
        String phrase = query.lower;
        if (lowerName.equals(phrase)) {
            total += 60;
        } else if (lowerName.startsWith(phrase)) {
            total += 30;
        } else if (lowerName.contains(phrase)) {
            total += 15;
        }
        return new SearchHit(entry, total, mergeRanges(ranges), viaPinyin, viaPath);
    }

    /** 单个关键词的得分：文件名 > 扩展名 > 首字母 > 路径 */
    private static int scoreToken(Scan scan, String token) {
        FileEntry entry = scan.entry;
        String lowerName = scan.lowerName;
        if (lowerName.equals(token)) {
            return 100;
        }
        if (lowerName.startsWith(token)) {
            return 85;
        }
        if (lowerName.contains(token)) {
            return 70;
        }
        if (!entry.ext.isEmpty() && entry.ext.equals(token)) {
            return 55;
        }
        String initials = scan.initials();
        if (!initials.isEmpty()) {
            if (initials.equals(token)) {
                return 62;
            }
            if (initials.startsWith(token)) {
                return 52;
            }
            if (initials.contains(token)) {
                return 40;
            }
        }
        // 全拼：档位压在首字母之下、路径之上（输入 zhaopian 命中「照片」这类场景）
        String full = scan.fullPinyin();
        if (!full.isEmpty()) {
            if (full.equals(token)) {
                return 60;
            }
            if (full.startsWith(token)) {
                return 48;
            }
            if (full.contains(token)) {
                return 34;
            }
        }
        if (scan.path().contains(token)) {
            return 25;
        }
        return 0;
    }

    /** 单个关键词的得分（对外保留的便捷入口，内部检索走带上下文的同名逻辑） */
    public static int tokenScore(FileEntry entry, String token) {
        return scoreToken(new Scan(entry), token);
    }

    private static void addOccurrences(List<int[]> ranges, SearchFold fold, String token) {
        if (token.isEmpty() || ranges.size() >= 8) {
            return;
        }
        String lowerName = fold.text;
        int from = 0;
        while (from <= lowerName.length() - token.length() && ranges.size() < 8) {
            int at = lowerName.indexOf(token, from);
            if (at < 0) {
                return;
            }
            ranges.add(originalRange(fold, at, at + token.length()));
            from = at + token.length();
        }
    }

    /** 带预算的字符序列：正则回溯时 charAt 会被高频调用，超时立刻抛出中止 */
    private static final class DeadlineCharSequence implements CharSequence {
        private final String text;
        private final long deadline;
        private int calls;

        DeadlineCharSequence(String text) {
            this(text, System.nanoTime() + MATCH_BUDGET_NANOS);
        }

        DeadlineCharSequence(String text, long deadline) {
            this.text = text;
            this.deadline = deadline;
        }

        @Override
        public int length() {
            return text.length();
        }

        @Override
        public char charAt(int index) {
            if ((++calls & 31) == 0 && System.nanoTime() > deadline) {
                throw new MatchTimeout();
            }
            return text.charAt(index);
        }

        /** 子序列沿用同一个截止时间：lookbehind 等路径会走这里，不能就此脱离预算 */
        @Override
        public CharSequence subSequence(int start, int end) {
            return new DeadlineCharSequence(text.substring(start, end), deadline);
        }

        /**
         * 必须回真实串：Android 的 Matcher 在 native 层取文本时走 toString()，
         * 不重写就会拿到「类名@hash」，导致通配与正则在真机上一条也匹配不上。
         */
        @Override
        public String toString() {
            return text;
        }
    }

    /** 预算耗尽；不填栈帧，抛得再频繁也不产生可观测开销 */
    private static final class MatchTimeout extends RuntimeException {
        MatchTimeout() {
            super(null, null, false, false);
        }
    }

    private static List<int[]> mergeRanges(List<int[]> ranges) {
        if (ranges.size() <= 1) {
            return ranges;
        }
        Collections.sort(ranges, new Comparator<int[]>() {
            @Override
            public int compare(int[] a, int[] b) {
                return Integer.compare(a[0], b[0]);
            }
        });
        List<int[]> merged = new ArrayList<>();
        int[] current = ranges.get(0);
        for (int i = 1; i < ranges.size(); i++) {
            int[] next = ranges.get(i);
            if (next[0] <= current[1]) {
                current = new int[]{current[0], Math.max(current[1], next[1])};
            } else {
                merged.add(current);
                current = next;
            }
        }
        merged.add(current);
        return merged;
    }
}
