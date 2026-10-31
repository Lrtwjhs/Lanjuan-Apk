import com.lrtwjhs.lanjuan.core.AccessLog;
import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.FileFilterSpec;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.IndexBatch;
import com.lrtwjhs.lanjuan.core.WatchBudget;
import com.lrtwjhs.lanjuan.core.WatchOps;
import com.lrtwjhs.lanjuan.core.WatchPlan;
import com.lrtwjhs.lanjuan.core.MediaDiff;
import com.lrtwjhs.lanjuan.core.MoveRestore;
import com.lrtwjhs.lanjuan.core.NameLimit;
import com.lrtwjhs.lanjuan.core.SafeRename;
import com.lrtwjhs.lanjuan.core.SearchEngine;
import com.lrtwjhs.lanjuan.core.SearchHit;
import com.lrtwjhs.lanjuan.core.SearchQuery;
import com.lrtwjhs.lanjuan.core.SearchToken;
import com.lrtwjhs.lanjuan.core.FolderSize;
import com.lrtwjhs.lanjuan.core.IndexCodec;
import com.lrtwjhs.lanjuan.core.NaturalComparator;
import com.lrtwjhs.lanjuan.core.PinyinFull;
import com.lrtwjhs.lanjuan.core.PinyinInitials;
import com.lrtwjhs.lanjuan.core.SearchMatcher;
import com.lrtwjhs.lanjuan.core.SortSpec;
import com.lrtwjhs.lanjuan.core.TypeRegistry;
import com.lrtwjhs.lanjuan.core.TransferPlan;
import com.lrtwjhs.lanjuan.core.Tx;
import com.lrtwjhs.lanjuan.core.TreeCopy;
import com.lrtwjhs.lanjuan.data.AppDirs;
import com.lrtwjhs.lanjuan.data.LocalBrowser;
import com.lrtwjhs.lanjuan.util.Format;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;

/**
 * 核心引擎桌面测试：类型识别、排序、筛选、五种搜索模式与高亮。
 * 用法：powershell -File tools\run-tests.ps1
 */
public class CoreTests {

    private static int passed = 0;
    private static int failed = 0;
    private static final List<String> failures = new ArrayList<>();

    public static void main(String[] args) {
        testFormat();
        testTypeRegistry();
        testNaturalSort();
        testSortSpec();
        testFilter();
        testInternalDirs();
        testSearchContains();
        testSearchWildcard();
        testSearchRegex();
        testSearchPinyin();
        testSearchSmart();
        testHighlight();
        testSearchEngine();
        testIndexCodec();
        testTransferPlan();
        testWatchOps();
        testIndexBatch();
        testSearchToken();
        testAccessLog();
        testWatchBudget();
        testWatchPlan();
        testMediaDiff();
        testStreamingSearch();
        testLiveFilter();
        testPinyinFull();
        testFolderSize();
        testTx();
        testMoveRestore();
        testTreeCopy();
        testNameLimit();
        testSafeRename();
        testPerformance();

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
        boolean ok = expected == null ? actual == null : expected.equals(actual);
        check(name + (ok ? "" : "（期望 " + expected + "，实际 " + actual + "）"), ok);
    }

    private static FileEntry file(String name, long size, long modified) {
        return new FileEntry(name, "/storage/emulated/0/Download/" + name, false, size, modified);
    }

    private static FileEntry dir(String name) {
        return new FileEntry(name, "/storage/emulated/0/" + name, true, 0, 100000);
    }

    // ---------------- 分组 ----------------

    private static void testFormat() {
        eq("size 0", "0 B", Format.size(0));
        eq("size 1023", "1023 B", Format.size(1023));
        eq("size 1024", "1.00 KB", Format.size(1024));
        eq("size 1536", "1.50 KB", Format.size(1536));
        eq("size 10KB", "10.0 KB", Format.size(10 * 1024));
        eq("size 100KB", "100 KB", Format.size(100 * 1024));
        eq("size 5MB", "5.00 MB", Format.size(5L * 1024 * 1024));
        eq("size 负数", "—", Format.size(-1));
        eq("number 0", "0", Format.number(0));
        eq("number 1250", "1,250", Format.number(1250));
        eq("number 大数", "1,234,567", Format.number(1234567L));

        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.OCTOBER, 26, 21, 0, 0);
        cal.set(Calendar.MILLISECOND, 0);
        long now = cal.getTimeInMillis();
        check("relativeTime 今天", Format.relativeTime(now - 60L * 60 * 1000, now).startsWith("今天"));
        check("relativeTime 昨天", Format.relativeTime(now - 25L * 60 * 60 * 1000, now).startsWith("昨天"));
        eq("relativeTime 更早", "2026-09-01", Format.relativeTime(now - 55L * 24 * 60 * 60 * 1000, now));
        eq("fullTime", "2026-10-26 21:00:00", Format.fullTime(now));
    }

    private static void testTypeRegistry() {
        eq("扩展名取末段", "gz", TypeRegistry.extensionOf("a.tar.gz"));
        eq("扩展名转小写", "jpg", TypeRegistry.extensionOf("IMG_001.JPG"));
        eq("无扩展名", "", TypeRegistry.extensionOf("noext"));
        eq("点开头隐藏文件无扩展名", "", TypeRegistry.extensionOf(".bashrc"));
        eq("mp4 视频", FileKind.VIDEO, TypeRegistry.kindOfExtension("mp4"));
        eq("png 图片", FileKind.IMAGE, TypeRegistry.kindOfExtension("png"));
        eq("pdf 文档", FileKind.DOCUMENT, TypeRegistry.kindOfExtension("pdf"));
        eq("zip 压缩包", FileKind.ARCHIVE, TypeRegistry.kindOfExtension("zip"));
        eq("apk 安装包", FileKind.APK, TypeRegistry.kindOfExtension("apk"));
        eq("java 代码", FileKind.CODE, TypeRegistry.kindOfExtension("java"));
        eq("未知扩展名", FileKind.OTHER, TypeRegistry.kindOfExtension("xyz"));
        eq("无扩展名归类", FileKind.OTHER, TypeRegistry.kindOfExtension(""));
        eq("目录归类", FileKind.FOLDER, dir("Download").kind());
        eq("条目类型", FileKind.VIDEO, file("clip.MP4", 10, 1).kind());
    }

    private static void testNaturalSort() {
        check("file2 < file10", NaturalComparator.compareNames("file2", "file10") < 0);
        check("中文序号 file2 < file10", NaturalComparator.compareNames("文件2", "文件10") < 0);
        check("大小写视为相同", NaturalComparator.compareNames("File1", "file1") == 0);
        eq("前导零等价", 0, NaturalComparator.compareNames("file01", "file1"));
        check("短名在前", NaturalComparator.compareNames("a", "ab") < 0);
        check("不同汉字有次序", NaturalComparator.compareNames("阿", "波") != 0);
    }

    private static void testSortSpec() {
        List<FileEntry> list = new ArrayList<>();
        list.add(file("b.jpg", 300, 5000));
        list.add(file("a.jpg", 100, 9000));
        list.add(file("c.jpg", 200, 1000));
        list.add(dir("zFolder"));
        list.add(dir("aFolder"));

        List<FileEntry> byName = SearchEngine.filterAndSort(list, null,
                new SortSpec(SortSpec.Field.NAME, true, true));
        check("名称升序：文件夹优先", byName.get(0).directory && byName.get(1).directory);
        eq("名称升序首个文件", "a.jpg", byName.get(2).name);
        check("文件夹优先比较器", new SortSpec(SortSpec.Field.NAME, true, true)
                .comparator().compare(dir("x"), file("a", 1, 1)) < 0);

        FileFilterSpec filesOnly = new FileFilterSpec();
        filesOnly.includeDirs = false;
        List<FileEntry> bySize = SearchEngine.filterAndSort(list, filesOnly,
                new SortSpec(SortSpec.Field.SIZE, false, false));
        eq("大小降序：最大文件", "b.jpg", bySize.get(0).name);
        eq("大小降序：最小文件", "a.jpg", bySize.get(2).name);

        List<FileEntry> byDate = SearchEngine.filterAndSort(list, filesOnly,
                new SortSpec(SortSpec.Field.DATE, true, false));
        eq("时间升序最早", "c.jpg", byDate.get(0).name);
        eq("时间升序最晚", "a.jpg", byDate.get(2).name);

        List<FileEntry> byType = SearchEngine.filterAndSort(list, null,
                new SortSpec(SortSpec.Field.TYPE, true, false));
        check("类型排序：文件夹在最前", byType.get(0).directory);
    }

    private static void testFilter() {
        long now = 1_800_000_000_000L;
        FileEntry image = new FileEntry("a.png", "/sdcard/a.png", false, 2048, now);
        FileEntry video = new FileEntry("b.mp4", "/sdcard/b.mp4", false, 99L * 1024 * 1024, now - 1000);
        FileEntry hidden = new FileEntry(".nomedia", "/sdcard/.nomedia", false, 0, now);
        FileEntry folder = new FileEntry("DCIM", "/sdcard/DCIM", true, 0, now);
        FileEntry scoped = new FileEntry("c.png", "/sdcard/DCIM/c.png", false, 10, now);

        FileFilterSpec kinds = new FileFilterSpec();
        kinds.kinds.add(FileKind.IMAGE);
        check("类型筛选：图片通过", kinds.accept(image));
        check("类型筛选：视频拒绝", !kinds.accept(video));

        FileFilterSpec ext = new FileFilterSpec();
        ext.extensions.add("png");
        check("扩展名筛选", ext.accept(scoped) && !ext.accept(video));

        FileFilterSpec size = new FileFilterSpec();
        size.minSize = 1024;
        size.maxSize = 10L * 1024 * 1024;
        check("大小区间命中", size.accept(image));
        check("大小区间超上限", !size.accept(video));

        FileFilterSpec date = new FileFilterSpec();
        date.dateFrom = now - 500;
        check("日期区间", date.accept(image) && !date.accept(video));

        FileFilterSpec hiddenSpec = new FileFilterSpec();
        check("默认隐藏点文件", !hiddenSpec.accept(hidden));
        hiddenSpec.showHidden = true;
        check("开启显示隐藏文件", hiddenSpec.accept(hidden));

        FileFilterSpec scope = new FileFilterSpec();
        scope.scopePrefix = "/sdcard/DCIM";
        check("目录范围限制", scope.accept(scoped) && !scope.accept(image));

        // 范围前缀必须按目录边界比：只写 startsWith 的话 /sdcard/DC 会把 /sdcard/DCIM 也收进来，
        // 用户看到的是「只在这个目录里搜，结果却是别处的文件」
        FileFilterSpec nearMiss = new FileFilterSpec();
        nearMiss.scopePrefix = "/sdcard/DC";
        check("范围前缀不串同前缀兄弟目录", !nearMiss.accept(scoped));
        FileFilterSpec trailing = new FileFilterSpec();
        trailing.scopePrefix = "/sdcard/DCIM/";
        check("范围允许写成带尾斜杠", trailing.accept(scoped));
        FileFilterSpec self = new FileFilterSpec();
        self.scopePrefix = "/sdcard/DCIM/c.png";
        check("范围命中自身路径", self.accept(scoped));

        FileFilterSpec noDir = new FileFilterSpec();
        noDir.includeDirs = false;
        check("排除文件夹", !noDir.accept(folder));

        check("默认不过滤文件夹", new FileFilterSpec().accept(folder));
        check("copy 独立", hiddenSpec.copy().showHidden);
    }

    /**
     * 内部目录（回收站 / 暂存区）不出现在浏览列表——即使开了「显示隐藏文件」。
     * 用户进得去就能在里面删改，回收站记录随即与实际脱节：条目还在，
     * 放回时却只会得到「文件已不在回收站」。
     */
    private static void testInternalDirs() {
        check("回收站名算内部目录", AppDirs.isInternal(AppDirs.TRASH));
        check("暂存区名算内部目录", AppDirs.isInternal(AppDirs.STAGING));
        check("普通目录不算内部", !AppDirs.isInternal("Download"));
        check("同前缀目录不误判", !AppDirs.isInternalPath("/s/.lanjuan_trashy/a"));
        check("回收站内的文件算内部", AppDirs.isInternalPath("/s/.lanjuan_trash/1_a.txt"));
        check("暂存区的时间戳子目录算内部",
                AppDirs.isInternalPath("/s/.lanjuan_txn/1700000000000"));

        File root = null;
        try {
            root = File.createTempFile("lanjuan-dirs", "");
            //noinspection ResultOfMethodCallIgnored
            root.delete();
            //noinspection ResultOfMethodCallIgnored
            root.mkdirs();
            file(root, "T_可见.txt");
            dir(root, AppDirs.TRASH);
            dir(root, AppDirs.STAGING);
            dir(root, ".git");

            FileFilterSpec all = new FileFilterSpec();
            all.showHidden = true;   // 开了显示隐藏，内部目录也不该出现
            List<FileEntry> shown = LocalBrowser.list(root, all, SortSpec.DEFAULT).entries;
            boolean trash = false;
            boolean txn = false;
            boolean git = false;
            boolean visible = false;
            for (FileEntry entry : shown) {
                if (entry.name.equals(AppDirs.TRASH)) {
                    trash = true;
                }
                if (entry.name.equals(AppDirs.STAGING)) {
                    txn = true;
                }
                if (entry.name.equals(".git")) {
                    git = true;
                }
                if (entry.name.equals("T_可见.txt")) {
                    visible = true;
                }
            }
            check("浏览列表不列回收站目录", !trash);
            check("浏览列表不列暂存区目录", !txn);
            check("别的隐藏目录照常列出（只挡自家的）", git);
            check("普通文件照常列出", visible);

            List<FileEntry> plain =
                    LocalBrowser.list(root, new FileFilterSpec(), SortSpec.DEFAULT).entries;
            boolean gitInPlain = false;
            for (FileEntry entry : plain) {
                if (entry.name.equals(".git")) {
                    gitInPlain = true;
                }
            }
            check("默认不显示隐藏目录", !gitInPlain);
        } catch (Exception e) {
            check("内部目录用例未抛异常", false);
        } finally {
            if (root != null) {
                rmTree(root);
            }
        }
    }

    private static void testSearchContains() {
        List<FileEntry> list = entries();
        SearchQuery q = SearchQuery.of("报告", SearchQuery.Mode.CONTAINS);
        SearchHit hit = SearchMatcher.match(q, list.get(0));
        check("包含模式命中", hit != null && hit.score >= 70);
        check("大小写不敏感", SearchMatcher.match(SearchQuery.of("TEST", SearchQuery.Mode.CONTAINS),
                list.get(1)) != null);
        check("未命中返回空", SearchMatcher.match(SearchQuery.of("不存在", SearchQuery.Mode.CONTAINS),
                list.get(0)) == null);
    }

    private static void testSearchWildcard() {
        List<FileEntry> list = entries();
        check("通配符 *.jpg", SearchMatcher.match(SearchQuery.of("*.jpg", SearchQuery.Mode.WILDCARD),
                list.get(1)) != null);
        check("通配符不匹配 jpeg", SearchMatcher.match(SearchQuery.of("*.jpg", SearchQuery.Mode.WILDCARD),
                list.get(2)) == null);
        check("通配符前缀", SearchMatcher.match(SearchQuery.of("报告*.pdf", SearchQuery.Mode.WILDCARD),
                list.get(0)) != null);
        check("问号匹配单字", SearchMatcher.match(SearchQuery.of("报告????.pdf", SearchQuery.Mode.WILDCARD),
                list.get(0)) != null);
    }

    private static void testSearchRegex() {
        List<FileEntry> list = entries();
        check("正则命中", SearchMatcher.match(SearchQuery.of("^报告.*pdf$", SearchQuery.Mode.REGEX),
                list.get(0)) != null);
        check("正则不命中", SearchMatcher.match(SearchQuery.of("^图片.*pdf$", SearchQuery.Mode.REGEX),
                list.get(0)) == null);
        check("非法正则不崩溃", SearchMatcher.match(SearchQuery.of("([a", SearchQuery.Mode.REGEX),
                list.get(0)) == null);
        // 零长度匹配：模式确实匹配，只是命中区间是空的。`^`、`\b`、`(?=x)` 都属这类，
        // 用户搜 `^` 的本意是「全部文件」，旧实现按「没有高亮区间」判成未命中 → 显示无结果
        SearchHit anchored = SearchMatcher.match(
                SearchQuery.of("^", SearchQuery.Mode.REGEX), list.get(0));
        check("正则零长度匹配（^）算命中", anchored != null);
        check("正则零长度匹配不给高亮区间（区间为空）",
                anchored != null && anchored.ranges.isEmpty());
        check("正则零长度匹配（\\b）算命中", SearchMatcher.match(
                SearchQuery.of("\\b", SearchQuery.Mode.REGEX), list.get(0)) != null);
        // 合法但真的不匹配，仍要判未命中，别把「空区间」当万能通行证
        check("正则合法但不匹配仍为未命中", SearchMatcher.match(
                SearchQuery.of("^zzz$", SearchQuery.Mode.REGEX), list.get(0)) == null);
    }

    private static void testSearchPinyin() {
        eq("首字母 测试文件", "cswjtxt", PinyinInitials.of("测试文件.txt"));
        eq("首字母 中文", "zw", PinyinInitials.of("中文"));
        eq("lettersOf 过滤", "cs", PinyinInitials.lettersOf("测试 cs!"));
        eq("非中文首字母", "abc", PinyinInitials.of("abc"));
        check("首字母单字范围", "z".equals(PinyinInitials.of("张")));
        List<FileEntry> list = entries();
        SearchQuery q = SearchQuery.of("cswj", SearchQuery.Mode.PINYIN_INITIALS);
        SearchHit hit = SearchMatcher.match(q, list.get(3));
        check("首字母模式命中（hit=" + (hit == null ? "null" : hit.score + "/" + hit.viaPinyin)
                + "，initials=" + PinyinInitials.of(list.get(3).name) + "）", hit != null && hit.viaPinyin);
        check("首字母模式不误伤", SearchMatcher.match(SearchQuery.of("zzzz", SearchQuery.Mode.PINYIN_INITIALS),
                list.get(3)) == null);
    }

    private static void testSearchSmart() {
        List<FileEntry> list = entries();
        check("智能单词命中", SearchMatcher.match(SearchQuery.smart("报告"), list.get(0)) != null);
        check("智能按扩展名命中", SearchMatcher.match(SearchQuery.smart("jpg"), list.get(1)) != null);
        check("智能首字母命中", SearchMatcher.match(SearchQuery.smart("wj"), list.get(3)) != null);
        check("智能多词与", SearchMatcher.match(SearchQuery.smart("测试 txt"), list.get(3)) != null);
        check("智能多词排除", SearchMatcher.match(SearchQuery.smart("测试 jpg"), list.get(3)) == null);
        check("排除词生效", SearchMatcher.match(SearchQuery.smart("测试 -txt"), list.get(3)) == null);
        check("排除词不影响他人", SearchMatcher.match(SearchQuery.smart("报告 -txt"), list.get(0)) != null);
        check("空查询全通过", SearchMatcher.match(SearchQuery.smart("  "), list.get(0)).score == 0);

        SearchHit exact = SearchMatcher.match(SearchQuery.smart("report"), new FileEntry(
                "report.pdf", "/sdcard/report.pdf", false, 1, 1));
        SearchHit loose = SearchMatcher.match(SearchQuery.smart("report"), new FileEntry(
                "my_report_final.pdf", "/sdcard/my_report_final.pdf", false, 1, 1));
        check("同名得分高于包含", exact != null && loose != null && exact.score > loose.score);
    }

    private static void testHighlight() {
        FileEntry e = file("测试报告测试.pdf", 10, 1);
        SearchHit hit = SearchMatcher.match(SearchQuery.smart("测试"), e);
        check("高亮两处", hit != null && hit.ranges.size() == 2);
        if (hit != null && hit.ranges.size() == 2) {
            check("高亮区间正确", hit.ranges.get(0)[0] == 0 && hit.ranges.get(0)[1] == 2
                    && hit.ranges.get(1)[0] == 4 && hit.ranges.get(1)[1] == 6);
        }
        SearchHit single = SearchMatcher.match(SearchQuery.of("报告", SearchQuery.Mode.CONTAINS), e);
        check("包含模式高亮", single != null && single.ranges.size() == 1
                && single.ranges.get(0)[0] == 2 && single.ranges.get(0)[1] == 4);
    }

    private static void testSearchEngine() {
        List<FileEntry> list = entries();
        SearchQuery q = SearchQuery.smart("测试");
        List<SearchHit> hits = SearchEngine.search(list, q, new FileFilterSpec(),
                SortSpec.DEFAULT, true, 0);
        check("引擎返回结果", hits.size() >= 1);
        check("相关度排序", hits.get(0).score >= hits.get(hits.size() - 1).score);
        check("限制条数", SearchEngine.search(list, q, new FileFilterSpec(),
                SortSpec.DEFAULT, true, 1).size() <= 1);

        FileFilterSpec images = new FileFilterSpec();
        images.kinds.add(FileKind.IMAGE);
        check("搜索叠加类型筛选", SearchEngine.search(list, SearchQuery.smart("测试"), images,
                SortSpec.DEFAULT, true, 0).isEmpty());

        List<SearchHit> empty = SearchEngine.search(list, SearchQuery.smart(""), new FileFilterSpec(),
                SortSpec.DEFAULT, false, 0);
        check("空查询返回全部符合项", empty.size() == list.size());
    }

    private static void testIndexCodec() {
        List<FileEntry> list = new ArrayList<>();
        list.add(new FileEntry("报告.pdf", "/storage/emulated/0/Documents/报告.pdf", false, 12345, 1700000000000L));
        list.add(new FileEntry("Download", "/storage/emulated/0/Download", true, 0, 1700000001000L));
        list.add(new FileEntry("emoji 😀.jpg", "/storage/emulated/0/DCIM/emoji 😀.jpg", false, 1, 2));
        try {
            java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
            IndexCodec.write(buffer, list);
            IndexCodec.Snapshot snapshot = IndexCodec.read(new java.io.ByteArrayInputStream(buffer.toByteArray()));
            eq("索引条数", 3, snapshot.entries.size());
            eq("索引名称", "报告.pdf", snapshot.entries.get(0).name);
            eq("索引路径", "/storage/emulated/0/Download", snapshot.entries.get(1).path);
            check("索引目录标记", snapshot.entries.get(1).directory);
            eq("索引大小", 12345L, snapshot.entries.get(0).size);
            eq("索引时间", 1700000001000L, snapshot.entries.get(1).modified);
            eq("索引表情符号", "emoji 😀.jpg", snapshot.entries.get(2).name);
            check("索引保存时间非零", snapshot.savedAt > 0);

            java.io.ByteArrayOutputStream empty = new java.io.ByteArrayOutputStream();
            IndexCodec.write(empty, new ArrayList<FileEntry>());
            eq("空索引可读", 0, IndexCodec.read(new java.io.ByteArrayInputStream(empty.toByteArray())).entries.size());

            boolean thrown = false;
            try {
                byte[] broken = buffer.toByteArray();
                broken[0] = 0;
                IndexCodec.read(new java.io.ByteArrayInputStream(broken));
            } catch (java.io.IOException e) {
                thrown = true;
            }
            check("坏索引抛错不崩溃", thrown);
        } catch (Exception e) {
            check("索引序列化异常：" + e.getMessage(), false);
        }
    }

    /**
     * 复制 / 移动预检：两种重名都要算，已在目标目录与自嵌套要剔除。
     * 判重按「完整名字」且不区分大小写——与内部存储的实际行为一致。
     */
    private static void testTransferPlan() {
        File root = null;
        try {
            root = File.createTempFile("lanjuan-plan", "");
            root.delete();
            root.mkdirs();
            File src = dir(root, "src");
            File src2 = dir(root, "src2");
            File dst = dir(root, "dst");
            File nowhere = new File(root, "nowhere");

            File a = file(src, "T_a.txt");
            File b = file(src, "T_b.txt");
            File bDup = file(src2, "T_b.txt");
            file(dst, "T_a.txt");

            List<File> clash = TransferPlan.conflicts(Arrays.asList(a, b), dst);
            check("预检：撞目标目录已有同名 —— 只算它",
                    clash.size() == 1 && clash.get(0).equals(a));

            clash = TransferPlan.conflicts(Arrays.asList(b, bDup), nowhere);
            check("预检：选中项彼此同名 —— 第 2 项算冲突",
                    clash.size() == 1 && clash.get(0).equals(bDup));

            check("预检：都不重名 —— 空",
                    TransferPlan.conflicts(Arrays.asList(a, b), nowhere).isEmpty());

            File inside = file(dst, "T_in.txt");
            check("预检：源已在目标目录 —— 不进入流程",
                    TransferPlan.workable(Arrays.asList(inside, a), dst).size() == 1);

            check("预检：目标落在源自身内部 —— 不进入流程",
                    TransferPlan.workable(Arrays.asList(src), src).isEmpty());

            // 文件系统规则：同一目录下按完整名字比较，文件夹 abc 与文件 abc 撞，与 abc.txt 不撞
            dir(dst, "abc");
            check("预检：文件夹 abc 与文件 abc.txt 不冲突",
                    TransferPlan.conflicts(Arrays.asList(file(src, "abc.txt")), dst).isEmpty());
            check("预检：文件夹 abc 与同名文件夹冲突",
                    TransferPlan.conflicts(Arrays.asList(dir(src, "abc")), dst).size() == 1);
        } catch (Exception e) {
            check("预检：临时目录异常 " + e, false);
        } finally {
            rmTree(root);
        }
    }

    /**
     * 文件夹体积：目录没有体积字段，只能递归累加，这里盯三件事——
     * 加得对（嵌套/空目录）、停得住（预算耗尽即中止）、兜得牢（超深目录不炸栈）。
     */
    private static void testFolderSize() {
        File root = null;
        try {
            root = File.createTempFile("lanjuan-size", "");
            root.delete();
            root.mkdirs();

            FolderSize.Result empty = FolderSize.measure(dir(root, "T_empty"), null);
            check("体积：空目录为 0", empty.readable && empty.bytes == 0
                    && empty.files == 0 && empty.dirs == 0 && !empty.cancelled);

            File top = dir(root, "T_top");
            File sub = dir(top, "T_sub");
            File deep = dir(sub, "T_deeper");
            write(top, "T_a.txt", 3);
            write(sub, "T_b.txt", 2);
            write(deep, "T_c.txt", 2);

            FolderSize.Result nested = FolderSize.measure(top, null);
            eq("体积：嵌套目录累加字节", 7L, nested.bytes);
            eq("体积：文件数", 3, nested.files);
            eq("体积：子目录数", 2, nested.dirs);

            check("体积：目录不存在时标记读不到",
                    !FolderSize.measure(new File(root, "T_gone"), null).readable);
            check("体积：把文件当目录传入返回读不到",
                    !FolderSize.measure(write(root, "T_one.txt", 1), null).readable);

            // 预算探针：给 0ms 预算，扫到第 64 项必须收手——大目录才走后台那一段
            File many = dir(root, "T_many");
            for (int i = 0; i < 200; i++) {
                write(many, "T_f" + i + ".txt", 1);
            }
            FolderSize.Result cut = FolderSize.measure(many, FolderSize.deadline(0));
            check("体积：预算耗尽即中止（已数 " + cut.files + " 项）",
                    cut.cancelled && cut.files < 200);
            FolderSize.Result full = FolderSize.measure(many, null);
            check("体积：不设预算时算满", !full.cancelled && full.files == 200
                    && full.bytes == 200);

            // 深度兜底：70 层嵌套只下探到上限，第 64 层起不再计数，也不抛栈
            File chain = dir(root, "T_chain");
            File cursor = chain;
            for (int i = 0; i < 70; i++) {
                cursor = dir(cursor, "d");
            }
            write(cursor, "T_deep.txt", 1);
            FolderSize.Result capped = FolderSize.measure(chain, null);
            check("体积：超深目录有上限兜底（数到 " + capped.dirs + " 层）",
                    capped.dirs == 63 && capped.files == 0);
        } catch (Exception e) {
            check("体积：临时目录异常 " + e, false);
        } finally {
            rmTree(root);
        }
    }

    /** 监听事件折叠：同路径取最终态、顺序稳定、目录子树判定 */
    private static void testWatchOps() {
        List<WatchOps.Ev> events = new ArrayList<>();
        events.add(new WatchOps.Ev(WatchOps.EV_CREATE, "/sdcard/Download/a.txt", false));
        events.add(new WatchOps.Ev(WatchOps.EV_DELETE, "/sdcard/Download/a.txt", false));
        events.add(new WatchOps.Ev(WatchOps.EV_CREATE, "/sdcard/Download/b.txt", false));
        events.add(new WatchOps.Ev(WatchOps.EV_DELETE, "/sdcard/Download/old", true));
        events.add(new WatchOps.Ev(WatchOps.EV_MOVED_TO, "/sdcard/Download/dir", true));
        List<WatchOps.Op> ops = WatchOps.map(events);
        eq("watch 折叠数量", 4, ops.size());
        // a.txt 先建后删 → 折叠成 REMOVE，且按首次出现顺序排在最前
        eq("watch 首位=a 删除", WatchOps.OP_REMOVE, ops.get(0).op);
        eq("watch 二位=b 新增", WatchOps.OP_ADD, ops.get(1).op);
        eq("watch 三位=旧目录级联删", WatchOps.OP_REMOVE, ops.get(2).op);
        eq("watch 四位=目录子树", WatchOps.OP_ADD_SUBTREE, ops.get(3).op);
        eq("watch 目录旗标", true, ops.get(3).dir);

        // CLOSE_WRITE 视为新增（写入完成）；顺序按首次出现稳定
        List<WatchOps.Ev> second = new ArrayList<>();
        second.add(new WatchOps.Ev(WatchOps.EV_DELETE, "/x/1", false));
        second.add(new WatchOps.Ev(WatchOps.EV_CREATE, "/x/1", false));
        second.add(new WatchOps.Ev(WatchOps.EV_CLOSE_WRITE, "/x/2", false));
        List<WatchOps.Op> ops2 = WatchOps.map(second);
        eq("watch 删后建=新增", WatchOps.OP_ADD, ops2.get(0).op);
        eq("watch 顺序稳定", "/x/1", ops2.get(0).path);
        eq("watch close_write=新增", WatchOps.OP_ADD, ops2.get(1).op);

        // 空批次
        eq("watch 空批次", 0, WatchOps.map(new ArrayList<WatchOps.Ev>()).size());
    }

    /** 媒体目录对齐差异：磁盘有索引无 → 补；索引有磁盘无 → 摘 */
    private static void testMediaDiff() {
        java.util.Set<String> disk = new java.util.HashSet<>();
        java.util.Collections.addAll(disk, "/a/1.jpg", "/a/new.mp4", "/a/2.png");
        java.util.Set<String> indexed = new java.util.HashSet<>();
        java.util.Collections.addAll(indexed, "/a/1.jpg", "/a/2.png", "/a/gone.mp3");
        MediaDiff.Plan plan = MediaDiff.plan(disk, indexed);
        eq("diff 补录数", 1, plan.adds.size());
        eq("diff 补录路径", "/a/new.mp4", plan.adds.get(0));
        eq("diff 摘除数", 1, plan.removes.size());
        eq("diff 摘除路径", "/a/gone.mp3", plan.removes.get(0));

        // 完全一致 → 无操作
        MediaDiff.Plan same = MediaDiff.plan(disk, disk);
        eq("diff 一致无补", 0, same.adds.size());
        eq("diff 一致无摘", 0, same.removes.size());
    }

    /** 流式检索：外抛过批次、首批不等全量、终态与一次性检索一致 */
    private static void testStreamingSearch() {
        List<FileEntry> source = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            source.add(new FileEntry("报账单_" + i + ".txt",
                    "/sdcard/Documents/报账单_" + i + ".txt", false, 10, 1000L));
        }
        SearchQuery query = SearchQuery.of("报账", SearchQuery.Mode.SMART);
        final List<Integer> totals = new ArrayList<>();
        List<SearchHit> streamed = SearchEngine.search(source, query, null, null,
                true, 0, new SearchEngine.StreamSink() {
                    @Override
                    public void onPartial(List<SearchHit> snapshot, int total) {
                        totals.add(total);
                    }
                });
        List<SearchHit> plain = SearchEngine.search(source, query, null, null, true, 0);
        eq("流式终态数量", plain.size(), streamed.size());
        eq("流式终态顺序一致", plain.get(0).entry.name, streamed.get(0).entry.name);
        eq("流式外抛过批次", true, !totals.isEmpty());
        eq("流式首批早于全量", true, totals.get(0) < plain.size());

        // 无命中：不外抛、终态为空
        final int[] calls = {0};
        List<SearchHit> none = SearchEngine.search(source, SearchQuery.of("不存在词", SearchQuery.Mode.SMART),
                null, null, true, 0, new SearchEngine.StreamSink() {
                    @Override
                    public void onPartial(List<SearchHit> snapshot, int total) {
                        calls[0]++;
                    }
                });
        eq("无命中终态空", 0, none.size());
        eq("无命中不外抛", 0, calls[0]);
    }

    /**
     * 检索侧的存活校验：判死的条目不出现在结果里，且不占 limit 名额。
     * live 传 null 时行为不变（桌面库原有用例全部走这条路）。
     */
    private static void testLiveFilter() {
        final List<FileEntry> source = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            source.add(new FileEntry("残留_" + i + ".txt",
                    "/sdcard/DCIM/Camera/sub/残留_" + i + ".txt", false, 10, 1000L + i));
        }
        SearchQuery query = SearchQuery.of("残留", SearchQuery.Mode.SMART);
        // 只认下标 2 与 4 还活着
        SearchEngine.Live live = new SearchEngine.Live() {
            @Override
            public boolean alive(FileEntry entry) {
                return entry.path.endsWith("残留_2.txt") || entry.path.endsWith("残留_4.txt");
            }
        };

        List<SearchHit> none = SearchEngine.search(source, query, null, null, true, 0);
        eq("无校验时全出", 6, none.size());

        List<SearchHit> kept = SearchEngine.search(source, query, null, null, true, 0,
                null, null, null, live);
        eq("校验后只剩活的", 2, kept.size());
        boolean deadGone = true;
        for (SearchHit hit : kept) {
            if (hit.entry.path.endsWith("残留_0.txt") || hit.entry.path.endsWith("残留_1.txt")
                    || hit.entry.path.endsWith("残留_3.txt") || hit.entry.path.endsWith("残留_5.txt")) {
                deadGone = false;
            }
        }
        check("判死的条目不在结果里", deadGone);

        // limit 名额：先筛后限，死条目不占位
        List<SearchHit> limited = SearchEngine.search(source, query, null, null, true, 2,
                null, null, null, live);
        eq("限额不被死条目占", 2, limited.size());
        boolean limitedAlive = true;
        for (SearchHit hit : limited) {
            if (!live.alive(hit.entry)) {
                limitedAlive = false;
            }
        }
        check("限额里的都是活的", limitedAlive);

        // 流式外抛的快照里也不能有死条目，否则首屏闪一下又消失
        final List<String> seenPaths = new ArrayList<>();
        SearchEngine.search(source, query, null, null, true, 0, new SearchEngine.StreamSink() {
            @Override
            public void onPartial(List<SearchHit> snapshot, int total) {
                for (SearchHit hit : snapshot) {
                    seenPaths.add(hit.entry.path);
                }
            }
        }, null, null, live);
        boolean streamClean = true;
        for (String path : seenPaths) {
            if (!path.endsWith("残留_2.txt") && !path.endsWith("残留_4.txt")) {
                streamClean = false;
            }
        }
        check("流式快照不外抛死条目", streamClean);

        // 类型页 / 最近文件同样走校验
        List<FileEntry> listed = SearchEngine.filterAndSort(source, null, null, live, 0);
        eq("列表校验后只剩活的", 2, listed.size());
        List<FileEntry> raw = SearchEngine.filterAndSort(source, null, null);
        eq("列表无校验时全出", 6, raw.size());

        // 限量在前：排序后按需确认，攒够就走，不让 stat 次数随库大小涨
        List<FileEntry> capped = SearchEngine.filterAndSort(source, null, null, live, 1);
        eq("限量后只回一条", 1, capped.size());
        eq("限量那条是活的", "残留_2.txt", capped.get(0).name);
    }

    /** 全拼表：知名字读法、多音字取常用、整串拼接、非汉字返回空 */
    private static void testPinyinFull() {
        eq("全拼 照", "zhao", PinyinFull.of('照'));
        eq("全拼 片", "pian", PinyinFull.of('片'));
        eq("全拼 多音字重取常用", "zhong", PinyinFull.of('重'));
        eq("全拼 串", "ceshiwenjian", PinyinFull.of("测试文件"));
        eq("全拼 混排", "zhaopian2026.jpg", PinyinFull.of("照片2026.jpg"));
        eq("全拼 非汉字", "", PinyinFull.of('あ'));
        eq("全拼 空串", "", PinyinFull.of(""));

        // 智能模式：全拼命中（首字母与文件名都不含 zhaopian）
        FileEntry photo = new FileEntry("照片备份.tar",
                "/sdcard/DCIM/照片备份.tar", false, 10, 1000L);
        eq("智能全拼命中", true,
                SearchMatcher.tokenScore(photo, "zhaopianbei") > 0);
        eq("全拼前缀命中", true,
                SearchMatcher.tokenScore(photo, "zhaopian") > 0);
        eq("全拼不含则不命中", 0,
                SearchMatcher.tokenScore(photo, "shipin"));

        // 档位：首字母高于全拼（首字母 equals 62 > 全拼 equals 60）
        FileEntry wenjian = new FileEntry("文件.txt",
                "/sdcard/Documents/文件.txt", false, 10, 1000L);
        eq("首字母档位高于全拼", true,
                SearchMatcher.tokenScore(wenjian, "wj")
                        > SearchMatcher.tokenScore(wenjian, "wenjian"));

        // 智能模式端到端：全拼检索出结果
        List<FileEntry> source = new ArrayList<>();
        source.add(photo);
        source.add(new FileEntry("会议纪要.docx",
                "/sdcard/Documents/会议纪要.docx", false, 10, 1000L));
        List<SearchHit> hits = SearchEngine.search(source,
                SearchQuery.of("zhaopian", SearchQuery.Mode.SMART), null, null, true, 0);
        eq("智能全拼检索命中", 1, hits.size());
        eq("智能全拼命中的是谁", "照片备份.tar", hits.get(0).entry.name);
    }

    private static File dir(File parent, String name) {
        File f = new File(parent, name);
        //noinspection ResultOfMethodCallIgnored
        f.mkdirs();
        return f;
    }

    private static File file(File parent, String name) throws Exception {
        File f = new File(parent, name);
        //noinspection ResultOfMethodCallIgnored
        f.createNewFile();
        return f;
    }

    /** 造一个指定字节数的文件，用来验体积求和 */
    private static File write(File parent, String name, int bytes) throws Exception {
        File f = new File(parent, name);
        FileOutputStream out = new FileOutputStream(f);
        try {
            out.write(new byte[bytes]);
        } finally {
            out.close();
        }
        return f;
    }

    private static void rmTree(File target) {
        if (target == null || !target.exists()) {
            return;
        }
        File[] children = target.listFiles();
        if (children != null) {
            for (File child : children) {
                rmTree(child);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        target.delete();
    }

    /** 事务记账本：逆序撤销、单个撤销失败不影响其余、重复回滚无副作用 */
    private static void testTx() {
        final List<String> order = new ArrayList<>();
        Tx tx = new Tx();
        check("Tx 初始为空", tx.isEmpty() && tx.steps() == 0);
        tx.onRollback(new Runnable() {
            @Override
            public void run() {
                order.add("first");
            }
        });
        tx.onRollback(new Runnable() {
            @Override
            public void run() {
                order.add("second");
            }
        });
        tx.onRollback(new Runnable() {
            @Override
            public void run() {
                order.add("third");
            }
        });
        eq("Tx 登记 3 步", 3, tx.steps());
        check("Tx 回滚成功", tx.rollback());
        eq("Tx 逆序撤销（最后做的先撤）", "third,second,first", join(order));
        check("Tx 回滚后清空", tx.isEmpty() && tx.rolledBack());
        check("Tx 重复回滚仍返回成功", tx.rollback());
        eq("Tx 重复回滚不重复执行", 3, order.size());

        // 单个撤销动作抛异常，不能把后面该撤的也丢掉
        final List<String> partial = new ArrayList<>();
        Tx brittle = new Tx();
        brittle.onRollback(new Runnable() {
            @Override
            public void run() {
                partial.add("keep1");
            }
        });
        brittle.onRollback(new Runnable() {
            @Override
            public void run() {
                throw new IllegalStateException("模拟撤回失败");
            }
        });
        brittle.onRollback(new Runnable() {
            @Override
            public void run() {
                partial.add("keep2");
            }
        });
        check("Tx 撤回失败返回 false", !brittle.rollback());
        eq("Tx 单个撤回失败不阻断其余", "keep2,keep1", join(partial));
        eq("Tx 记录失败次数", 1, brittle.failedUndos());

        // 空账本：回滚等于什么都没发生
        Tx empty = new Tx();
        check("Tx 空账本回滚视为成功", empty.rollback());
        eq("Tx 空账本无失败", 0, empty.failedUndos());
    }

    private static String join(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (String item : list) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(item);
        }
        return sb.toString();
    }

    /**
     * 跨卷移动的撤销（铁证用例）：源被删了一半时，绝不能跳过恢复、把完整副本删掉。
     * 这是 2026-10-31 全局审计发现的真丢文件路径，固化成断言防回归。
     */
    private static void testMoveRestore() {
        File root = null;
        try {
            root = File.createTempFile("lanjuan-moverestore", "");
            root.delete();
            root.mkdirs();

            // 用例一：源被删了一半（跨卷移动 copyTree 成功后 deleteTree 中途失败）
            File dst = dir(root, "T_dst");
            File src = dir(root, "T_src");
            write(dst, "T_1.txt", 3);
            write(dst, "T_2.txt", 3);
            write(dst, "T_3.txt", 3);
            File sub = dir(dst, "T_sub");
            write(sub, "T_4.txt", 3);
            write(src, "T_1.txt", 3);          // 残骸：4 个里只剩 1 个
            eq("移动撤销：准备态 —— 源目录 + 1 个文件", 2, countNodes(src));
            check("移动撤销：源半残时仍返回成功", MoveRestore.restore(dst, src));
            eq("移动撤销：源恢复完整（目录 + 3 文件 + 子目录 + 子文件）", 6, countNodes(src));
            check("移动撤销：副本已清掉", !dst.exists());
            check("移动撤销：深层内容真的回来了",
                    new File(src, "T_sub/T_4.txt").length() == 3);

            // 用例二：源整个不见了（deleteTree 一路删干净后被中断）
            File dst2 = dir(root, "T_dst2");
            write(dst2, "T_only.txt", 7);
            File src2 = new File(root, "T_src2");
            check("移动撤销：源不存在时也返回成功", MoveRestore.restore(dst2, src2));
            eq("移动撤销：源重建为目录 + 1 个文件", 2, countNodes(src2));
            eq("移动撤销：内容按字节还原", 7L, new File(src2, "T_only.txt").length());
            check("移动撤销：副本已清掉（源不存在时）", !dst2.exists());

            // 用例三：残骸里新旧混在一起 —— 必须先清残骸，只留副本内容
            File dst3 = dir(root, "T_dst3");
            write(dst3, "T_same.txt", 20);     // 副本里的新内容 20 字节
            File src3 = dir(root, "T_src3");
            write(src3, "T_same.txt", 5);      // 残骸里的半截内容 5 字节
            write(src3, "T_ghost.txt", 9);     // 残骸里的多余项，副本里没有
            MoveRestore.restore(dst3, src3);
            eq("移动撤销：同名文件以副本为准", 20L, new File(src3, "T_same.txt").length());
            check("移动撤销：残骸多余项被清掉", !new File(src3, "T_ghost.txt").exists());

            // 用例四：副本已不在（被人删了）—— 返回失败，且不误删源
            File src4 = dir(root, "T_src4");
            write(src4, "T_keep.txt", 4);
            check("移动撤销：副本不存在时返回失败",
                    !MoveRestore.restore(new File(root, "T_nowhere"), src4));
            check("移动撤销：副本不存在时不误删源", new File(src4, "T_keep.txt").exists());

            // 用例五：回滚失败必须能被 Tx 记成「不干净」，供上层提示「请手动核对」
            Tx tx = new Tx();
            final File ghostDst = new File(root, "T_ghost_dst");
            final File keepSrc = src4;
            tx.onRollback(new Runnable() {
                @Override
                public void run() {
                    if (!MoveRestore.restore(ghostDst, keepSrc)) {
                        throw new IllegalStateException("跨卷移动回滚失败");
                    }
                }
            });
            check("移动撤销：恢复不成时回滚被判为不干净", !tx.rollback());
            eq("移动撤销：失败计数为 1", 1, tx.failedUndos());
            check("移动撤销：失败后源仍完好", new File(src4, "T_keep.txt").exists());

            // 用例六：空目录也能还原（目录条目本身不能丢）
            File dst6 = dir(root, "T_dst6");
            dir(dst6, "T_emptydir");
            File src6 = new File(root, "T_src6");
            check("移动撤销：空目录树还原成功", MoveRestore.restore(dst6, src6));
            check("移动撤销：空子目录被重建", new File(src6, "T_emptydir").isDirectory());
        } catch (Exception e) {
            check("移动撤销：用例抛异常 " + e, false);
        } finally {
            if (root != null) {
                rmTree(root);
            }
        }
    }

    /**
     * 递归复制（复制 / 移动 / 跨卷撤销三处共用一份实现）。
     *
     * <p>重点不是「能拷过去」，而是<b>拷不全时会不会说实话</b>。目录读不出子项时
     * {@code listFiles()} 返回 null（真正的空目录返回的是长度 0 的数组），
     * 旧实现把 null 当空目录：复制场景照报「已复制 1 项」、目标是个空壳；
     * 撤销场景更糟——判成功之后把目标上的完整副本删掉，两边都不完整。
     * 这里用匿名 File 子类把 {@code listFiles()} 钉成 null，直接打这个分支。
     */
    private static void testTreeCopy() {
        File root = null;
        try {
            root = File.createTempFile("lanjuan-treecopy", "");
            root.delete();
            root.mkdirs();

            // 一、正常树：文件 + 子目录 + 空目录都要到位
            File src = dir(root, "T_src");
            write(src, "T_1.txt", 5);
            dir(src, "T_sub");
            write(new File(src, "T_sub"), "T_2.txt", 7);
            dir(src, "T_empty");
            File dst = new File(root, "T_dst");
            check("递归复制：正常树返回成功", TreeCopy.copy(src, dst, null));
            eq("递归复制：节点数一致（2 目录 + 2 文件 + 空目录）", countNodes(src), countNodes(dst));
            eq("递归复制：深层文件按字节还原", 7L, new File(dst, "T_sub/T_2.txt").length());
            check("递归复制：空目录也被重建", new File(dst, "T_empty").isDirectory());

            // 二、0 字节文件：长度比对 0==0，不能因为「看起来没写东西」而判失败
            File zero = write(src, "T_zero.txt", 0);
            File zeroDst = new File(root, "T_zero_out.txt");
            check("递归复制：0 字节文件算成功", TreeCopy.copy(zero, zeroDst, null));
            check("递归复制：0 字节文件确实落地", zeroDst.isFile());

            // 三、源目录读不出子项：必须失败，且目标不能被当成「已拷全」
            final File unreadable = new File(dir(root, "T_unreadable").getAbsolutePath()) {
                @Override
                public File[] listFiles() {
                    return null;
                }
            };
            File blindDst = new File(root, "T_blind_dst");
            check("递归复制：源目录读不出子项时返回失败", !TreeCopy.copy(unreadable, blindDst, null));

            // 四、跨卷撤销时副本读不出：必须失败，且副本要留着（旧实现会删掉它）
            File realDst = dir(root, "T_real_dst");
            write(realDst, "T_keep.txt", 11);
            File blindSrc = new File(realDst.getAbsolutePath()) {
                @Override
                public File[] listFiles() {
                    return null;
                }
            };
            File origin = new File(root, "T_origin");
            check("递归复制：副本读不出时撤销返回失败", !MoveRestore.restore(blindSrc, origin));
            check("递归复制：撤销失败时副本必须保留（不能删了又没拷回）",
                    new File(realDst, "T_keep.txt").exists());

            // 五、取消：动手前就取消，一个字节都不落地
            File cancelSrc = dir(root, "T_cancel_src");
            write(cancelSrc, "T_c.txt", 3);
            File cancelDst = new File(root, "T_cancel_dst");
            check("递归复制：已取消时返回失败", !TreeCopy.copy(cancelSrc, cancelDst,
                    new TreeCopy.Step() {
                        @Override
                        public boolean cancelled() {
                            return true;
                        }

                        @Override
                        public void step(String name) {
                        }
                    }));
            check("递归复制：已取消时目标未创建", !cancelDst.exists());

            // 六、进度回调次数 = 节点数：漏调会让进度条停在 99% 不动
            final int[] steps = {0};
            File countSrc = dir(root, "T_count_src");
            write(countSrc, "T_x.txt", 1);
            write(countSrc, "T_y.txt", 1);
            TreeCopy.copy(countSrc, new File(root, "T_count_dst"), new TreeCopy.Step() {
                @Override
                public boolean cancelled() {
                    return false;
                }

                @Override
                public void step(String name) {
                    steps[0]++;
                }
            });
            eq("递归复制：进度回调次数等于节点数", countNodes(countSrc), steps[0]);

            // 七、递归删除的计数：文件 + 目录都要算进去
            File delSrc = dir(root, "T_del");
            write(delSrc, "T_d1.txt", 1);
            write(delSrc, "T_d2.txt", 1);
            eq("递归删除：返回值等于删掉的条目数", 3, TreeCopy.deleteTree(delSrc));
            check("递归删除：目录已不存在", !delSrc.exists());
        } catch (Exception e) {
            check("递归复制：用例抛异常 " + e, false);
        } finally {
            if (root != null) {
                rmTree(root);
            }
        }
    }

    /**
     * 文件名上限：Android 的单段名上限是 255 <b>字节</b>，不是字符。
     * 中文一个字 3 字节、emoji 4 字节，所以「按字符截断」根本挡不住；
     * 截断还必须在完整码点边界上，切一半会留下半个代理对。
     */
    private static void testNameLimit() {
        eq("名字长度：ASCII 一字节", 1, NameLimit.utf8Length("a"));
        eq("名字长度：中文三字节", 3, NameLimit.utf8Length("中"));
        eq("名字长度：增补字符四字节", 4, NameLimit.utf8Length("😀"));
        eq("名字长度：中英混排", 12, NameLimit.utf8Length("报告ab.txt"));

        // 短名字原样返回，一个字符都不动
        eq("短名字不截断", "报告.txt", NameLimit.fit("报告.txt", NameLimit.MAX_BYTES));

        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 200; i++) {
            sb.append('长');
        }
        String longName = sb.toString() + ".txt";
        String fitted = NameLimit.fit(longName, NameLimit.MAX_BYTES);
        check("超长名字被压到上限内（实际 " + NameLimit.utf8Length(fitted) + "）",
                NameLimit.utf8Length(fitted) <= NameLimit.MAX_BYTES);
        check("截断后仍保住扩展名", fitted.endsWith(".txt"));
        check("截断后还有内容（不是只剩后缀）", fitted.length() > 4);

        // 恰好等于上限：不截、不误伤
        String exact = repeat('a', NameLimit.MAX_BYTES);
        eq("正好到上限时不截断", exact, NameLimit.fit(exact, NameLimit.MAX_BYTES));
        eq("超一字节才截断（截到上限为止）", NameLimit.MAX_BYTES,
                NameLimit.utf8Length(NameLimit.fit(repeat('a', NameLimit.MAX_BYTES + 1),
                        NameLimit.MAX_BYTES)));

        // 代理对不能被切一半：切出来的串必须是整数个完整码点。
        // 注意用 StringBuilder 追加字符串字面量，不能拿 char 去拼增补字符——
        // char 装不下 U+1F600，拼出来是两个孤立代理，测的就不是同一件事了
        StringBuilder emojiSb = new StringBuilder();
        for (int i = 0; i < 100; i++) {
            emojiSb.append("😀");
        }
        String cutEmoji = NameLimit.truncateUtf8(emojiSb.toString(), 10);
        eq("截断不切半个代理对（10 字节 = 2 个 emoji）", 2,
                cutEmoji.codePointCount(0, cutEmoji.length()));
        eq("截断后字节数不超过预算", 8, NameLimit.utf8Length(cutEmoji));

        // 前缀优先：时间戳是防重名的关键，不能被名字挤掉
        String prefixed = NameLimit.withPrefix("1751000000000_", longName, NameLimit.MAX_BYTES);
        check("带前缀后仍在字节上限内（实际 " + NameLimit.utf8Length(prefixed) + "）",
                NameLimit.utf8Length(prefixed) <= NameLimit.MAX_BYTES);
        check("带前缀后时间戳完整保留", prefixed.startsWith("1751000000000_"));
        check("带前缀后扩展名仍在末尾", prefixed.endsWith(".txt"));

        // 前缀自己就超预算：退化为截断前缀，不返回空串
        String hugePrefix = repeat('p', 300);
        String onlyPrefix = NameLimit.withPrefix(hugePrefix, "a.txt", NameLimit.MAX_BYTES);
        eq("前缀超预算时截断前缀", NameLimit.MAX_BYTES, NameLimit.utf8Length(onlyPrefix));

        eq("空名字返回空串", "", NameLimit.fit(null, 100));
        eq("预算为零返回空串", "", NameLimit.fit("a.txt", 0));
    }

    private static String repeat(char c, int times) {
        StringBuilder sb = new StringBuilder(times);
        for (int i = 0; i < times; i++) {
            sb.append(c);
        }
        return sb.toString();
    }

    /**
     * 撤销方向的改名：{@code renameTo} 的两副面孔——失败只返回 false（被当成撤销成功）、
     * 成功会覆盖已占用的目标（静默吃掉别人的文件）。两者都必须变成可判定的结果。
     */
    private static void testSafeRename() {
        File root = null;
        try {
            root = File.createTempFile("lanjuan-saferename", "");
            root.delete();
            root.mkdirs();

            // 一、正常放回：搬到原位，来源腾空
            File back = write(root, "T_a-moved.txt", 12);
            File origin = new File(root, "T_a.txt");
            eq("安全改名：正常放回返回 null", null, SafeRename.back(back, origin));
            check("安全改名：文件已到原位置", origin.isFile());
            check("安全改名：来源已腾空", !back.exists());
            eq("安全改名：内容未受影响", 12L, origin.length());

            // 二、原位置已被占用：绝不覆盖，两边都留着
            File incoming = write(root, "T_keep-moved.txt", 30);
            File occupied = write(root, "T_keep.txt", 7);   // 占位者：7 字节
            String why = SafeRename.back(incoming, occupied);
            // 必须报「占用」而不是「改名失败」：Windows 的 renameTo 对已存在目标返回 false，
            // 看起来也能拦住，但 Linux（Android 真机）上是静默覆盖。断言卡在原因文本上，
            // 才能在下一次有人删掉这道 exists 闸时立刻变红——否则这个缺陷在桌面上永远测不出来。
            check("安全改名：目标被占时明确报占用（而非改名失败）",
                    why != null && why.contains("已被占用"));
            eq("安全改名：被占的位置没被覆盖", 7L, occupied.length());
            eq("安全改名：待放回的项原样留在原处", 30L, incoming.length());

            // 三、来源已不在（被别人搬走/删掉）：不能假装成功
            String ghostWhy = SafeRename.back(new File(root, "T_ghost.txt"),
                    new File(root, "T_g2.txt"));
            check("安全改名：来源不存在时报「已不在」（而非改名失败）",
                    ghostWhy != null && ghostWhy.contains("已不在"));

            // 四、同一路径：本身就是目标状态，不算失败
            eq("安全改名：同一路径返回 null", null, SafeRename.back(origin, origin));

            // 五、空参数
            check("安全改名：来源为空返回失败", SafeRename.back(null, origin) != null);
            check("安全改名：目标为空返回失败", SafeRename.back(origin, null) != null);

            // 六、严格版：失败必抛（Tx 只按异常计数），且抛了也没覆盖
            boolean threw = false;
            try {
                SafeRename.backOrThrow(incoming, occupied);
            } catch (IllegalStateException e) {
                threw = true;
            }
            check("安全改名：backOrThrow 失败必抛", threw);
            eq("安全改名：抛异常时目标仍未被覆盖", 7L, occupied.length());

            File okFile = write(root, "T_ok-moved.txt", 4);
            boolean threwOnOk = false;
            try {
                SafeRename.backOrThrow(okFile, new File(root, "T_ok.txt"));
            } catch (IllegalStateException e) {
                threwOnOk = true;
            }
            check("安全改名：backOrThrow 成功不抛", !threwOnOk);
            check("安全改名：严格版成功后文件已到位",
                    new File(root, "T_ok.txt").isFile());
        } catch (Exception e) {
            check("安全改名：用例抛异常 " + e, false);
        } finally {
            rmTree(root);
        }
    }

    private static int countNodes(File file) {
        if (file == null || !file.exists()) {
            return 0;
        }
        int count = 1;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    count += countNodes(child);
                }
            }
        }
        return count;
    }

    private static void testPerformance() {
        List<FileEntry> big = new ArrayList<>();
        for (int i = 0; i < 30000; i++) {
            big.add(new FileEntry("photo_" + i + ".jpg", "/sdcard/DCIM/photo_" + i + ".jpg",
                    false, i * 100L, 1_700_000_000_000L + i));
        }
        big.add(new FileEntry("项目方案.pdf", "/sdcard/Documents/项目方案.pdf", false, 999, 1_700_000_000_000L));
        long start = System.currentTimeMillis();
        List<SearchHit> hits = SearchEngine.search(big, SearchQuery.smart("方案"), new FileFilterSpec(),
                SortSpec.DEFAULT, true, 200);
        long cost = System.currentTimeMillis() - start;
        check("三万条数据能命中「方案」", hits.size() == 1);
        check("三万条检索耗时合理（<1500ms，实际 " + cost + "ms）", cost < 1500);
    }

    // ---------------- 批量落索引（IndexBatch） ----------------

    /** 监听批次单趟应用：语义对齐旧逐条实现，重点验级联删、同路径替换、上限与性能 */
    private static void testIndexBatch() {
        List<FileEntry> src = new ArrayList<>(Arrays.asList(
                fe("/a/one.txt"), fe("/a/two.txt"), fe("/b/three.txt")));

        // 1. 纯删除命中一条
        List<FileEntry> out = IndexBatch.apply(src, paths("/a/one.txt"), null, 100);
        eq("纯删除后余 2 条", 2, out == null ? -1 : out.size());
        eq("纯删除余项", "[/a/two.txt, /b/three.txt]", tree(out));

        // 2. 级联删除：删目录 /a 带走其下全部子孙
        out = IndexBatch.apply(src, paths("/a"), null, 100);
        eq("级联删除余 1 条", 1, out == null ? -1 : out.size());
        eq("级联删除只留 /b/three.txt", "[/b/three.txt]", tree(out));

        // 3. 删除一条都没命中 → null，调用方保持原引用（统计缓存靠引用相等命中）
        check("删除不命中返回 null", IndexBatch.apply(src, paths("/nope"), null, 100) == null);
        check("空前缀不误删", IndexBatch.apply(src, paths(""), null, 100) == null);

        // 3b. 根路径："/" 本身以斜杠结尾，级联判断不能只看「下一位是不是斜杠」
        List<FileEntry> rootTree = new ArrayList<>();
        rootTree.add(fe("/a.txt"));
        rootTree.add(fe("/b/one.txt"));
        rootTree.add(fe("/b/sub/two.txt"));
        List<FileEntry> rootGone = IndexBatch.apply(rootTree, paths("/"), null, 0);
        eq("根路径删除级联全部", 0, rootGone == null ? -1 : rootGone.size());
        check("带尾斜杠的删除集合也能级联",
                IndexBatch.apply(rootTree, paths("/b/"), null, 0) != null
                        && IndexBatch.apply(rootTree, paths("/b/"), null, 0).size() == 1);
        check("相邻同前缀目录不误伤",
                IndexBatch.apply(rootTree, paths("/bb"), null, 0) == null);

        // 4. 空批次
        check("空批次返回 null", IndexBatch.apply(src, null, null, 100) == null);
        check("空删除集合同样返回 null", IndexBatch.apply(src, new HashSet<String>(), null, 100) == null);

        // 5. 新增追加
        out = IndexBatch.apply(src, null, Arrays.asList(fe("/c/four.txt")), 100);
        eq("新增后 4 条", 4, out == null ? -1 : out.size());
        check("新增项存在", findPath(out, "/c/four.txt") != null);

        // 6. 同路径替换：不产生重复，元数据刷新
        FileEntry refreshed = new FileEntry("one.txt", "/a/one.txt", false, 9999, 1_700_000_999_000L);
        out = IndexBatch.apply(src, null, Arrays.asList(refreshed), 100);
        eq("同路径替换不增条目", 3, out == null ? -1 : out.size());
        eq("同路径替换元数据生效", 9999L, findPath(out, "/a/one.txt").size);

        // 7. 混合删增
        out = IndexBatch.apply(src, paths("/a/two.txt"), Arrays.asList(fe("/d/five.txt")), 100);
        eq("混合批后 3 条", 3, out == null ? -1 : out.size());
        check("混合批删掉 two", findPath(out, "/a/two.txt") == null);
        check("混合批加上 five", findPath(out, "/d/five.txt") != null);

        // 8. 条目上限：新增超出部分丢弃
        List<FileEntry> adds = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            adds.add(fe("/limit/n" + i + ".txt"));
        }
        out = IndexBatch.apply(src, null, adds, 5);
        eq("上限 5 截断新增", 5, out == null ? -1 : out.size());

        // 9. matches 逐级上溯，且前缀相似不误伤
        check("matches 子孙命中", IndexBatch.matches("/a/b/c.txt", paths("/a")));
        check("matches 自身命中", IndexBatch.matches("/a", paths("/a")));
        check("matches 前缀相似不误伤", !IndexBatch.matches("/ab/c.txt", paths("/a")));
        check("matches 空集合不命中", !IndexBatch.matches("/a", new HashSet<String>()));

        // 9b. 两套匹配实现必须给同一答案：≤8 项逐个前缀比，>8 项改成向上找父路径。
        //     同一语义两套代码最容易分叉，这里把两条路径钉在同一批断言上。
        //     实测分叉点：向上的循环停在「第一段之下」，根 "/" 永远轮不到——
        //     集合里只要有根，小集合分支（靠 dir 以斜杠结尾）能命中，大集合却漏。
        Set<String> nine = paths("/r0", "/r1", "/r2", "/r3", "/r4", "/r5", "/r6", "/r7", "/r8");
        eq("大集合规模确实是 9（走 >8 分支）", 9, nine.size());
        check("大集合：子孙命中", IndexBatch.matches("/r0/x/y.txt", nine));
        check("大集合：自身命中", IndexBatch.matches("/r3", nine));
        check("大集合：前缀相似不误伤", !IndexBatch.matches("/r00/x.txt", nine));
        check("大集合：兄弟目录不串", !IndexBatch.matches("/r/anything.txt", nine));
        Set<String> nineWithRoot = new HashSet<>(nine);
        nineWithRoot.add("/");
        check("大集合：含根时全部命中（与小集合同语义）",
                IndexBatch.matches("/any/where.txt", nineWithRoot));
        check("小集合：含根时全部命中",
                IndexBatch.matches("/any/where.txt", paths("/")));
        check("小集合：前缀相似不误伤", !IndexBatch.matches("/ab/c.txt", paths("/a")));

        // 10. 与旧逐条实现黄金对照（路径集合 + 条目数都必须一致）
        List<FileEntry> big = new ArrayList<>();
        for (int i = 0; i < 2000; i++) {
            big.add(new FileEntry("f" + i + ".txt", "/root/d" + (i % 20) + "/f" + i + ".txt",
                    false, i, 1_700_000_000_000L + i));
        }
        Set<String> rm = new HashSet<>();
        for (int d = 0; d < 5; d++) {
            rm.add("/root/d" + d);
        }
        List<FileEntry> ad = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            ad.add(new FileEntry("n" + i + ".txt", "/root/new/n" + i + ".txt", false, 1, 1));
        }
        // 同路径既在删除子树内、又在新增里：等价于「先删后加」，应保留
        ad.add(new FileEntry("f0.txt", "/root/d0/f0.txt", false, 777, 2));

        List<FileEntry> batch = IndexBatch.apply(big, rm, ad, 100000);
        List<FileEntry> pair = pairwiseApply(big, rm, ad, 100000);
        String pairDigest = pair.size() + ":" + tree(pair).hashCode();
        String batchDigest = batch == null ? "null" : batch.size() + ":" + tree(batch).hashCode();
        eq("批量与逐条结果一致（条数:哈希）", pairDigest, batchDigest);
        eq("批量与逐条条目数一致", pair.size(), batch == null ? -1 : batch.size());
        eq("先删后加的同路径条目保留", 777L, findPath(batch, "/root/d0/f0.txt").size);

        // 10b. 随机对照：随机树 + 随机删增，批量结果必须与逐条实现逐轮一致。
        //      容量取 1~10 或「足够大」——两边对 0 的约定不同（IndexBatch 里 <=0 等于不限，
        //      逐条实现里 0 表示一条都不加），对照时不喂 0。
        Random fuzzRnd = new Random(20261031L);
        int fuzzBadRound = -1;
        for (int round = 0; round < 200; round++) {
            int dirs = 1 + fuzzRnd.nextInt(6);
            List<FileEntry> fuzzSrc = new ArrayList<>();
            for (int d = 0; d < dirs; d++) {
                int files = fuzzRnd.nextInt(8);
                for (int f = 0; f < files; f++) {
                    String p = "/fz/d" + d + "/f" + f + ".txt";
                    fuzzSrc.add(new FileEntry("f" + f + ".txt", p, false, f, 1));
                }
                if (fuzzRnd.nextBoolean()) {
                    fuzzSrc.add(new FileEntry("x.txt", "/fz/d" + d + "/sub/x.txt", false, 1, 1));
                }
            }
            Set<String> fuzzRm = new HashSet<>();
            // 一半轮次走「大集合」分支（>8 项，逐级上溯父路径），一半走小集合（逐个前缀比）。
            // 原随机只出 0~3 项，大集合分支从来没被对拍覆盖过，正因如此「根 / 在大集合里
            // 永远命中不了」这个分叉一直绿着。
            boolean bigRemove = fuzzRnd.nextBoolean();
            int removeCount = bigRemove ? 9 + fuzzRnd.nextInt(4) : fuzzRnd.nextInt(4);
            for (int i = 0; i < removeCount; i++) {
                int d = fuzzRnd.nextInt(dirs);
                fuzzRm.add(bigRemove && i >= dirs
                        // 补齐到 9 项以上的噪声路径，保证集合真的超过阈值
                        ? "/fz/noise" + i + "/z" + fuzzRnd.nextInt(3)
                        : fuzzRnd.nextBoolean()
                        ? "/fz/d" + d
                        : "/fz/d" + d + "/f" + fuzzRnd.nextInt(8) + ".txt");
            }
            List<FileEntry> fuzzAdds = new ArrayList<>();
            int addCount = fuzzRnd.nextInt(4);
            for (int i = 0; i < addCount; i++) {
                int d = fuzzRnd.nextInt(dirs);
                String p = fuzzRnd.nextBoolean()
                        ? "/fz/d" + d + "/f" + fuzzRnd.nextInt(8) + ".txt"   // 覆盖已有的
                        : "/fz/new/n" + fuzzRnd.nextInt(20) + ".txt";        // 全新的
                fuzzAdds.add(new FileEntry("n.txt", p, false, fuzzRnd.nextInt(100), 2));
            }
            int cap = fuzzRnd.nextInt(3) == 0 ? 1 + fuzzRnd.nextInt(10) : 100000;

            List<FileEntry> fzBatch = IndexBatch.apply(fuzzSrc, fuzzRm, fuzzAdds, cap);
            List<FileEntry> fzPair = pairwiseApply(fuzzSrc, fuzzRm, fuzzAdds, cap);
            // null 是「与入参等价」的约定写法，比较时还原成入参，别把两种等价的空变化判成不一致
            List<FileEntry> fzBatchEff = fzBatch == null ? fuzzSrc : fzBatch;
            String fzBatchDigest = fzBatchEff.size() + ":" + tree(fzBatchEff).hashCode();
            String fzPairDigest = fzPair.size() + ":" + tree(fzPair).hashCode();
            if (!fzBatchDigest.equals(fzPairDigest)) {
                fuzzBadRound = round;
                check("随机对照第 " + round + " 轮：批=" + fzBatchDigest + " 逐条=" + fzPairDigest, false);
                break;
            }
        }
        check("随机对照 200 轮全一致", fuzzBadRound < 0);

        // 11. 性能：2 万条 + 1000 事件。旧实现 O(N×n) 是数万次整表拷贝，这里必须压到百毫秒内
        List<FileEntry> bulk = new ArrayList<>(20000);
        for (int i = 0; i < 20000; i++) {
            bulk.add(new FileEntry("p" + i + ".jpg", "/sdcard/DCIM/g" + (i % 500) + "/p" + i + ".jpg",
                    false, i, 1_700_000_000_000L + i));
        }
        Set<String> bulkRm = new HashSet<>();
        List<FileEntry> bulkAdd = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            bulkRm.add("/sdcard/DCIM/g" + i + "/p" + i + ".jpg");
            bulkAdd.add(new FileEntry("new" + i + ".jpg", "/sdcard/DCIM/new/new" + i + ".jpg", false, 1, 1));
        }
        long t0 = System.currentTimeMillis();
        List<FileEntry> fast = IndexBatch.apply(bulk, bulkRm, bulkAdd, 400000);
        long cost = System.currentTimeMillis() - t0;
        System.out.println("  · IndexBatch 2 万条 + 1000 事件（500 删 + 500 增）：" + cost + "ms");
        check("两万条千事件批量应用 <300ms（实际 " + cost + "ms）", cost < 300);
        eq("批量后条目数", 20000, fast == null ? -1 : fast.size());

        // 12. 单批 1000 条不存在的删除路径：仍是一趟遍历，不因条数放大成 O(m×n)
        Set<String> missSet = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            missSet.add("/sdcard/not-exist-" + i);
        }
        long t1 = System.currentTimeMillis();
        List<FileEntry> missOut = IndexBatch.apply(bulk, missSet, null, 400000);
        long missCost = System.currentTimeMillis() - t1;
        System.out.println("  · IndexBatch 单批 1000 条删除（均不命中）：" + missCost + "ms");
        check("单批千条删除不命中 <80ms（实际 " + missCost + "ms）", missCost < 80);
        check("千条删除均不命中返回 null", missOut == null);
    }

    // ---------------- 检索陈旧中断（SearchToken） ----------------

    /** 输入变化时取消旧查询：旧线程应在下一个检查点退场，而不是把整库跑完 */
    private static void testSearchToken() {
        List<FileEntry> source = new ArrayList<>();
        for (int i = 0; i < 20000; i++) {
            source.add(new FileEntry("abc" + i + ".txt", "/t/abc" + i + ".txt", false, 1, 1));
        }
        SearchQuery query = SearchQuery.smart("abc");

        List<SearchHit> full = SearchEngine.search(source, query, new FileFilterSpec(), SortSpec.DEFAULT,
                true, 0, null, null, null);
        eq("不取消时全量命中 2 万", 20000, full.size());

        // 首次外抛即取消：剩余扫描应在 512 条的检查点内中止
        final SearchToken token = new SearchToken();
        check("令牌初始未取消", !token.isStale());
        List<SearchHit> partial = SearchEngine.search(source, query, new FileFilterSpec(), SortSpec.DEFAULT,
                true, 0, new SearchEngine.StreamSink() {
                    @Override
                    public void onPartial(List<SearchHit> snapshot, int total) {
                        token.cancel();
                    }
                }, token, null);
        check("令牌已取消", token.isStale());
        check("取消后提前退场（命中 " + partial.size() + " / 20000）", partial.size() < 20000);
        check("取消后已收集到命中", partial.size() > 0);

        // 进来前就作废：一条都不该扫
        List<SearchHit> none = SearchEngine.search(source, query, new FileFilterSpec(), SortSpec.DEFAULT,
                true, 0, null, token, null);
        eq("过期令牌直接返回空", 0, none.size());

        // 未取消的令牌不影响结果
        SearchToken fresh = new SearchToken();
        eq("新鲜令牌结果与不传一致", 20000, SearchEngine.search(source, query, new FileFilterSpec(),
                SortSpec.DEFAULT, true, 0, null, fresh, null).size());

        check("检查步长为正", SearchEngine.TOKEN_CHECK_EVERY > 0);
    }

    // ---------------- 常开文件加权（AccessLog） ----------------

    /** 记录次数/新近度，以及「只影响同分、绝不跨档」这条硬约束 */
    private static void testAccessLog() {
        long now = 1_700_000_000_000L;
        long day = 24L * 60 * 60 * 1000;

        AccessLog log = new AccessLog();
        log.note("/t/a.txt", now);
        eq("记录后 size=1", 1, log.size());
        eq("未记录路径权重为 0", 0, log.weight("/t/none.txt", now));
        check("刚打开权重 > 0", log.weight("/t/a.txt", now) > 0);

        // 次数主导
        log.note("/t/b.txt", now - 60_000);
        log.note("/t/b.txt", now - 60_000);
        log.note("/t/b.txt", now - 60_000);
        check("同新近下打开 3 次 > 打开 1 次", log.weight("/t/b.txt", now) > log.weight("/t/a.txt", now));

        // 次数相同则新近者靠前
        AccessLog fresh = new AccessLog();
        fresh.note("/t/old.txt", now - 20 * day);
        fresh.note("/t/new.txt", now - 60_000);
        check("次数相同则新的靠前", fresh.weight("/t/new.txt", now) > fresh.weight("/t/old.txt", now));

        // 容量上限：超出淘汰最旧
        AccessLog capped = new AccessLog();
        for (int i = 0; i < AccessLog.MAX_ENTRIES + 20; i++) {
            capped.note("/t/cap" + i + ".txt", now + i);
        }
        eq("容量上限", AccessLog.MAX_ENTRIES, capped.size());
        eq("最旧的被淘汰", 0, capped.weight("/t/cap0.txt", now + 5000));

        // LRU 刷新：再次打开老条目必须把它挪到队尾，否则淘汰次序错乱
        AccessLog lru = new AccessLog();
        for (int i = 0; i < AccessLog.MAX_ENTRIES; i++) {
            lru.note("/t/lru" + i + ".txt", now + i);
        }
        lru.note("/t/lru0.txt", now + 10_000);   // 刷新原本最老的一条
        lru.note("/t/fresh.txt", now + 10_001);  // 超限，此刻最久未动的是 lru1
        check("刷新后老条目仍在", lru.weight("/t/lru0.txt", now + 10_002) > 0);
        eq("淘汰的是次老的一条", 0, lru.weight("/t/lru1.txt", now + 10_002));

        // 序列化往返
        AccessLog roundTrip = new AccessLog();
        roundTrip.fromText(log.toText());
        eq("往返条数一致", log.size(), roundTrip.size());
        eq("往返权重一致", log.weight("/t/b.txt", now), roundTrip.weight("/t/b.txt", now));

        // 坏行跳过，不因一行损坏丢掉整份
        AccessLog broken = new AccessLog();
        broken.fromText("garbage\n\n/t/x.txt\tabc\t1\n/t/y.txt\t123\t2\n");
        eq("坏行跳过、好行留下", 1, broken.size());
        check("好行可读", broken.weight("/t/y.txt", 123) > 0);

        // 核心约束：boost 只在同分时决定先后，绝不把低档顶到高档之上
        List<FileEntry> source = new ArrayList<>();
        source.add(new FileEntry("x1abc.txt", "/t/x1abc.txt", false, 1, 1));
        source.add(new FileEntry("x2abc.txt", "/t/x2abc.txt", false, 1, 1));
        source.add(new FileEntry("abc.txt", "/t/abc.txt", false, 1, 2));
        SearchQuery query = SearchQuery.smart("abc");

        final AccessLog weights = new AccessLog();
        for (int i = 0; i < 5; i++) {
            weights.note("/t/x1abc.txt", now);
        }
        SearchEngine.Boost boost = new SearchEngine.Boost() {
            @Override
            public int weightOf(String path) {
                return weights.weight(path, now);
            }
        };
        List<SearchHit> hits = SearchEngine.search(source, query, new FileFilterSpec(),
                SortSpec.DEFAULT, true, 0, null, null, boost);
        List<SearchHit> plain = SearchEngine.search(source, query, new FileFilterSpec(),
                SortSpec.DEFAULT, true, 0, null, null, null);
        eq("同分时打开过的排前（x1abc）", "/t/x1abc.txt", hits.get(1).entry.path);
        eq("高权重不跨档：前缀命中仍第一", "/t/abc.txt", hits.get(0).entry.path);
        eq("加权不改分数（abc）", scoreOf(plain, "/t/abc.txt"), scoreOf(hits, "/t/abc.txt"));
        eq("加权不改分数（x1abc）", scoreOf(plain, "/t/x1abc.txt"), scoreOf(hits, "/t/x1abc.txt"));
        check("加权条目 boost > 0", boostOf(hits, "/t/x1abc.txt") > 0);
        eq("不传 boost 命中数一致", hits.size(), plain.size());
        eq("不带 boost 时权重字段为 0", 0, boostOf(plain, "/t/x1abc.txt"));
    }

    // ---------------- 浏览监听预算（WatchBudget） ----------------

    /** 基础集常驻、浏览集 LRU：超预算淘汰最久未浏览的，基础集永不被挤掉 */
    private static void testWatchBudget() {
        WatchBudget budget = new WatchBudget(5);
        budget.pin("/sdcard");
        budget.pin("/sdcard/DCIM");
        budget.pin("/sdcard/Download");
        eq("基础集计数", 3, budget.size());
        check("基础集可查", budget.isPinned("/sdcard/DCIM"));
        budget.pin("/sdcard");
        eq("重复 pin 不涨", 3, budget.size());

        eq("首个浏览无需腾位", null, budget.touchBrowse("/sdcard/A"));
        eq("第二个浏览无需腾位", null, budget.touchBrowse("/sdcard/B"));
        eq("预算已满", 5, budget.size());

        String victim = budget.touchBrowse("/sdcard/C");
        eq("超预算淘汰最旧浏览项", "/sdcard/A", victim);
        budget.forget(victim);
        eq("淘汰后计数仍 5", 5, budget.size());
        check("新浏览已登记", budget.isWatched("/sdcard/C"));
        check("被淘汰的不再监听", !budget.isWatched("/sdcard/A"));

        eq("重复浏览无需腾位", null, budget.touchBrowse("/sdcard/B"));
        eq("重复浏览不涨计数", 5, budget.size());
        check("基础集仍在", budget.isWatched("/sdcard/DCIM"));

        // 基础集吃满预算：浏览请求被拒，且不留下脏账
        WatchBudget tight = new WatchBudget(2);
        tight.pin("/a");
        tight.pin("/b");
        eq("基础集吃满预算", 2, tight.size());
        eq("无位可腾返回 null", null, tight.touchBrowse("/c"));
        check("被拒目录未登记", !tight.isWatched("/c"));
        eq("被拒后计数不变", 2, tight.size());

        budget.clear();
        eq("clear 后为空", 0, budget.size());
    }

    /**
     * 监听深度口径：挂到二级目录（DCIM/Camera 这一层）才看得见相机、下载器落到子文件夹的文件，
     * 但一次解压能造出成千上万个深层目录，来者皆挂会把热目录挤出预算。
     */
    private static void testWatchPlan() {
        eq("常驻深度上限为二级", 2, WatchPlan.MAX_DEPTH);

        // 值得挂：一级与二级热目录
        check("一级目录可挂", WatchPlan.accept("/storage/emulated/0/DCIM"));
        check("二级目录可挂", WatchPlan.accept("/storage/emulated/0/DCIM/Camera"));
        // 不像隐藏段那样被误伤：名字里带点但段首不是点
        check("段内含点不算隐藏", WatchPlan.accept("/storage/emulated/0/Download/我的.data"));
        check("Android 下非私有目录可挂", WatchPlan.accept("/storage/emulated/0/Android/database"));

        // 不值得挂：私有、隐藏、内部、根
        check("Android/data 不挂", !WatchPlan.accept("/storage/emulated/0/Android/data"));
        check("Android/data 子目录不挂",
                !WatchPlan.accept("/storage/emulated/0/Android/data/com.tencent.mm"));
        check("Android/obb 不挂", !WatchPlan.accept("/storage/emulated/0/Android/obb"));
        check("隐藏目录不挂", !WatchPlan.accept("/storage/emulated/0/DCIM/.thumbnails"));
        check("内部回收站不挂", !WatchPlan.accept("/storage/emulated/0/.lanjuan_trash"));
        check("内部暂存区不挂", !WatchPlan.accept("/storage/emulated/0/DCIM/.lanjuan_txn"));
        check("根路径不挂", !WatchPlan.accept("/"));
        check("空路径不挂", !WatchPlan.accept(""));
        check("null 不挂", !WatchPlan.accept(null));
        // 段边界：/Android/dataX 不是 /Android/data
        check("私有前缀不误伤", WatchPlan.accept("/storage/emulated/0/Android/dataX"));

        List<String> roots = new ArrayList<>();
        roots.add("/storage/emulated/0");
        eq("根自身深度 0", 0, WatchPlan.depthOf("/storage/emulated/0", roots));
        eq("一级深度 1", 1, WatchPlan.depthOf("/storage/emulated/0/DCIM", roots));
        eq("二级深度 2", 2, WatchPlan.depthOf("/storage/emulated/0/DCIM/Camera", roots));
        eq("三级深度 3", 3, WatchPlan.depthOf("/storage/emulated/0/DCIM/Camera/Raw", roots));
        eq("末尾斜杠不额外计段", 1, WatchPlan.depthOf("/storage/emulated/0/DCIM/", roots));
        eq("不在根下返回 -1", -1, WatchPlan.depthOf("/data/local/tmp", roots));
        eq("目录边界不同名不误判", -1, WatchPlan.depthOf("/storage/emulated/0x/DCIM", roots));

        // 多根：外置卡是另一条路径，各自从自己的根算深度
        roots.add("/storage/ABCD-1234");
        eq("外置卡一级深度 1", 1, WatchPlan.depthOf("/storage/ABCD-1234/Music", roots));
        eq("内置根不受外置卡影响", 2,
                WatchPlan.depthOf("/storage/emulated/0/DCIM/Camera", roots));
        eq("空根列表返回 -1", -1, WatchPlan.depthOf("/storage/emulated/0/DCIM", new ArrayList<String>()));
    }

    /** 旧实现语义的逐条模拟：removePath 级联 + addSingle 同路径替换与上限 */
    private static List<FileEntry> pairwiseApply(List<FileEntry> source, Set<String> removes,
                                                 List<FileEntry> adds, int maxEntries) {
        List<FileEntry> entries = new ArrayList<>(source);
        if (removes != null) {
            for (String path : removes) {
                List<FileEntry> updated = new ArrayList<>(entries.size());
                boolean changed = false;
                for (FileEntry e : entries) {
                    if (e.path.equals(path) || e.path.startsWith(path + "/")) {
                        changed = true;
                    } else {
                        updated.add(e);
                    }
                }
                if (changed) {
                    entries = updated;
                }
            }
        }
        if (adds != null) {
            for (FileEntry entry : adds) {
                List<FileEntry> updated = new ArrayList<>(entries.size() + 1);
                boolean replaced = false;
                for (FileEntry e : entries) {
                    if (e.path.equals(entry.path)) {
                        updated.add(entry);
                        replaced = true;
                    } else {
                        updated.add(e);
                    }
                }
                if (!replaced && updated.size() < maxEntries) {
                    updated.add(entry);
                }
                entries = updated;
            }
        }
        return entries;
    }

    private static FileEntry fe(String path) {
        int cut = path.lastIndexOf('/');
        String name = cut < 0 ? path : path.substring(cut + 1);
        return new FileEntry(name, path, false, 1, 1_700_000_000_000L);
    }

    private static Set<String> paths(String... values) {
        Set<String> set = new HashSet<>();
        for (String value : values) {
            set.add(value);
        }
        return set;
    }

    private static String tree(List<FileEntry> list) {
        if (list == null) {
            return "null";
        }
        TreeSet<String> sorted = new TreeSet<>();
        for (FileEntry entry : list) {
            sorted.add(entry.path);
        }
        return sorted.toString();
    }

    private static FileEntry findPath(List<FileEntry> list, String path) {
        if (list == null) {
            return null;
        }
        for (FileEntry entry : list) {
            if (entry.path.equals(path)) {
                return entry;
            }
        }
        return null;
    }

    private static int scoreOf(List<SearchHit> hits, String path) {
        for (SearchHit hit : hits) {
            if (hit.entry.path.equals(path)) {
                return hit.score;
            }
        }
        return -1;
    }

    private static int boostOf(List<SearchHit> hits, String path) {
        for (SearchHit hit : hits) {
            if (hit.entry.path.equals(path)) {
                return hit.boost;
            }
        }
        return -1;
    }

    private static List<FileEntry> entries() {
        return Arrays.asList(
                new FileEntry("报告2026.pdf", "/storage/emulated/0/Documents/报告2026.pdf",
                        false, 1024, 1_700_000_000_000L),
                new FileEntry("test_image.jpg", "/storage/emulated/0/DCIM/test_image.jpg",
                        false, 2048, 1_700_000_100_000L),
                new FileEntry("test_image.jpeg", "/storage/emulated/0/DCIM/test_image.jpeg",
                        false, 4096, 1_700_000_200_000L),
                new FileEntry("测试文件.txt", "/storage/emulated/0/Download/测试文件.txt",
                        false, 512, 1_700_000_300_000L));
    }
}
