package com.lrtwjhs.lanjuan.ui;

import android.content.SharedPreferences;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;

import com.lrtwjhs.lanjuan.core.NameLimit;
import com.lrtwjhs.lanjuan.core.RestorePlan;
import com.lrtwjhs.lanjuan.data.AppDirs;
import com.lrtwjhs.lanjuan.data.IndexStore;
import com.lrtwjhs.lanjuan.data.StorageRoots;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 回收站数据层 360° 桌面测试：真 Trash + 真 StorageRoots 跑在 JVM 上，
 * Android 层用 tests/shim 的桩（假 Context/SharedPreferences/StorageManager，
 * 桩 FileOps.deleteTree 与真实现逐行一致，Ui/IndexStore 只记录调用）。
 * 文件操作全部落在真实临时目录，跑完删除。
 *
 * <p>与 Trash 同包：Item 的构造器是包私有，测试直接构造，无需在生产代码开测试口。
 *
 * <p>覆盖：移入 / 记录解析 / 孤儿识别与反推 / 恢复避让 / 彻底删除 /
 * 清空（含未登记、失败不双计）/ 60 天清理 / 天数边界 / 卷拔出 / 索引联动。
 */
public final class TrashTests {

    private static int passed = 0;
    private static final List<String> FAILURES = new ArrayList<>();
    private static int group = 0;

    /** 内存版 SharedPreferences：Trash 的 prefs() 每次拿到的都是同一份 store */
    private static final class MemPrefs implements SharedPreferences {
        final Map<String, String> store;

        MemPrefs(Map<String, String> store) {
            this.store = store;
        }

        @Override
        public Map<String, ?> getAll() {
            return new HashMap<String, Object>(store);
        }

        @Override
        public Editor edit() {
            return new MemEditor();
        }

        private final class MemEditor implements Editor {
            @Override
            public Editor putString(String key, String value) {
                store.put(key, value);
                return this;
            }

            @Override
            public Editor remove(String key) {
                store.remove(key);
                return this;
            }

            @Override
            public boolean commit() {
                return true;
            }

            @Override
            public void apply() {
            }
        }
    }

    private static final class TestContext extends android.app.Activity {
        final Map<String, String> trashStore = new HashMap<>();
        StorageManager storage;

        @Override
        public SharedPreferences getSharedPreferences(String name, int mode) {
            return new MemPrefs(trashStore);
        }

        @Override
        public Object getSystemService(String name) {
            return storage;
        }
    }

    private File tmp;
    private File internal;
    private File sd;
    private TestContext ctx;

    public static void main(String[] args) throws Exception {
        TrashTests t = new TrashTests();
        t.group1_moveIn();
        t.group2_duplicateNames();
        t.group3_directory();
        t.group4_noopAndOutside();
        t.group5_twoVolumes();
        t.group6_itemsParsing();
        t.group7_orphans();
        t.group8_restore();
        t.group9_restoreOrphan();
        t.group10_deleteForever();
        t.group12_purgeExpired();
        t.group13_daysLeftAndCount();
        t.group14_restorePlan();
        t.group15_batchTransactional();
        t.group16_stagingSweep();
        t.group17_purgeGuard();
        t.group18_nestedPicks();
        t.group19_noMedia();
        t.group20_badRecordName();
        t.group21_purgeBatchLimit();
        t.group22_longName();
        t.group23_tabInPath();
        t.group24_pruneGhosts();

        System.out.println("======== 揽卷回收站数据层测试 ========");
        System.out.println("通过 " + passed + " 项，失败 " + FAILURES.size() + " 项");
        for (String f : FAILURES) {
            System.out.println("  FAIL: " + f);
        }
        System.out.println("====================================");
        if (!FAILURES.isEmpty()) {
            System.exit(1);
        }
    }

    // ---------------- 基建 ----------------

    private void setUp() throws IOException {
        tmp = makeTempDir();
        internal = new File(tmp, "internal");
        sd = new File(tmp, "sdcard");
        check(internal.mkdirs() && sd.mkdirs(), "setUp 建存储根目录");
        ctx = new TestContext();
        setRoots(true, true);
        IndexStore.reset();
        Ui.resetToasts();
    }

    private void tearDown() {
        if (tmp != null) {
            deleteRecurse(tmp);
        }
    }

    /** 注入卷清单：shim 的 SDK_INT 默认 30（>=R），走 StorageManager 分支 */
    private void setRoots(boolean internalMounted, boolean sdMounted) {
        Build.VERSION.SDK_INT = Build.VERSION_CODES.R;
        Environment.setDirectory(internalMounted ? internal : new File("/nonexistent/volume"));
        List<StorageVolume> vols = new ArrayList<>();
        if (sdMounted) {
            vols.add(new StorageVolume(sd, "SD 卡", true));
        }
        ctx.storage = vols.isEmpty() ? null : new StorageManager(vols);
    }

    private File fileIn(File root, String rel) throws IOException {
        File f = new File(root, rel);
        File parent = f.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("mkdirs 失败: " + parent);
        }
        if (!f.createNewFile() && !f.exists()) {
            throw new IOException("createNewFile 失败: " + f);
        }
        FileWriter w = new FileWriter(f);
        w.write("content-of-" + f.getName());
        w.close();
        return f;
    }

    private File dirIn(File root, String rel) {
        File d = new File(root, rel);
        if (!d.mkdirs() && !d.isDirectory()) {
            throw new IllegalStateException("mkdirs 失败: " + d);
        }
        return d;
    }

    private File trashDir(File root) {
        return new File(root, ".lanjuan_trash");
    }

    private void moveToAsync(List<File> files, CountDownLatch done, String label) {
        Trash.moveTo(ctx, files, new Trash.Done() {
            @Override
            public void onDone() {
                done.countDown();
            }
        });
        await(done, label);
    }

    private void restoreAsync(Trash.Item item, CountDownLatch done, String label) {
        Trash.restore(ctx, item, new Trash.Done() {
            @Override
            public void onDone() {
                done.countDown();
            }
        });
        await(done, label);
    }

    private void restoreOrphanAsync(Trash.Orphan orphan, CountDownLatch done, String label) {
        Trash.restoreOrphan(ctx, orphan, new Trash.Done() {
            @Override
            public void onDone() {
                done.countDown();
            }
        });
        await(done, label);
    }

    private void deleteForeverAsync(Trash.Item item, CountDownLatch done, String label) {
        Trash.deleteForever(ctx, item, new Trash.Done() {
            @Override
            public void onDone() {
                done.countDown();
            }
        });
        await(done, label);
    }

    private void deleteOrphanAsync(Trash.Orphan orphan, CountDownLatch done, String label) {
        Trash.deleteOrphan(ctx, orphan, new Trash.Done() {
            @Override
            public void onDone() {
                done.countDown();
            }
        });
        await(done, label);
    }

    private void restoreAllAsync(List<Trash.Item> items, List<Trash.Orphan> orphans,
                                 CountDownLatch done, String label) {
        Trash.restoreAll(ctx, items, orphans, new Trash.Done() {
            @Override
            public void onDone() {
                done.countDown();
            }
        });
        await(done, label);
    }

    private void deleteAllAsync(List<Trash.Item> items, List<Trash.Orphan> orphans,
                                CountDownLatch done, String label) {
        Trash.deleteAllForever(ctx, items, orphans, new Trash.Done() {
            @Override
            public void onDone() {
                done.countDown();
            }
        });
        await(done, label);
    }

    private void await(CountDownLatch latch, String label) {
        try {
            if (!latch.await(5, TimeUnit.SECONDS)) {
                FAILURES.add(label + "：回调 5 秒未达");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            FAILURES.add(label + "：等待被打断");
        }
    }

    /** purgeExpired 没有回调，轮询等后台线程落盘 */
    private void until(String label, Callable<Boolean> cond) {
        long end = System.currentTimeMillis() + 5000;
        try {
            while (System.currentTimeMillis() < end) {
                if (cond.call()) {
                    return;
                }
                Thread.sleep(20);
            }
        } catch (Exception e) {
            FAILURES.add(label + "：等待异常 " + e);
            return;
        }
        FAILURES.add(label + "：条件 5 秒未达成");
    }

    /**
     * 等 toast 出现再断言。
     *
     * <p>自动清理是「先落盘、后弹提示」：{@code purgeNow} 里先删文件写记录，之后才
     * {@code Ui.toast}。用例只等到「记录已摘掉」就立刻查提示，正好撞上中间那段窗口期——
     * 本机 2026-10-31 就因此偶发失败过一次。这里给提示留出独立的等待时间。
     */
    private static void checkToast(String fragment, String label) {
        long end = System.currentTimeMillis() + 2000;
        while (System.currentTimeMillis() < end && !Ui.toasted(fragment)) {
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (Ui.toasted(fragment)) {
            check(true, label);
        } else {
            FAILURES.add(label + "（期望含「" + fragment + "」，实际提示 " + Ui.TOASTS + "）");
        }
    }

    private static void check(boolean cond, String label) {
        if (cond) {
            passed++;
        } else {
            FAILURES.add(label);
        }
    }

    private static void eq(Object actual, Object expected, String label) {
        check(expected.equals(actual), label + "（期望 " + expected + "，实际 " + actual + "）");
    }

    private static void nextGroup(String title) {
        group++;
        System.out.println(group + ". " + title);
    }

    private static File makeTempDir() throws IOException {
        File dir = File.createTempFile("lanjuan-trash-test", "");
        if (!dir.delete() || !dir.mkdirs()) {
            throw new IOException("临时目录创建失败");
        }
        return dir;
    }

    private static void deleteRecurse(File f) {
        File[] children = f.listFiles();
        if (children != null) {
            for (File c : children) {
                deleteRecurse(c);
            }
        }
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private static void fileWrite(File f) throws IOException {
        FileWriter w = new FileWriter(f);
        w.write("x");
        w.close();
    }

    private static boolean isDigits(String s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /** 找记录值指向该原路径的 key */
    private String trashKeyOf(File f) {
        for (Map.Entry<String, String> e : ctx.trashStore.entrySet()) {
            if (e.getValue().startsWith(f.getAbsolutePath() + "\t")) {
                return e.getKey();
            }
        }
        return "";
    }

    // ---------------- 测试组 ----------------

    private void group1_moveIn() throws Exception {
        nextGroup("移入：单文件移入、登记、索引联动");
        setUp();
        try {
            File src = fileIn(internal, "Documents/报告.docx");
            moveToAsync(java.util.Collections.singletonList(src), new CountDownLatch(1), "moveTo 单文件");

            check(!src.exists(), "原文件已离开原位");
            File[] trashed = realList(trashDir(internal));
            eq(trashed.length, 1, "回收站目录有 1 个文件");
            check(trashed[0].getName().endsWith("_报告.docx"), "回收站名带时间戳前缀");
            eq(ctx.trashStore.size(), 1, "prefs 里 1 条记录");
            String value = ctx.trashStore.values().iterator().next();
            check(value.startsWith(src.getAbsolutePath() + "\t"), "记录值=原路径+Tab+时间戳");
            String ts = value.substring(value.lastIndexOf('\t') + 1);
            check(ts.length() == 13 && isDigits(ts), "时间戳是 13 位毫秒");

            eq(IndexStore.get(ctx).removedPaths.size(), 1, "索引移除 1 条");
            eq(IndexStore.get(ctx).removedPaths.get(0), src.getAbsolutePath(), "索引移除的是原路径");
            check(IndexStore.get(ctx).persistCount > 0, "索引已 persist");
            check(Ui.toasted("已移入回收站 1 项"), "toast 报告成功 1 项");
            check(!Ui.toasted("失败"), "无失败提示");
        } finally {
            tearDown();
        }
    }

    private void group2_duplicateNames() throws Exception {
        nextGroup("移入：同名文件两次不互相覆盖");
        setUp();
        try {
            File a = fileIn(internal, "Docs/a.txt");
            moveToAsync(java.util.Collections.singletonList(a), new CountDownLatch(1), "moveTo 第一次");

            File b = fileIn(internal, "Docs/a.txt"); // 同名新文件
            moveToAsync(java.util.Collections.singletonList(b), new CountDownLatch(1), "moveTo 第二次");

            File[] trashed = realList(trashDir(internal));
            eq(trashed.length, 2, "回收站里两个文件");
            eq(ctx.trashStore.size(), 2, "两条记录");
            boolean bothRecorded = true;
            for (File f : trashed) {
                if (!ctx.trashStore.containsKey(f.getName())) {
                    bothRecorded = false;
                }
            }
            check(bothRecorded, "每个回收站文件都有对应记录（uniqueTarget 防覆盖）");
        } finally {
            tearDown();
        }
    }

    private void group3_directory() throws Exception {
        nextGroup("移入：整个目录连子文件一起进回收站");
        setUp();
        try {
            File dir = dirIn(internal, "Projects/老项目");
            fileIn(new File(dir, "子目录"), "readme.txt");
            fileIn(dir, "b.txt");
            moveToAsync(java.util.Collections.singletonList(dir), new CountDownLatch(1), "moveTo 目录");

            check(!dir.exists(), "原目录已离开");
            File trashed = realList(trashDir(internal))[0];
            check(trashed.isDirectory(), "回收站里是目录");
            eq(new File(trashed, "b.txt").exists(), true, "子文件跟着进来了");
            eq(Trash.items(ctx).size(), 1, "一条记录");
        } finally {
            tearDown();
        }
    }

    private void group4_noopAndOutside() throws Exception {
        nextGroup("移入：空列表/null/不存在文件/存储根外");
        setUp();
        try {
            Trash.moveTo(ctx, new ArrayList<File>(), null);
            eq(ctx.trashStore.size(), 0, "空列表：无记录");
            eq(Ui.TOASTS.size(), 0, "空列表：无 toast");
            check(Trash.items(ctx).isEmpty(), "空列表：items 为空");

            Trash.moveTo(ctx, null, null);
            eq(Ui.TOASTS.size(), 0, "null 列表：无 toast");

            List<File> ghost = new ArrayList<>();
            ghost.add(new File(internal, "没有这个文件.txt"));
            moveToAsync(ghost, new CountDownLatch(1), "moveTo 幽灵文件");
            eq(ctx.trashStore.size(), 0, "幽灵文件：无记录");

            // 存储根外（tmp 根本身不在任何卷下）：dirFor 返回 null → 预检不过，整批不动
            File outside = fileIn(tmp, "outside.txt");
            List<File> out = new ArrayList<>();
            out.add(outside);
            moveToAsync(out, new CountDownLatch(1), "moveTo 根外文件");
            check(outside.exists(), "根外文件保留原位");
            eq(ctx.trashStore.size(), 0, "根外文件：无记录");
            check(Ui.toasted("删除失败"), "toast 报告删除失败");
            check(!Ui.toasted("1 项失败"), "不再出现「部分失败」式提示（要么整批成，要么整批不成）");

            // 事务级核心断言：批里混入一个搬不动的项，能搬的那一项也不能动
            Ui.resetToasts();
            File good = fileIn(internal, "good.txt");
            File stuck = fileIn(tmp, "stuck.txt");
            List<File> mixed = new ArrayList<>();
            mixed.add(good);
            mixed.add(stuck);
            moveToAsync(mixed, new CountDownLatch(1), "moveTo 混合批");
            check(good.exists(), "混合批：能搬的那项也留在原位（整批回滚）");
            eq(ctx.trashStore.size(), 0, "混合批：一条记录都不写");
            eq(Trash.items(ctx).size(), 0, "混合批：回收站列表为空");
            check(Ui.toasted("删除失败"), "混合批：提示删除失败");
        } finally {
            tearDown();
        }
    }

    private void group5_twoVolumes() throws Exception {
        nextGroup("双卷：各卷文件进各卷回收站");
        setUp();
        try {
            File inA = fileIn(internal, "a.txt");
            File inB = fileIn(sd, "DCIM/b.jpg");
            List<File> files = new ArrayList<>();
            files.add(inA);
            files.add(inB);
            moveToAsync(files, new CountDownLatch(1), "moveTo 双卷");

            eq(realItems(trashDir(internal)), 1, "内部存储回收站 1 个");
            eq(realItems(trashDir(sd)), 1, "存储卡回收站 1 个");
            eq(ctx.trashStore.size(), 2, "两条记录");
            File sdTrashed = realList(trashDir(sd))[0];
            check(ctx.trashStore.get(sdTrashed.getName())
                    .startsWith(inB.getAbsolutePath() + "\t"), "SD 文件的记录指向 SD 原路径");
        } finally {
            tearDown();
        }
    }

    private void group6_itemsParsing() throws Exception {
        nextGroup("记录解析：倒序、损坏记录也要列出来");
        setUp();
        try {
            File a = fileIn(internal, "a.txt");
            File b = fileIn(internal, "b.txt");
            moveToAsync(java.util.Collections.singletonList(a), new CountDownLatch(1), "moveTo a");
            Thread.sleep(5); // 保证删除时间可区分
            moveToAsync(java.util.Collections.singletonList(b), new CountDownLatch(1), "moveTo b");

            List<Trash.Item> items = Trash.items(ctx);
            eq(items.size(), 2, "两条记录");
            check(items.get(0).deletedAt >= items.get(1).deletedAt, "按删除时间倒序");
            eq(items.get(0).originalPath, b.getAbsolutePath(), "新删的在前，路径解析正确");

            // 损坏记录：缺时间戳 → 仍列出（deletedAt=0），不能变成看不见的僵尸
            ctx.trashStore.put("broken_name", "只有路径没有时间戳");
            List<Trash.Item> after = Trash.items(ctx);
            eq(after.size(), 3, "损坏记录也列出");
            boolean foundBroken = false;
            for (Trash.Item it : after) {
                if (it.trashName.equals("broken_name")) {
                    foundBroken = true;
                    eq(it.originalPath, "只有路径没有时间戳", "损坏记录 path 段解析");
                    eq(it.deletedAt, 0L, "损坏记录时间戳为 0");
                }
            }
            check(foundBroken, "损坏记录在列表中");
        } finally {
            tearDown();
        }
    }

    private void group7_orphans() throws Exception {
        nextGroup("孤儿：识别、原名反推、排序、已登记剔除");
        setUp();
        try {
            File t = trashDir(internal);
            check(t.mkdirs(), "回收站目录");
            fileWrite(new File(t, "1700000000000_报告.docx"));
            fileWrite(new File(t, "1700000000000_1_报告.docx"));   // 冲突序号段：保留不剥
            fileWrite(new File(t, "2023年报.pdf"));                 // 无时间戳前缀
            fileWrite(new File(t, "1234_短前缀.txt"));              // 前缀不足 13 位
            fileWrite(new File(t, "17000abc0000_非数字.txt"));      // 前缀非纯数字
            check(trashDir(sd).mkdirs(), "SD 回收站目录");
            fileWrite(new File(trashDir(sd), "1700000000001_卡上照片.jpg"));

            // 已登记项不算孤儿
            fileWrite(new File(t, "1690000000000_已登记.txt"));
            ctx.trashStore.put("1690000000000_已登记.txt", "/x/y/已登记.txt\t1690000000000");

            List<Trash.Orphan> orphans = Trash.orphans(ctx);
            eq(orphans.size(), 6, "6 个孤儿（5 内部 + 1 SD）");

            boolean stripped = false, keptSerial = false, noPrefix = false, shortPrefix = false,
                    nonDigits = false, sdFound = false, recordedExcluded = true;
            for (Trash.Orphan o : orphans) {
                if (o.trashName.equals("1700000000000_报告.docx")) {
                    stripped = o.originalName.equals("报告.docx");
                    eq(o.rootLabel, "内部存储", "卷标来自 StorageRoots");
                    eq(o.rootDir, internal, "恢复落点是所在存储根");
                } else if (o.trashName.equals("1700000000000_1_报告.docx")) {
                    keptSerial = o.originalName.equals("1_报告.docx");
                } else if (o.trashName.equals("2023年报.pdf")) {
                    noPrefix = o.originalName.equals("2023年报.pdf");
                } else if (o.trashName.equals("1234_短前缀.txt")) {
                    shortPrefix = o.originalName.equals("1234_短前缀.txt");
                } else if (o.trashName.equals("17000abc0000_非数字.txt")) {
                    nonDigits = o.originalName.equals("17000abc0000_非数字.txt");
                } else if (o.trashName.equals("1700000000001_卡上照片.jpg")) {
                    sdFound = o.rootLabel.equals("SD 卡") && o.rootDir.equals(sd);
                } else if (o.trashName.equals("1690000000000_已登记.txt")) {
                    recordedExcluded = false;
                }
            }
            check(stripped, "13 位时间戳前缀剥掉");
            check(keptSerial, "冲突序号段保留（不猜着剥）");
            check(noPrefix, "无前缀名字原样保留");
            check(shortPrefix, "不足 13 位的数字前缀不剥");
            check(nonDigits, "非纯数字前缀不剥");
            check(sdFound, "SD 卷孤儿正确归属");
            check(recordedExcluded, "已登记名字不算孤儿");

            // 排序：名字倒序（等长时间戳即时间倒序）
            check(orphans.get(0).trashName.compareTo(
                    orphans.get(orphans.size() - 1).trashName) > 0, "孤儿按名字倒序");

            // 孤儿只读不写：扫描前后回收站目录内容一致
            // （目录里 6 个文件：5 个孤儿 + 1 个已登记）
            eq(realItems(trashDir(internal)), 6, "扫描不动文件");
        } finally {
            tearDown();
        }
    }

    private void group8_restore() throws Exception {
        nextGroup("恢复：原位、避让、源丢失、卷拔出、坏路径");
        setUp();
        try {
            // 1) 正常恢复
            File src = fileIn(internal, "Docs/报告.docx");
            moveToAsync(java.util.Collections.singletonList(src), new CountDownLatch(1), "moveTo 恢复用");
            Trash.Item item = Trash.items(ctx).get(0);
            restoreAsync(item, new CountDownLatch(1), "restore 正常");
            check(src.exists(), "文件回到原位");
            eq(ctx.trashStore.size(), 0, "记录已删");
            check(!new File(trashDir(internal), item.trashName).exists(), "回收站里没了");
            eq(IndexStore.get(ctx).addedSubtrees.get(0), src.getAbsolutePath(), "索引补登恢复后路径");
            check(Ui.toasted("已恢复 报告.docx"), "toast 报告恢复");

            // 2) 原位被占用 → 「(恢复)」插在扩展名之前
            File src2 = fileIn(internal, "Docs/合同.pdf");
            moveToAsync(java.util.Collections.singletonList(src2), new CountDownLatch(1), "moveTo 避让用");
            fileIn(internal, "Docs/合同.pdf"); // 占住原位
            Trash.Item item2 = Trash.items(ctx).get(0);
            restoreAsync(item2, new CountDownLatch(1), "restore 避让");
            check(new File(internal, "Docs/合同 (恢复).pdf").exists(), "避让名=(恢复) 在扩展名前");
            check(new File(internal, "Docs/合同.pdf").exists(), "占位文件没被动");
            eq(ctx.trashStore.size(), 0, "避让成功也删记录");

            // 3) 目录恢复避让：后缀在尾部
            File dir = dirIn(internal, "备份");
            moveToAsync(java.util.Collections.singletonList(dir), new CountDownLatch(1), "moveTo 目录避让用");
            dirIn(internal, "备份");
            Trash.Item item3 = Trash.items(ctx).get(0);
            restoreAsync(item3, new CountDownLatch(1), "restore 目录避让");
            check(new File(internal, "备份 (恢复)").isDirectory(), "目录避让=(恢复) 在尾部");

            // 4) 源丢失 → 删记录（幽灵清理），toast 说清
            File ghost = fileIn(internal, "ghost.txt");
            moveToAsync(java.util.Collections.singletonList(ghost), new CountDownLatch(1), "moveTo 幽灵恢复用");
            Trash.Item item4 = Trash.items(ctx).get(0);
            check(new File(trashDir(internal), item4.trashName).delete(), "手工删回收站实体");
            restoreAsync(item4, new CountDownLatch(1), "restore 源丢失");
            eq(ctx.trashStore.size(), 0, "源丢失：记录一并删掉");
            check(Ui.toasted("文件可能已被清除"), "toast 说明源丢失");

            // 5) 卷拔出 → 保留记录，绝不变成孤儿（先插卡移入，再拔卡恢复）
            setRoots(true, true);
            File sdFile = fileIn(sd, "卡/照片.jpg");
            moveToAsync(java.util.Collections.singletonList(sdFile), new CountDownLatch(1), "moveTo SD");
            eq(realItems(trashDir(sd)), 1, "SD 文件已移入");
            setRoots(true, false); // 拔卡
            Trash.Item item5 = null;
            for (Trash.Item it : Trash.items(ctx)) {
                if (it.originalPath.equals(sdFile.getAbsolutePath())) {
                    item5 = it;
                }
            }
            check(item5 != null, "SD 记录可取到");
            final int before = ctx.trashStore.size();
            restoreAsync(item5, new CountDownLatch(1), "restore 卷拔出");
            eq(ctx.trashStore.size(), before, "卷拔出：记录保留");
            check(Ui.toasted("原存储卷未就绪"), "toast 提示卷未就绪");
            eq(Trash.orphans(ctx).size(), 0, "卷拔出不会把文件变成孤儿（记录还在）");

            // 6) 损坏记录（空原路径）恢复：不崩、记录保留
            ctx.trashStore.put("1700000000000_坏记录.txt", "\t1700000000000");
            fileWrite(new File(trashDir(internal), "1700000000000_坏记录.txt"));
            Trash.Item brokenItem = null;
            for (Trash.Item it : Trash.items(ctx)) {
                if (it.trashName.equals("1700000000000_坏记录.txt")) {
                    brokenItem = it;
                }
            }
            check(brokenItem != null, "坏记录可取到");
            restoreAsync(brokenItem, new CountDownLatch(1), "restore 坏记录");
            check(Ui.toasted("恢复失败"), "坏记录恢复失败有提示");
            check(ctx.trashStore.containsKey("1700000000000_坏记录.txt"), "坏记录保留（文件不失联）");
        } finally {
            tearDown();
        }
    }

    private void group9_restoreOrphan() throws Exception {
        nextGroup("孤儿恢复：落存储根根目录、重名避让、源丢失");
        setUp();
        try {
            File t = trashDir(internal);
            check(t.mkdirs(), "回收站目录");
            File o = new File(t, "1700000000000_报告.docx");
            fileWrite(o);
            List<Trash.Orphan> orphans = Trash.orphans(ctx);
            eq(orphans.size(), 1, "1 个孤儿");
            restoreOrphanAsync(orphans.get(0), new CountDownLatch(1), "restoreOrphan 正常");
            check(new File(internal, "报告.docx").exists(), "落到存储根根目录、原名还原");
            check(!o.exists(), "回收站里没了");
            check(Ui.toasted("已恢复到 内部存储"), "toast 说明落点");

            // 重名避让
            fileWrite(new File(t, "1700000000001_报告.docx"));
            List<Trash.Orphan> again = Trash.orphans(ctx);
            eq(again.size(), 1, "重名场景仍有 1 个孤儿");
            restoreOrphanAsync(again.get(0), new CountDownLatch(1), "restoreOrphan 重名");
            check(new File(internal, "报告 (恢复).docx").exists(), "重名避让、后缀在扩展名前");

            // 源丢失
            File o3 = new File(t, "1700000000002_没了.txt");
            fileWrite(o3);
            List<Trash.Orphan> third = Trash.orphans(ctx);
            eq(third.size(), 1, "源丢失场景 1 个孤儿");
            check(o3.delete(), "手工删孤儿实体");
            restoreOrphanAsync(third.get(0), new CountDownLatch(1), "restoreOrphan 源丢失");
            check(Ui.toasted("文件可能已被移除"), "源丢失有提示");
        } finally {
            tearDown();
        }
    }

    private void group10_deleteForever() throws Exception {
        nextGroup("彻底删除：正常、幽灵记录、卷拔出；孤儿删除");
        setUp();
        try {
            File src = fileIn(internal, "机密.txt");
            moveToAsync(java.util.Collections.singletonList(src), new CountDownLatch(1), "moveTo 删除用");
            Trash.Item item = Trash.items(ctx).get(0);
            deleteForeverAsync(item, new CountDownLatch(1), "deleteForever 正常");
            eq(ctx.trashStore.size(), 0, "文件与记录都没了");
            check(!Ui.toasted("删除失败"), "成功无失败提示");

            // 幽灵记录：文件早没了 → 记录顺手清掉
            // （原路径必须在已挂载卷下，trashFile 才可解析；卷外的路径按「卷不可用」保守保留）
            ctx.trashStore.put("1699999999999_幽灵.txt",
                    new File(internal, "幽灵.txt").getAbsolutePath() + "\t1699999999999");
            Trash.Item ghost = null;
            for (Trash.Item it : Trash.items(ctx)) {
                if (it.trashName.equals("1699999999999_幽灵.txt")) {
                    ghost = it;
                }
            }
            deleteForeverAsync(ghost, new CountDownLatch(1), "deleteForever 幽灵");
            eq(ctx.trashStore.size(), 0, "幽灵记录被清掉");

            // 卷拔出 → 删不掉、记录保留
            setRoots(true, true);
            File sdFile = fileIn(sd, "x.jpg");
            moveToAsync(java.util.Collections.singletonList(sdFile), new CountDownLatch(1), "moveTo SD 删除用");
            setRoots(true, false);
            Trash.Item sdItem = null;
            for (Trash.Item it : Trash.items(ctx)) {
                if (it.originalPath.equals(sdFile.getAbsolutePath())) {
                    sdItem = it;
                }
            }
            deleteForeverAsync(sdItem, new CountDownLatch(1), "deleteForever 卷拔出");
            eq(ctx.trashStore.size(), 1, "卷拔出：记录保留");
            check(Ui.toasted("删除失败"), "toast 报失败");

            // 孤儿删除
            File t = trashDir(internal);
            File o = new File(t, "1700000000000_孤儿.bin");
            fileWrite(o);
            List<Trash.Orphan> orphans = Trash.orphans(ctx);
            eq(orphans.size(), 1, "1 个孤儿");
            deleteOrphanAsync(orphans.get(0), new CountDownLatch(1), "deleteOrphan");
            check(!o.exists(), "孤儿实体删除");
        } finally {
            tearDown();
        }
    }

    private void group12_purgeExpired() throws Exception {
        nextGroup("60 天清理：过期删、未过期留、损坏与孤儿不动、卷拔出留");
        setUp();
        try {
            long now = System.currentTimeMillis();
            File old = fileIn(internal, "旧文件.txt");
            moveToAsync(java.util.Collections.singletonList(old), new CountDownLatch(1), "moveTo 过期用");
            String oldName = realList(trashDir(internal))[0].getName();
            // 改成 61 天前
            ctx.trashStore.put(oldName, old.getAbsolutePath() + "\t" + (now - 61L * 86400000L));

            File fresh = fileIn(internal, "新文件.txt");
            moveToAsync(java.util.Collections.singletonList(fresh), new CountDownLatch(1), "moveTo 新鲜用");

            // 损坏记录 + 孤儿：都不许被动
            ctx.trashStore.put("broken", "路径\t不是数字");
            File orphan = new File(trashDir(internal), "1700000000000_孤儿.txt");
            fileWrite(orphan);

            Trash.purgeExpired(ctx);
            until("purge 完成", new Callable<Boolean>() {
                @Override
                public Boolean call() {
                    return !ctx.trashStore.containsKey(oldName);
                }
            });
            check(!old.exists(), "过期文件已删");
            check(!ctx.trashStore.containsKey(oldName), "过期记录已删");
            // fresh 移入后原位本来就没有了：要查的是回收站里的实体与记录都还在
            String freshKey = trashKeyOf(fresh);
            check(!freshKey.isEmpty(), "未过期记录保留");
            check(new File(trashDir(internal), freshKey).exists(), "未过期文件保留在回收站");
            check(ctx.trashStore.containsKey("broken"), "损坏记录保留");
            check(orphan.exists(), "孤儿不动（无记录不参与清理）");
            checkToast("回收站已自动删除 1 项超过 60 天的文件", "自动清理后一条汇总提示");
            check(!new File(internal, ".lanjuan_txn").exists(), "清理后暂存区不残留");

            // 卷拔出的过期记录保留
            setRoots(true, true);
            File sdFile = fileIn(sd, "卡上.txt");
            moveToAsync(java.util.Collections.singletonList(sdFile), new CountDownLatch(1), "moveTo SD 过期用");
            String sdTrashName = realList(trashDir(sd))[0].getName();
            ctx.trashStore.put(sdTrashName, sdFile.getAbsolutePath() + "\t"
                    + (now - 61L * 86400000L));
            setRoots(true, false); // 拔卡
            Trash.purgeExpired(ctx);
            Thread.sleep(500); // 无回调，给足后台时间（操作量极小）
            check(ctx.trashStore.containsKey(sdTrashName), "卷拔出：过期记录保留，等卡回来再清");

            // 幽灵记录：卷还在、文件已被外部删掉，记录却留着。
            // 旧实现按「文件存在的那个卷」定位，找不到就直接跳过 —— 这条记录永远过期不掉，
            // 每次进前台白扫一遍。改成按记录里的原路径定位后必须能摘掉。
            setRoots(true, true);
            File ghost = fileIn(internal, "幽灵.txt");
            moveToAsync(java.util.Collections.singletonList(ghost), new CountDownLatch(1), "moveTo 幽灵用");
            final String ghostKey = trashKeyOf(ghost);
            check(!ghostKey.isEmpty(), "幽灵用例：记录已建");
            ctx.trashStore.put(ghostKey, ghost.getAbsolutePath() + "\t" + (now - 61L * 86400000L));
            //noinspection ResultOfMethodCallIgnored
            FileOps.deleteTree(new File(trashDir(internal), ghostKey)); // 模拟被外部清掉
            check(!new File(trashDir(internal), ghostKey).exists(), "幽灵用例：实体已不在");
            Ui.resetToasts();
            Trash.purgeExpired(ctx);
            until("幽灵记录清理", new Callable<Boolean>() {
                @Override
                public Boolean call() {
                    return !ctx.trashStore.containsKey(ghostKey);
                }
            });
            check(!ctx.trashStore.containsKey(ghostKey), "卷在但文件没了：过期记录也要摘掉");
            // 这一轮真正被删的文件只有「卡上.txt」那一个（卡回来了，它的过期项这次才清得掉）；
            // 幽灵记录只是摘记录、不产生删除，所以条数必须是 1 而不是 2
            checkToast("回收站已自动删除 1 项超过 60 天的文件", "幽灵记录不计入清理条数");
            check(!ctx.trashStore.containsKey(sdTrashName), "卡回来补清：过期项与记录一并清掉");
        } finally {
            tearDown();
        }
    }

    private void group13_daysLeftAndCount() throws Exception {
        nextGroup("天数边界与总数：60/1/0、count 含孤儿");
        // daysLeft 纯时间运算，无需文件环境
        long now = System.currentTimeMillis();
        long day = 86400000L;
        eq(new Trash.Item("a", "/p/a", now).daysLeft(), 60L, "刚删=剩 60 天");
        eq(new Trash.Item("b", "/p/b", now - 59L * day - 3600000L).daysLeft(), 1L,
                "59 天+1 小时前=剩 1 天（不足一天进一）");
        eq(new Trash.Item("c", "/p/c", now - 60L * day).daysLeft(), 0L, "满 60 天=0（已过期）");
        eq(new Trash.Item("d", "/p/d", now - 61L * day).daysLeft(), 0L, "超期=0");
        eq(new Trash.Item("e", "/p/e", 0L).daysLeft(), 0L, "损坏时间戳=0");

        // count：记录 + 孤儿
        setUp();
        try {
            File src = fileIn(internal, "x.txt");
            moveToAsync(java.util.Collections.singletonList(src), new CountDownLatch(1), "moveTo count 用");
            fileWrite(new File(trashDir(internal), "1700000000000_孤儿.txt"));
            eq(Trash.count(ctx), 2, "count=记录1+孤儿1");
        } finally {
            tearDown();
        }
    }

    /** 14. 放回预检分类（RestorePlan）：互斥判定与置顶排序键 */
    private void group14_restorePlan() throws Exception {
        nextGroup("放回预检分类：孤儿 / 路径不可解析 / 目录缺失 / 重名 / 正常");
        try {
            setUp();

            // 孤儿与空目标一律 NO_PLACE，priority 最高
            eq(RestorePlan.classify(true, null), RestorePlan.NO_PLACE, "孤儿→无原位置");
            eq(RestorePlan.classify(true, fileIn(internal, "存在.txt")),
                    RestorePlan.NO_PLACE, "孤儿带目标仍→无原位置（互斥）");
            eq(RestorePlan.classify(false, null), RestorePlan.NO_PLACE, "目标为空→无原位置");

            // 原目录不存在 → 重建；即便别处存在同名也不判重名（互斥顺序）
            File missing = new File(internal, "已消失目录/报告.docx");
            dirIn(internal, "别处");
            fileIn(internal, "别处/报告.docx");
            eq(RestorePlan.classify(false, missing), RestorePlan.REBUILD, "父目录缺失→重建");

            // 原目录存在 + 同名占用 → 重名
            dirIn(internal, "DCIM/Camera");
            fileIn(internal, "DCIM/Camera/IMG_1.jpg");
            eq(RestorePlan.classify(false, new File(internal, "DCIM/Camera/IMG_1.jpg")),
                    RestorePlan.DUP, "同名占用→重名");
            eq(RestorePlan.classify(false, new File(internal, "DCIM/Camera/IMG_2.jpg")),
                    RestorePlan.NORMAL, "父目录在且无同名→正常");

            // 父路径存在但不是目录：恢复时 mkdirs 建不出来、rename 也落不下去。
            // 旧判定只看 exists()，会把这种项标成「正常」，用户点恢复才发现失败
            fileIn(internal, "占位文件");
            eq(RestorePlan.classify(false, new File(internal, "占位文件/报告.docx")),
                    RestorePlan.REBUILD, "父路径是文件→不算正常");

            // 置顶排序键：重 < 创 < 无原位置 < 正常；flagged 求和
            check(RestorePlan.DUP < RestorePlan.REBUILD, "排序：重<创");
            check(RestorePlan.REBUILD < RestorePlan.NO_PLACE, "排序：创<无原位置");
            check(RestorePlan.NO_PLACE < RestorePlan.NORMAL, "排序：无原位置<正常");
            eq(RestorePlan.flagged(2, 3, 4), 9, "flagged 求和");
        } finally {
            tearDown();
        }
    }

    /** 15. 批量操作的事务性：整批成功/整批退回，结果只发一条提示 */
    private void group15_batchTransactional() throws Exception {
        nextGroup("批量：整批提交、暂存区不残留、一条提示");
        setUp();
        try {
            // 批量移入 3 项（含一个目录）：三条记录、一条提示
            File a = fileIn(internal, "a.txt");
            File b = fileIn(internal, "b.txt");
            File dir = dirIn(internal, "归档");
            fileWrite(new File(dir, "inner.txt"));
            List<File> files = new ArrayList<>();
            files.add(a);
            files.add(b);
            files.add(dir);
            moveToAsync(files, new CountDownLatch(1), "moveTo 批量 3 项");
            eq(Trash.items(ctx).size(), 3, "三条记录");
            check(Ui.toasted("已移入回收站 3 项"), "提示汇总 3 项");
            eq(Ui.TOASTS.size(), 1, "批量移入只发一条提示");
            eq(IndexStore.get(ctx).removedPaths.size(), 3, "索引批量摘除 3 条");

            // 批量彻底删除：走两段式，删净 + 记录清空 + 暂存区不留空壳
            Ui.resetToasts();
            deleteAllAsync(Trash.items(ctx), new ArrayList<Trash.Orphan>(),
                    new CountDownLatch(1), "deleteAll 3 项");
            eq(Trash.items(ctx).size(), 0, "批量彻底删除后无记录");
            eq(realItems(trashDir(internal)), 0, "回收站目录已空");
            check(!new File(internal, ".lanjuan_txn").exists(), "暂存目录不留空壳");
            check(Ui.toasted("已彻底删除 3 项"), "提示汇总删除 3 项");
            eq(Ui.TOASTS.size(), 1, "批量彻底删除只发一条提示");

            // 批量放回 2 项：都回原位、记录清空、一条提示
            Ui.resetToasts();
            File c = fileIn(internal, "c.txt");
            File d = fileIn(internal, "d.txt");
            List<File> two = new ArrayList<>();
            two.add(c);
            two.add(d);
            moveToAsync(two, new CountDownLatch(1), "moveTo 批量 2 项");
            check(!c.exists() && !d.exists(), "两项都已离开原位");
            Ui.resetToasts();
            IndexStore.reset();
            TransferProgress.reset();
            restoreAllAsync(Trash.items(ctx), new ArrayList<Trash.Orphan>(),
                    new CountDownLatch(1), "restoreAll 2 项");
            check(c.exists() && d.exists(), "两项都回到原位");
            eq(Trash.items(ctx).size(), 0, "放回后记录清空");
            check(Ui.toasted("已放回 2 项"), "提示汇总放回 2 项");
            eq(Ui.TOASTS.size(), 1, "批量放回只发一条提示");
            eq(IndexStore.get(ctx).addedSubtrees.size(), 2, "索引批量补录 2 条");
            check(TransferProgress.EVENTS.contains("正在放回原处"), "放回有进度框");
            check(TransferProgress.lastUpdate() != null, "进度框收到刷新");
            check(TransferProgress.lastUpdate().endsWith("/2"),
                    "放回按顶层项数计数（总数 2，不是把子项铺开）");
        } finally {
            tearDown();
        }
    }

    /**
     * 暂存区清扫：彻底删除是两段式，进程在「已搬进暂存区、还没删完」时被杀，
     * 文件就滞留在 {@code .lanjuan_txn} 里——记录还在所以回收站照常显示，实体却看不见，
     * 用户点彻底删除只会被告知「文件已不在回收站，记录已清理」，文件从此永久占空间。
     */
    private void group16_stagingSweep() throws Exception {
        nextGroup("暂存区清扫：被中断的彻底删除，下次进前台退回回收站");
        setUp();
        try {
            // 造出「搬进暂存区、还没删完」的真实中间态
            File f = fileIn(internal, "被中断.txt");
            moveToAsync(java.util.Collections.singletonList(f), new CountDownLatch(1), "moveTo 中断用");
            String key = trashKeyOf(f);
            File entity = new File(trashDir(internal), key);
            check(entity.exists(), "中断用例：实体已在回收站");
            File batch = dirIn(new File(internal, ".lanjuan_txn"),
                    String.valueOf(System.currentTimeMillis() - 10L * 60 * 1000L)); // 10 分钟前
            check(entity.renameTo(new File(batch, key)), "中断用例：搬到暂存区");
            check(!entity.exists(), "中断用例：回收站里暂时没有实体");

            Ui.resetToasts();
            Trash.purgeExpired(ctx);
            until("暂存区清扫完成", new Callable<Boolean>() {
                @Override
                public Boolean call() {
                    return !new File(internal, ".lanjuan_txn").exists();
                }
            });
            check(new File(trashDir(internal), key).exists(), "残留已退回回收站");
            check(ctx.trashStore.containsKey(key), "记录仍在，退回后是正常项");
            checkToast("上次未删完的 1 项已退回回收站", "退回有提示");
            check(!Ui.toasted("已自动清理"), "只退回、没清理时不弹清理提示");

            // 退回之后「再点一次彻底删除」真的删得掉（修复前这一步会假成功、文件留在暂存区）
            Ui.resetToasts();
            deleteForeverAsync(Trash.items(ctx).get(0), new CountDownLatch(1), "退回后再删");
            check(!new File(trashDir(internal), key).exists(), "退回后再删：实体真的没了");
            check(Trash.items(ctx).isEmpty(), "退回后再删：记录已清");
            check(!new File(internal, ".lanjuan_txn").exists(), "退回后再删：暂存区无残留");

            // 未满 60 秒的批次可能正在跑，一律不碰
            File fresh = dirIn(new File(internal, ".lanjuan_txn"),
                    String.valueOf(System.currentTimeMillis()));
            File running = new File(fresh, "1700000000000_跑批中.txt");
            fileWrite(running);
            Trash.purgeExpired(ctx);
            Thread.sleep(400);
            check(running.exists(), "未满 60 秒的批次不碰（可能正在删）");

            // 无记录的残留也要退回：它会以「未登记」的样子出现在回收站，用户能看见能删，
            // 绝不静默删掉——万一记录只是丢了，文件本身还是用户的数据
            File holder2 = new File(internal, ".lanjuan_txn");
            File orphanBatch = dirIn(holder2, String.valueOf(System.currentTimeMillis() - 20L * 60 * 1000L));
            File orphanEntity = new File(orphanBatch, "1600000000000_无主.txt");
            fileWrite(orphanEntity);
            Trash.purgeExpired(ctx);
            until("无主残留退回", new Callable<Boolean>() {
                @Override
                public Boolean call() {
                    return new File(trashDir(internal), "1600000000000_无主.txt").exists();
                }
            });
            check(new File(trashDir(internal), "1600000000000_无主.txt").exists(),
                    "无记录残留也退回回收站（不静默删）");
            check(!Trash.orphans(ctx).isEmpty(), "退回来的无主项能被回收站列出来");
        } finally {
            tearDown();
        }
    }

    /**
     * 自动清理的重入闸与完成后回调：onResume 每次都调，快速切前后台会叠出多条线程
     * 各自扫同一份记录；跑完还必须回头让回收站页重读，否则列表停在清理前。
     */
    private void group17_purgeGuard() throws Exception {
        nextGroup("自动清理：只跑一条、只弹一条、跑完回调刷新");
        setUp();
        try {
            long now = System.currentTimeMillis();
            int total = 40;
            for (int i = 0; i < total; i++) {
                File f = fileIn(internal, "过期" + i + ".txt");
                moveToAsync(java.util.Collections.singletonList(f),
                        new CountDownLatch(1), "moveTo 过期" + i);
                String key = trashKeyOf(f);
                ctx.trashStore.put(key, f.getAbsolutePath() + "\t" + (now - 61L * 86400000L));
            }

            final java.util.concurrent.atomic.AtomicInteger calls =
                    new java.util.concurrent.atomic.AtomicInteger(0);
            Trash.Done done = new Trash.Done() {
                @Override
                public void onDone() {
                    calls.incrementAndGet();
                }
            };
            Ui.resetToasts();
            // 连调两次：第二次撞上闸门，应当直接返回、既不重复清理也不重复回调
            Trash.purgeExpired(ctx, done);
            Trash.purgeExpired(ctx, done);
            until("两轮清理收尾", new Callable<Boolean>() {
                @Override
                public Boolean call() {
                    return calls.get() > 0 && Trash.items(ctx).isEmpty();
                }
            });
            Thread.sleep(300);   // 给可能被放行的第二趟一点时间，若它真的跑了会露出来
            eq(calls.get(), 1, "重入闸：第二次调用被挡下，回调只发生一次");
            eq(Trash.items(ctx).size(), 0, "过期项已全部清掉");
            eq(realItems(trashDir(internal)), 0, "回收站目录已空");
            checkToast("回收站已自动删除 " + total + " 项超过 60 天的文件",
                    "一次清理只弹一条汇总");
            eq(Ui.TOASTS.size(), 1, "两次调用合计只弹一条提示");

            // 没有过期项时也回调：页面需要知道「这一趟跑完了」
            final java.util.concurrent.atomic.AtomicInteger again =
                    new java.util.concurrent.atomic.AtomicInteger(0);
            Trash.purgeExpired(ctx, new Trash.Done() {
                @Override
                public void onDone() {
                    again.incrementAndGet();
                }
            });
            until("空跑也回调", new Callable<Boolean>() {
                @Override
                public Boolean call() {
                    return again.get() > 0;
                }
            });
            eq(again.get(), 1, "没有过期项也回调一次（页面据此重读）");
            check(!Ui.toasted("已自动清理"), "空跑不弹提示");
        } finally {
            tearDown();
        }
    }

    /**
     * 父子同选：一次多选里既勾了父目录、又勾了它里面的子目录。
     *
     * <p>删除侧必须先剔掉被祖先覆盖的子项——父目录先搬走之后子项源路径已不存在，
     * 搬它必然失败并让整批回滚（实测提示「删除失败：「b」移动失败，已全部还原」）。
     *
     * <p>放回侧必须按路径深度浅先——回收站是扁平的（父子是两条独立记录），
     * 若子目录先回，它的父目录会被 mkdirs 凭空造出来，真正的父目录回来时只能改名成
     * 「a (恢复)」，一棵树被打散成两棵。
     */
    private void group18_nestedPicks() throws Exception {
        nextGroup("父子同选：删除只算父目录、放回不打散结构");

        // ---- 删除侧：两种勾选顺序都只搬父目录、只留一条记录 ----
        for (int order = 0; order < 2; order++) {
            setUp();
            try {
                File a = dirIn(internal, "a");
                File b = dirIn(internal, "a/b");
                fileWrite(new File(b, "c.txt"));
                fileWrite(new File(a, "x.txt"));
                List<File> picked = new ArrayList<>();
                if (order == 0) {
                    picked.add(a);
                    picked.add(b);
                } else {
                    picked.add(b);
                    picked.add(a);
                }
                String tag = order == 0 ? "父先" : "子先";
                moveToAsync(picked, new CountDownLatch(1), tag + " 删除父子同选");
                eq(Trash.items(ctx).size(), 1, tag + "：只产生一条记录");
                check(Ui.toasted("已移入回收站 1 项"), tag + "：提示只算一项");
                check(!a.exists(), tag + "：父目录整体离开原位");
                eq(realItems(trashDir(internal)), 1, tag + "：回收站里只有一个实体");
            } finally {
                tearDown();
            }
        }

        // ---- 放回侧：记录顺序是「子先父后」也要还原成一棵树 ----
        setUp();
        try {
            File a = dirIn(internal, "a");
            File b = dirIn(internal, "a/b");
            fileWrite(new File(b, "c.txt"));
            fileWrite(new File(a, "x.txt"));

            // 分两次删，制造两条独立记录：先删子目录，再删剩下的父目录
            List<File> justB = new ArrayList<>();
            justB.add(b);
            moveToAsync(justB, new CountDownLatch(1), "先删子目录");
            List<File> justA = new ArrayList<>();
            justA.add(a);
            moveToAsync(justA, new CountDownLatch(1), "再删父目录");
            eq(Trash.items(ctx).size(), 2, "父子各一条记录");

            // 故意按「深→浅」传进去：restoreAll 内部应自行重排成浅先
            List<Trash.Item> items = new ArrayList<>(Trash.items(ctx));
            java.util.Collections.sort(items, new java.util.Comparator<Trash.Item>() {
                @Override
                public int compare(Trash.Item x, Trash.Item y) {
                    return RestorePlan.compareByDepth(y.originalPath, x.originalPath);
                }
            });
            restoreAllAsync(items, new ArrayList<Trash.Orphan>(), new CountDownLatch(1),
                    "整批放回父子两项");
            check(new File(a, "x.txt").exists(), "父目录下的文件回到原位");
            check(new File(b, "c.txt").exists(), "子目录下的文件回到同一棵树");
            check(!new File(internal, "a (恢复)").exists(), "没有多出「a (恢复)」目录");
            eq(Trash.items(ctx).size(), 0, "放回后记录清空");
        } finally {
            tearDown();
        }
    }

    /** 回收站自带 .nomedia：别让系统媒体库把已删的照片扫回相册，且它不能被算成未登记项 */
    private void group19_noMedia() throws Exception {
        nextGroup("回收站自带 .nomedia，且不算未登记项");
        setUp();
        try {
            File f = fileIn(internal, "photo.jpg");
            List<File> one = new ArrayList<>();
            one.add(f);
            moveToAsync(one, new CountDownLatch(1), "删除一张照片");
            check(new File(trashDir(internal), ".nomedia").exists(), "回收站目录里有 .nomedia");
            eq(Trash.orphans(ctx).size(), 0, ".nomedia 不被算成未登记项");
            eq(Trash.count(ctx), 1, "总数仍只算真实记录");
        } finally {
            tearDown();
        }
    }

    /**
     * 记录名污染：SharedPreferences 里的 key 直接被当文件名拼路径。
     * 若记录损坏或被篡改带 {@code ../}，彻底删除就可能指到回收站之外。
     * 约定：名字不是纯文件名一律当「卷未就绪」原地不动，宁可留着也不越界删。
     */
    private void group20_badRecordName() throws Exception {
        nextGroup("记录名含 ../ 时不动手（防越界删除）");
        setUp();
        try {
            File victim = new File(tmp, "victim.txt");
            fileWrite(victim);
            String evilName = "../victim.txt";
            ctx.trashStore.put(evilName,
                    new File(internal, "x.txt").getAbsolutePath() + "\t"
                            + System.currentTimeMillis());

            Trash.Item bad = null;
            for (Trash.Item it : Trash.items(ctx)) {
                if (evilName.equals(it.trashName)) {
                    bad = it;
                }
            }
            check(bad != null, "损坏记录仍然列出来（不藏起来）");
            check(bad != null && bad.trashFile(ctx) == null, "含 ../ 的名字不给出路径");

            if (bad != null) {
                deleteAllAsync(java.util.Collections.singletonList(bad),
                        new ArrayList<Trash.Orphan>(), new CountDownLatch(1), "彻底删除损坏记录");
                check(victim.exists(), "回收站外的文件没被删");
                check(Ui.toasted("删除失败"), "如实报失败，不假装删掉了");
            }
        } finally {
            tearDown();
        }
    }

    /**
     * 单次自动清理上限（Trash.PURGE_BATCH = 50）：时钟被拨快时把「一次不可逆全灭」
     * 变成有节奏的分批，剩下的原样留在回收站等下次进前台继续。
     */
    private void group21_purgeBatchLimit() throws Exception {
        nextGroup("自动清理限流：一次最多 50 项，最老先清，剩余留到下次");
        setUp();
        try {
            long now = System.currentTimeMillis();
            final int total = 60;
            File tdir = trashDir(internal);
            //noinspection ResultOfMethodCallIgnored
            tdir.mkdirs(); // 直接铺文件、不走 moveTo，回收站目录得自己建
            String[] names = new String[total];
            for (int i = 0; i < total; i++) {
                names[i] = (now - 300000L + i) + "_T_batch" + i + ".txt";
                fileWrite(new File(tdir, names[i]));
                // deletedAt 随 i 递增：i 越小越老，i 越大越新
                ctx.trashStore.put(names[i],
                        new File(internal, "T_batch" + i + ".txt").getAbsolutePath()
                                + "\t" + (now - 61L * 86400000L + i));
            }
            eq(total, realItems(trashDir(internal)), "限流用例：回收站内 60 项过期文件");

            Ui.resetToasts();
            CountDownLatch first = new CountDownLatch(1);
            Trash.purgeExpired(ctx, new Trash.Done() {
                @Override
                public void onDone() {
                    first.countDown();
                }
            });
            await(first, "首轮清理");

            eq(10, realItems(trashDir(internal)), "首轮只清 50 项，剩 10 项");
            eq(10, ctx.trashStore.size(), "首轮只摘 50 条记录");
            boolean oldestGone = true;
            for (int i = 0; i < 50; i++) {
                if (new File(trashDir(internal), names[i]).exists()) {
                    oldestGone = false;
                }
            }
            check(oldestGone, "最老先清：前 50 项已删除");
            boolean newestKept = true;
            for (int i = 50; i < total; i++) {
                if (!new File(trashDir(internal), names[i]).exists()) {
                    newestKept = false;
                }
            }
            check(newestKept, "最老先清：留下的恰是最新 10 项");
            checkToast("回收站已自动删除 50 项超过 60 天的文件，另有 10 项将于下次自动清理",
                    "首轮汇总提示带上剩余项数");

            // 第二轮：剩下的 10 项清完，提示不再说「另有」
            Ui.resetToasts();
            CountDownLatch second = new CountDownLatch(1);
            Trash.purgeExpired(ctx, new Trash.Done() {
                @Override
                public void onDone() {
                    second.countDown();
                }
            });
            await(second, "次轮清理");
            eq(0, realItems(trashDir(internal)), "次轮把剩下 10 项清完");
            eq(0, ctx.trashStore.size(), "记录全部摘掉");
            checkToast("回收站已自动删除 10 项超过 60 天的文件", "次轮汇总提示");
            boolean saidAgain = false;
            for (String text : Ui.TOASTS) {
                if (text != null && text.contains("另有")) {
                    saidAgain = true;
                }
            }
            check(!saidAgain, "已清完的一轮不再提「另有」");
        } finally {
            tearDown();
        }
    }

    /**
     * 22. 超长文件名：回收站内的名字要压进单段名上限（255 <b>字节</b>），否则直接删不掉。
     *
     * <p>App 自己的新建/改名限制 30 个字符，但用户存储里的名字不一定来自 App——电脑拷来的、
     * 浏览器下载的、压缩包解开的，八十字很常见。回收站内要存成「13 位时间戳_原名」，
     * 前缀 14 字节一加就过 255，{@code renameTo} 返回 false，用户点删除只看到「删除失败」。
     *
     * <p>Android 的上限是字节，Windows 桌面是 255 个字符，所以这个缺陷在桌面上「删得掉」——
     * 这里不断言 rename 成败，而是直接断言回收站内名字的字节数，两种平台都能证伪。
     */
    private void group22_longName() throws Exception {
        nextGroup("超长文件名：删除与恢复都不该因为「名字太长」失败");
        setUp();
        try {
            // 81 个汉字 = 243 字节：加 14 字节时间戳前缀后 257，越过 255
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 81; i++) {
                sb.append('长');
            }
            String longName = sb.toString() + ".txt";
            File longFile = fileIn(internal, longName);
            // 名字本身还在 255 以内（Android 上建得出来），但加上「13 位毫秒 + 下划线」的
            // 回收站前缀就越界了——这才是要验的点，不是样例本身超长
            check(NameLimit.utf8Length(longName) + 14 > NameLimit.MAX_BYTES,
                    "样例加上时间戳前缀后会越过 255 字节（实际 "
                            + (NameLimit.utf8Length(longName) + 14) + "）");

            moveToAsync(Collections.singletonList(longFile), new CountDownLatch(1), "moveTo 超长名");
            eq(Trash.items(ctx).size(), 1, "超长名也进了回收站（不是「删除失败」）");
            check(!longFile.exists(), "原位已腾空");

            String trashName = Trash.items(ctx).get(0).trashName;
            check(NameLimit.utf8Length(trashName) <= NameLimit.MAX_BYTES,
                    "回收站内名字不超过 255 字节（实际 "
                            + NameLimit.utf8Length(trashName) + "）");
            check(new File(trashDir(internal), trashName).exists(),
                    "回收站内文件确实落地");

            // 恢复：按记录里的原路径放回，名字回到完整的原名，不该被截断连累
            Ui.resetToasts();
            IndexStore.reset();
            restoreAllAsync(Trash.items(ctx), new ArrayList<Trash.Orphan>(),
                    new CountDownLatch(1), "restoreAll 超长名");
            check(longFile.exists(), "超长名文件已回到原位");
            eq(Trash.items(ctx).size(), 0, "恢复后记录清空");
        } finally {
            tearDown();
        }
    }

    /**
     * 23. 记录里的原路径含 TAB：必须从最后一个 TAB 切，不能按 split 切。
     *
     * <p>文件名里允许出现 TAB（Linux 与 Android 只禁 / 和 NUL），而记录格式是
     * 「路径 TAB 时间戳」。按 split 拆会把路径截成两段、时间戳从路径残段里解析不出来，
     * 于是 deletedAt 记成 0：面板显示「即将清除」，恢复时往一个不存在的路径写、
     * 还顺手 mkdirs 出一串空目录。
     *
     * <p>Windows 的文件名不允许 TAB，没法造真文件，所以直接往记录存储里塞一条。
     */
    private void group23_tabInPath() throws Exception {
        nextGroup("记录解析：原路径含 TAB 也不能截断时间戳");
        setUp();
        try {
            String weirdName = "T_报告\t第二版.txt";     // 名字里真有一个制表符
            String originalPath = new File(internal, weirdName).getAbsolutePath();
            // 用一个「十天前」的时间戳：太老的会被 daysLeft 判成 0，验不出「时间没被读坏」
            long stamp = System.currentTimeMillis() - 10L * 24 * 60 * 60 * 1000;
            // 三个 TAB 分隔段的写入方式（旧格式就是这样拼的），解析必须只按最后一个切
            ctx.trashStore.put("1751000000000_T_report.txt", originalPath + "\t" + stamp);

            List<Trash.Item> items = Trash.items(ctx);
            eq(items.size(), 1, "含 TAB 的记录仍能列出");
            eq(items.get(0).originalPath, originalPath, "原路径完整读出（没有被 TAB 截断）");
            eq(items.get(0).deletedAt, stamp, "删除时间正确（不是 0）");
            check(items.get(0).daysLeft() > 0, "不会显示成「即将清除」");

            // 记录损坏（缺时间戳）仍要列出来，不能藏起来
            ctx.trashStore.clear();
            ctx.trashStore.put("1751000000000_T_broken.txt", originalPath);
            List<Trash.Item> broken = Trash.items(ctx);
            eq(broken.size(), 1, "损坏记录照样列出");
            eq(broken.get(0).deletedAt, 0L, "损坏记录时间记 0");
        } finally {
            tearDown();
        }
    }

    /**
     * 24. 幽灵记录（记录在、文件不在）：只有卷可用且不在暂存区时才摘掉。
     *
     * <p>外部清理工具（手机管家「深度清理」、连电脑删隐藏目录、第三方文件管理器清空隐藏目录）
     * 绕过 App 直接清空 {@code .lanjuan_trash}，记录却还在：面板数字虚高、行点进去是空壳。
     * 进回收站页时 {@link Trash#pruneGhosts} 把它们摘掉。但有两种「看不见文件」绝不能摘：
     * 卷拔出（文件只是暂时看不见）与正在彻底删除（实体已在 {@code .lanjuan_txn} 暂存区，
     * 摘了记录，删不掉回滚回来的文件就再也不知道原位置了）。
     */
    private void group24_pruneGhosts() throws Exception {
        nextGroup("幽灵记录：卷可用时摘掉；卷拔出/暂存中/坏记录一律保留");
        setUp();
        try {
            // 1) 正常项：文件还在，一条都不摘（不能把「读盘失败」误当成「文件没了」）
            File keep = fileIn(internal, "Docs/keep.txt");
            moveToAsync(Collections.singletonList(keep), new CountDownLatch(1), "moveTo 正常项");
            String keepName = Trash.items(ctx).get(0).trashName;
            eq(0, Trash.pruneGhosts(ctx), "文件还在：一条都不摘");
            eq(1, ctx.trashStore.size(), "记录原样保留");
            eq(1, Trash.count(ctx), "面板计数不变");

            // 2) 外部把回收站里的实体删了 → 幽灵：摘掉记录，计数归零
            check(new File(trashDir(internal), keepName).delete(), "模拟清理工具删掉回收站实体");
            eq(1, Trash.pruneGhosts(ctx), "幽灵记录被摘掉");
            eq(0, ctx.trashStore.size(), "摘掉的记录已写回 prefs");
            eq(0, Trash.count(ctx), "面板计数归零");
            eq(0, Trash.pruneGhosts(ctx), "再扫一遍无事可做（幂等）");

            // 3) 存储卡拔出：卷不可用，文件只是暂时看不见，记录必须留
            setRoots(true, true);
            File sdFile = fileIn(sd, "卡/照片.jpg");
            moveToAsync(Collections.singletonList(sdFile), new CountDownLatch(1), "moveTo SD");
            eq(1, ctx.trashStore.size(), "SD 文件已登记");
            setRoots(true, false); // 拔卡
            eq(0, Trash.pruneGhosts(ctx), "卷拔出：一条都不摘");
            eq(1, ctx.trashStore.size(), "卷拔出：记录保留");
            setRoots(true, true); // 插回
            eq(0, Trash.pruneGhosts(ctx), "插回卡：文件在，不摘");
            eq(1, ctx.trashStore.size(), "插回卡：记录仍在");

            // 4) 正在彻底删除：实体已改名进暂存区，此刻在回收站里同样「不存在」
            String staged = Trash.items(ctx).get(0).trashName;
            File origin = new File(trashDir(sd), staged);
            File batch = new File(new File(sd, AppDirs.STAGING), "1751000000000");
            check(batch.isDirectory() || batch.mkdirs(), "建暂存批次目录");
            check(origin.renameTo(new File(batch, staged)), "实体已进暂存区（删除第一段）");
            eq(0, Trash.pruneGhosts(ctx), "暂存中：记录保留（回滚后仍知道原位置）");
            eq(1, ctx.trashStore.size(), "暂存中：记录没被摘");
            check(new File(batch, staged).renameTo(origin), "实体退回回收站（删除失败回滚）");

            // 5) 坏记录名（含 /）：trashFile 返回 null，按「卷未就绪」保留，不误摘
            ctx.trashStore.put("../victim.txt",
                    new File(internal, "x.txt").getAbsolutePath() + "\t"
                            + System.currentTimeMillis());
            eq(0, Trash.pruneGhosts(ctx), "非法记录名：保留（不当作幽灵）");
            eq(2, ctx.trashStore.size(), "坏记录仍在");
        } finally {
            tearDown();
        }
    }

    /** 回收站目录里的真实项：跳过 .nomedia 这类自家标记（它不该被当成删除项） */
    private static File[] realList(File dir) {
        File[] files = dir == null ? null : dir.listFiles();
        if (files == null) {
            return new File[0];
        }
        List<File> out = new ArrayList<>();
        for (File f : files) {
            if (!".nomedia".equals(f.getName())) {
                out.add(f);
            }
        }
        return out.toArray(new File[0]);
    }

    private static int realItems(File dir) {
        return realList(dir).length;
    }
}
