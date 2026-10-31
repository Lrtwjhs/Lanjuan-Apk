import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.SearchFold;
import com.lrtwjhs.lanjuan.core.SearchHit;
import com.lrtwjhs.lanjuan.core.SearchMatcher;
import com.lrtwjhs.lanjuan.core.SearchQuery;
import com.lrtwjhs.lanjuan.core.WatchPlan;
import com.lrtwjhs.lanjuan.util.Format;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Random;
import java.util.TimeZone;

/**
 * 边界角度测试（2026-10-31 补）：
 * Unicode 折叠与高亮映射、通配/正则回溯护栏、相对时间时区、监听深度白名单。
 *
 * 与 CoreTests 分开跑：这些是用例是「曾经没测过」的角度，出问题时应能单独定位。
 */
public class EdgeCaseTests {

    private static int passed = 0;
    private static int failed = 0;
    private static final List<String> failures = new ArrayList<>();

    public static void main(String[] args) {
        testFold();
        testFoldMapping();
        testCjkFastPath();
        testUnicodeMatch();
        testHighlightBounds();
        testWildcardGuard();
        testRegexGuard();
        testRelativeTimeZone();
        testWatchHotDepth();

        System.out.println();
        System.out.println("通过 " + passed + " / " + (passed + failed));
        if (failed > 0) {
            System.out.println("失败明细：");
            for (String line : failures) {
                System.out.println("  - " + line);
            }
            System.exit(1);
        }
    }

    // ---------------- 断言 ----------------

    private static void check(String name, boolean ok) {
        if (ok) {
            passed++;
        } else {
            failed++;
            failures.add(name);
        }
    }

    private static void eq(String name, Object expected, Object actual) {
        if (expected == null ? actual == null : expected.equals(actual)) {
            passed++;
        } else {
            failed++;
            failures.add(name + "：期望[" + expected + "] 实际[" + actual + "]");
        }
    }

    // ---------------- 折叠 ----------------

    private static void testFold() {
        eq("全角转半角", "abc123.txt", SearchFold.fold("ＡＢＣ１２３.txt"));
        eq("全角空格", "a b", SearchFold.fold("a　b"));
        eq("NFC 合成 NFD", "é.txt", SearchFold.fold("e\u0301.txt"));
        eq("İ 拍平", "istanbul.txt", SearchFold.fold("İstanbul.txt"));
        eq("ß 折叠为 ss", "strasse.txt", SearchFold.fold("Straße.txt"));
        eq("ẞ 折叠为 ss", "sstrasse.txt", SearchFold.fold("ẞTRASSE.txt"));
        eq("希腊词尾 ς 归一", "οδοσ.txt", SearchFold.fold("ΟΔΟς.txt"));
        eq("纯 ASCII 快路径", "readme.txt", SearchFold.fold("README.TXT"));
        eq("emoji 原样保留", "😀.png", SearchFold.fold("😀.png"));
        eq("折叠幂等", SearchFold.fold("İstanbul"), SearchFold.fold(SearchFold.fold("İstanbul")));
    }

    private static void testFoldMapping() {
        SearchFold fold = SearchFold.of("İstanbul.txt");
        eq("折叠后长度", 12, fold.text.length());
        eq("原文字符数", 12, "İstanbul.txt".length());
        // 折叠串里 "stanbul" 位于 1..8，回映原文必须落在 s..l（1..8）
        eq("stanbul 起点", 1, fold.mapStart(1));
        eq("stanbul 终点", 8, fold.mapEnd(7));

        SearchFold nfd = SearchFold.of("e\u0301.txt");
        eq("NFD 折叠长度", 5, nfd.text.length());
        eq("NFD 起点回映", 0, nfd.mapStart(0));
        eq("NFD 终点回映整簇", 2, nfd.mapEnd(0));

        SearchFold sharp = SearchFold.of("Straße.txt");
        eq("ß 折叠为两个 s", 11, sharp.text.length());
        eq("ß 首字符回映", 4, sharp.mapStart(4));
        eq("ß 次字符回映同一簇", 4, sharp.mapStart(5));
        eq("ß 簇终点", 5, sharp.mapEnd(4));
    }

    /** 快路径：中文名原样保留、下标一一对应；混入需要折叠的字符时仍走慢路径 */
    private static void testCjkFastPath() {
        SearchFold cjk = SearchFold.of("照片_001.JPG");
        eq("中文名只小写扩展名", "照片_001.jpg", cjk.text);
        eq("中文名起点一致", 3, cjk.mapStart(3));
        eq("中文名终点一致", 4, cjk.mapEnd(3));

        eq("中文 + 全角仍折叠", "照片abc.jpg", SearchFold.fold("照片ＡＢＣ.jpg"));
        eq("中文 + ß 仍折叠", "照片strasse.jpg", SearchFold.fold("照片Straße.jpg"));
        eq("中文 + NFD 仍合成", "照片é.jpg", SearchFold.fold("照片e\u0301.jpg"));
        eq("中文 + emoji 原样", "照片😀.jpg", SearchFold.fold("照片😀.jpg"));
        check("中文名可被半角扩展名命中", hit("照片_001.jpg", "jpg", SearchQuery.Mode.CONTAINS));
        check("中文名可被大写查询命中", hit("照片_001.jpg", "JPG", SearchQuery.Mode.CONTAINS));
    }

    // ---------------- 搜索命中 ----------------

    private static void testUnicodeMatch() {
        String[] names = {"İstanbul.txt", "ＡＢＣ１２３.txt", "e\u0301.txt", "Straße.txt", "ΟΔΟΣ.txt"};

        check("İ 文件可被 ASCII 查询命中",
                hit(names[0], "istanbul", SearchQuery.Mode.CONTAINS));
        check("全角文件可被半角查询命中",
                hit(names[1], "abc123", SearchQuery.Mode.CONTAINS));
        check("NFD 文件可被 NFC 查询命中",
                hit(names[2], "é", SearchQuery.Mode.CONTAINS));
        check("ß 文件可被 ss 查询命中",
                hit(names[3], "strasse", SearchQuery.Mode.CONTAINS));
        check("希腊文件可被无重音查询命中",
                hit(names[4], "οδος", SearchQuery.Mode.CONTAINS));
        check("全角文件在智能模式命中",
                hit(names[1], "abc", SearchQuery.Mode.SMART));
        check("普通 ASCII 行为不变",
                hit("readme.txt", "ME", SearchQuery.Mode.CONTAINS));

        SearchHit stan = SearchMatcher.match(SearchQuery.of("stan", SearchQuery.Mode.CONTAINS),
                entry(names[0]));
        eq("İ 高亮区间回到原文", "1..5", stan == null ? "-" : rangeText(stan.ranges.get(0)));
    }

    private static boolean hit(String name, String query, SearchQuery.Mode mode) {
        return SearchMatcher.match(SearchQuery.of(query, mode), entry(name)) != null;
    }

    private static String rangeText(int[] range) {
        return range == null ? "-" : range[0] + ".." + range[1];
    }

    private static FileEntry entry(String name) {
        return new FileEntry(name, "/x/" + name, false, 1, 1);
    }

    private static void testHighlightBounds() {
        String[] seeds = {"İstanbul.txt", "ＡＢＣ.txt", "e\u0301.txt", "Straße.txt", "😀😀.png",
                "README.TXT", "中文档.txt", "a\u0308b\u0301.txt"};
        String[] queries = {"a", "stan", "abc", "é", "ss", "txt", "文"};
        int bad = 0;
        for (String name : seeds) {
            for (String q : queries) {
                for (SearchQuery.Mode mode : new SearchQuery.Mode[]{
                        SearchQuery.Mode.CONTAINS, SearchQuery.Mode.SMART}) {
                    SearchHit h = SearchMatcher.match(SearchQuery.of(q, mode), entry(name));
                    if (h == null) {
                        continue;
                    }
                    for (int[] r : h.ranges) {
                        if (r[0] < 0 || r[1] > name.length() || r[0] >= r[1]) {
                            bad++;
                        }
                    }
                }
            }
        }
        eq("高亮区间不得越界/空区间", 0, bad);
    }

    // ---------------- 回溯护栏 ----------------

    private static void testWildcardGuard() {
        long t0 = System.nanoTime();
        String glob = repeat("*", 20) + "a";
        SearchHit hit = SearchMatcher.match(SearchQuery.of(glob, SearchQuery.Mode.WILDCARD),
                entry(repeat("a", 24) + "b"));
        long ms = (System.nanoTime() - t0) / 1000000L;
        check("连续星号不再卡死（" + ms + "ms）", ms < 200);
        check("连续星号仍按单星语义（无匹配才对）", hit == null);

        check("连续星号等价于单星（命中）", hit("a", "**a", SearchQuery.Mode.WILDCARD));
        check("通配仍然区分 ?", !hit("abc", "a?c?d", SearchQuery.Mode.WILDCARD));
    }

    private static void testRegexGuard() {
        String pathological = "^((a*)*)*b$";
        SearchQuery query = SearchQuery.of(pathological, SearchQuery.Mode.REGEX);
        long t0 = System.nanoTime();
        SearchHit hit = SearchMatcher.match(query, entry(repeat("a", 28) + "!"));
        long ms = (System.nanoTime() - t0) / 1000000L;
        check("灾难性正则被时间预算截断（" + ms + "ms）", ms < 500);
        check("截断后不误报命中", hit == null);

        long t1 = System.nanoTime();
        SearchMatcher.match(query, entry("bbbbbb.txt"));
        long ms2 = (System.nanoTime() - t1) / 1000000L;
        check("表达式中毒后后续候选立即跳过（" + ms2 + "ms）", ms2 < 50);

        String tooLong = repeat("a", SearchQuery.MAX_REGEX_LEN + 1);
        SearchQuery longQuery = SearchQuery.of(tooLong, SearchQuery.Mode.REGEX);
        check("超长正则判为非法", longQuery.regexInvalid);
        check("超长正则不参与匹配",
                SearchMatcher.match(longQuery, entry("aaaa.txt")) == null);

        check("正常正则不受影响",
                SearchMatcher.match(SearchQuery.of("^a.*b$", SearchQuery.Mode.REGEX), entry("axxb")) != null);
    }

    private static String repeat(String s, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            sb.append(s);
        }
        return sb.toString();
    }

    // ---------------- 时区 ----------------

    private static void testRelativeTimeZone() {
        TimeZone saved = TimeZone.getDefault();
        try {
            for (String id : new String[]{"America/New_York", "Asia/Tokyo", "Asia/Shanghai"}) {
                TimeZone.setDefault(TimeZone.getTimeZone(id));
                long now = local(2026, 10, 31, 12, 0);
                long todayEarly = local(2026, 10, 31, 0, 30);
                long yesterdayLate = local(2026, 10, 30, 23, 30);
                long twoDaysAgo = local(2026, 10, 29, 15, 0);
                eq(id + " 今天 00:30", "今天 00:30", Format.relativeTime(todayEarly, now));
                eq(id + " 昨天 23:30", "昨天 23:30", Format.relativeTime(yesterdayLate, now));
                eq(id + " 前天", "2026-10-29", Format.relativeTime(twoDaysAgo, now));
            }
        } finally {
            TimeZone.setDefault(saved);
        }
    }

    private static long local(int year, int month, int day, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month - 1, day, hour, minute, 0);
        return c.getTimeInMillis();
    }

    // ---------------- 监听深度 ----------------

    private static void testWatchHotDepth() {
        List<String> roots = Arrays.asList("/storage/emulated/0");
        check("存储根", WatchPlan.allowedDepth("/storage/emulated/0", roots));
        check("一级目录", WatchPlan.allowedDepth("/storage/emulated/0/Download", roots));
        check("二级目录", WatchPlan.allowedDepth("/storage/emulated/0/DCIM/Camera", roots));
        check("热目录下探三级", WatchPlan.allowedDepth("/storage/emulated/0/DCIM/Camera/2026", roots));
        check("热目录大小写不敏感", WatchPlan.allowedDepth("/storage/emulated/0/download/微信/2026", roots));
        check("非热目录不下探", !WatchPlan.allowedDepth("/storage/emulated/0/Other/sub/deep", roots));
        check("热目录也不到四级", !WatchPlan.allowedDepth("/storage/emulated/0/DCIM/Camera/2026/10", roots));
        check("根外路径不挂", !WatchPlan.allowedDepth("/sdcard/DCIM/Camera/2026", roots));
        check("空根列表不挂", !WatchPlan.allowedDepth("/storage/emulated/0/DCIM/Camera/2026", null));
        check("常量关系", WatchPlan.MAX_HOT_DEPTH == WatchPlan.MAX_DEPTH + 1);
        check("热目录判定", WatchPlan.isHot("/storage/emulated/0/Tencent/MicroMsg/x", roots));
        check("非热目录判定", !WatchPlan.isHot("/storage/emulated/0/Movies/x", Arrays.asList("/storage/emulated/0/Music")));
    }
}
