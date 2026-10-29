package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

import com.lrtwjhs.lanjuan.data.IndexStore;
import com.lrtwjhs.lanjuan.data.StorageRoots;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * 回收站：删除先移入所在存储根下的隐藏目录 {@code .lanjuan_trash}（索引不扫点开头目录），
 * 原路径与删除时间记录在本地；60 天后于每次进入前台时自动清除，也可在设置页手动恢复或彻底删除。
 *
 * <p>回收站是扁平的，不保留原目录结构，因此记录里存的原路径是唯一线索。
 * 若记录丢失（进程在「文件已移动、记录未落盘」之间被杀），文件就成了孤儿：
 * 只剩一个带时间戳的名字，原目录无从得知。这类文件一律不自动清除，
 * 只在面板里列为「未登记」等用户自己处置——文件管理器的第一要务是别弄丢文件。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class Trash {

    /** 单条回收记录 */
    public static final class Item {
        public final String trashName;    // 回收站内的实际文件名（带时间前缀，防同名）
        public final String originalPath; // 原路径
        public final long deletedAt;      // 删除时间（毫秒）

        Item(String trashName, String originalPath, long deletedAt) {
            this.trashName = trashName;
            this.originalPath = originalPath;
            this.deletedAt = deletedAt;
        }

        /**
         * 回收站内的实际文件。原卷未挂载（如存储卡拔出）时返回 null，
         * 不能退化成相对路径的假 File——那会让调用方误判为「文件已丢失」而删掉记录。
         */
        public File trashFile(Context context) {
            File dir = dirFor(context, originalPath);
            if (dir == null) {
                dir = dirForTrashName(context, trashName);
            }
            return dir == null ? null : new File(dir, trashName);
        }

        /** 距自动清除还剩几天（不足一天按 1 计，已过期给 0） */
        public long daysLeft() {
            long left = RETAIN_MILLIS - (System.currentTimeMillis() - deletedAt);
            if (left <= 0) {
                return 0;
            }
            return Math.max(1, (long) Math.ceil(left / (double) DAY_MILLIS));
        }
    }

    /**
     * 未登记的遗留项：文件确实在 {@code .lanjuan_trash} 里，却查不到任何记录。
     * 原位置已不可知，恢复只能落到所在存储根的根目录下，且必须由用户点过才动。
     */
    public static final class Orphan {
        public final String trashName;      // 回收站内的实际文件名
        public final File file;             // 实体
        public final File rootDir;          // 所属存储根，恢复落点
        public final String rootLabel;      // 卷名，给用户看
        public final String originalName;   // 反推的原文件名（可能残留序号前缀）

        Orphan(String trashName, File file, File rootDir, String rootLabel, String originalName) {
            this.trashName = trashName;
            this.file = file;
            this.rootDir = rootDir;
            this.rootLabel = rootLabel;
            this.originalName = originalName;
        }

        public boolean isDirectory() {
            return file.isDirectory();
        }
    }

    public interface Done {
        void onDone();
    }

    private static final long DAY_MILLIS = 24L * 60 * 60 * 1000;
    /** 保留期：60 天 */
    private static final long RETAIN_MILLIS = 60L * DAY_MILLIS;
    private static final String PREFS = "lanjuan_trash";

    private Trash() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 总数（记录 + 未登记遗留项），设置页概览用。与面板同源，避免两处数字对不上 */
    public static int count(Context context) {
        return items(context).size() + orphans(context).size();
    }

    /** 全部记录，按删除时间倒序 */
    public static List<Item> items(Context context) {
        List<Item> out = new ArrayList<>();
        SharedPreferences sp = prefs(context);
        for (java.util.Map.Entry<String, ?> e : sp.getAll().entrySet()) {
            String[] parts = String.valueOf(e.getValue()).split("\t", -1);
            // 记录损坏（缺时间戳）也要列出来：藏在后台不显示、又不会被清理，
            // 才是最糟的结果——用户看不见也就永远清不掉
            String originalPath = parts.length > 0 ? parts[0] : "";
            long at = parts.length >= 2 ? parse(parts[1], 0L) : 0L;
            out.add(new Item(e.getKey(), originalPath, at));
        }
        java.util.Collections.sort(out, new java.util.Comparator<Item>() {
            @Override
            public int compare(Item a, Item b) {
                return Long.compare(b.deletedAt, a.deletedAt);
            }
        });
        return out;
    }

    /**
     * 未登记遗留项：扫各存储根的 {@code .lanjuan_trash}，剔除已有记录的名字后剩下的文件。
     * 只读不写——发现孤儿不做任何动作，等用户自己决定。
     */
    public static List<Orphan> orphans(Context context) {
        List<Orphan> out = new ArrayList<>();
        java.util.Set<String> known = new java.util.HashSet<>();
        for (Item item : items(context)) {
            known.add(item.trashName);
        }
        for (StorageRoots.Root root : StorageRoots.list(context)) {
            if (root.dir == null) {
                continue;
            }
            File[] files = new File(root.dir, ".lanjuan_trash").listFiles();
            if (files == null) {
                continue;
            }
            for (File file : files) {
                if (file == null || known.contains(file.getName())) {
                    continue;
                }
                out.add(new Orphan(file.getName(), file, root.dir, root.label,
                        originalNameOf(file.getName())));
            }
        }
        // 名字以毫秒时间戳开头，等长数字串的字典序即时间序，倒序就是「新删的在前」
        java.util.Collections.sort(out, new java.util.Comparator<Orphan>() {
            @Override
            public int compare(Orphan a, Orphan b) {
                return b.trashName.compareTo(a.trashName);
            }
        });
        return out;
    }

    /**
     * 删除入口：把文件移入回收站并登记。移动失败（跨卷等）时保留原位并报失败。
     * 迁移在后台线程执行，回调回主线程。
     */
    public static void moveTo(final Activity activity, final List<File> files, final Done done) {
        if (files == null || files.isEmpty()) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                int ok = 0;
                int failed = 0;
                SharedPreferences sp = prefs(activity);
                SharedPreferences.Editor editor = sp.edit();
                IndexStore index = IndexStore.get(activity);
                boolean indexChanged = false;
                for (File file : files) {
                    if (!file.exists()) {
                        continue;
                    }
                    File dir = dirFor(activity, file.getAbsolutePath());
                    if (dir == null) {
                        failed++;
                        continue;
                    }
                    //noinspection ResultOfMethodCallIgnored
                    dir.mkdirs();
                    File target = uniqueTarget(dir, file.getName());
                    if (!file.renameTo(target)) {
                        failed++;
                        continue;
                    }
                    editor.putString(target.getName(),
                            file.getAbsolutePath() + "\t" + System.currentTimeMillis());
                    index.removePath(file.getAbsolutePath());
                    indexChanged = true;
                    ok++;
                }
                if (indexChanged) {
                    index.persist();
                }
                // 用 commit 而非 apply：这一步是「文件已离开原位」之后的登记，
                // 异步写入遇到进程被杀就会留下无记录的孤儿文件，等于永久占空间。
                //noinspection ResultOfMethodCallIgnored
                editor.commit();
                final int okCount = ok;
                final int failedCount = failed;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (failedCount > 0) {
                            Ui.toast(activity, "已移入回收站 " + okCount + " 项，"
                                    + failedCount + " 项失败");
                        } else {
                            Ui.toast(activity, "已移入回收站 " + okCount + " 项");
                        }
                        if (done != null) {
                            done.onDone();
                        }
                    }
                });
            }
        }, "lanjuan-trash-in").start();
    }

    /** 恢复到原位置；原路径被占用时改名，后缀插在扩展名之前 */
    public static void restore(final Activity activity, final Item item, final Done done) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final File src = item.trashFile(activity);
                if (src == null) {
                    // 原卷不可用：既不能还原，也不能删记录——文件还在卡里，
                    // 一旦删记录就成了再也清不掉、也还原不了的孤儿。
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            Ui.toast(activity, "原存储卷未就绪，请接入后重试");
                            if (done != null) {
                                done.onDone();
                            }
                        }
                    });
                    return;
                }
                File target = new File(item.originalPath);
                File parent = target.getParentFile();
                final boolean sourceMissing = !src.exists();
                boolean ok = false;
                if (!sourceMissing) {
                    // 原路径不可解析时 parent 为 null：无从还原，保留记录别让文件失联
                    if (parent != null) {
                        //noinspection ResultOfMethodCallIgnored
                        parent.mkdirs();
                        target = uniqueRestoreTarget(parent, target.getName(), src.isDirectory());
                        ok = src.renameTo(target);
                    }
                }
                // 仅「已恢复」或「回收站内本就没有该文件」才删记录。
                // renameTo 失败时必须保留记录：否则文件滞留在 .lanjuan_trash 且再无记录，
                // 自动清理永远扫不到它（孤儿不参与清理），等于永久占用空间。
                if (ok || sourceMissing) {
                    prefs(activity).edit().remove(item.trashName).commit();
                }
                if (ok) {
                    IndexStore index = IndexStore.get(activity);
                    index.addSubtree(target);
                    index.persist();
                }
                final boolean success = ok;
                final File restored = target;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        Ui.toast(activity, success ? "已恢复 " + restored.getName()
                                : (sourceMissing ? "恢复失败，文件可能已被清除"
                                : "恢复失败，文件仍保留在回收站"));
                        if (done != null) {
                            done.onDone();
                        }
                    }
                });
            }
        }, "lanjuan-trash-restore").start();
    }

    /**
     * 还原目标名：同名时插入「(恢复)」序号。
     * 后缀必须留在末尾——「报告 (恢复).docx」不能变成「报告.docx (恢复)」，
     * 后者系统认不出类型，还原出来的文件等于废的。
     * 也不能只试一次：POSIX 的 rename 会覆盖已存在的目标，同名的「(恢复)」已存在时
     * 再 rename 就会静默吃掉那个文件。
     */
    private static File uniqueRestoreTarget(File parent, String name, boolean directory) {
        File direct = new File(parent, name);
        if (!direct.exists()) {
            return direct;
        }
        for (int i = 1; i <= 99; i++) {
            File candidate = new File(parent, suffixedName(name, directory, i));
            if (!candidate.exists()) {
                return candidate;
            }
        }
        return new File(parent, suffixedName(name, directory, (int) (System.currentTimeMillis() % 1000)));
    }

    private static String suffixedName(String name, boolean directory, int index) {
        String tail = index <= 1 ? " (恢复)" : " (恢复 " + index + ")";
        if (directory) {
            return name + tail;
        }
        int dot = name.lastIndexOf('.');
        if (dot <= 0) {
            return name + tail;
        }
        return name.substring(0, dot) + tail + name.substring(dot);
    }

    /**
     * 恢复未登记项：原目录未知，只能落到所在存储根的根目录。
     * 重名同样走「(恢复)」避让；失败就原地留着，绝不因为「反正是孤儿」而删掉。
     */
    public static void restoreOrphan(final Activity activity, final Orphan orphan, final Done done) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final File src = orphan.file;
                final boolean sourceMissing = !src.exists();
                File landed = null;
                if (!sourceMissing && orphan.rootDir != null) {
                    File target = uniqueRestoreTarget(orphan.rootDir, orphan.originalName,
                            src.isDirectory());
                    if (src.renameTo(target)) {
                        landed = target;
                        IndexStore index = IndexStore.get(activity);
                        index.addSubtree(target);
                        index.persist();
                    }
                }
                final File restored = landed;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (restored != null) {
                            Ui.toast(activity, "已恢复到 " + orphan.rootLabel + " · "
                                    + restored.getName());
                        } else if (sourceMissing) {
                            Ui.toast(activity, "恢复失败，文件可能已被移除");
                        } else {
                            Ui.toast(activity, "恢复失败，文件仍保留在回收站");
                        }
                        if (done != null) {
                            done.onDone();
                        }
                    }
                });
            }
        }, "lanjuan-trash-restore").start();
    }

    /** 彻底删除未登记项：删不掉就提示，不谎报成功 */
    public static void deleteOrphan(final Activity activity, final Orphan orphan, final Done done) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                FileOps.deleteTree(orphan.file);
                final boolean gone = !orphan.file.exists();
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!gone) {
                            Ui.toast(activity, "删除失败，文件仍保留在回收站");
                        }
                        if (done != null) {
                            done.onDone();
                        }
                    }
                });
            }
        }, "lanjuan-trash-del").start();
    }

    /** 彻底删除单条：确认文件真的没了才删记录 */
    public static void deleteForever(final Activity activity, final Item item, final Done done) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final File target = item.trashFile(activity);
                boolean gone = false;
                if (target == null) {
                    // 卷不可用：删不掉，记录必须留着，否则文件永久失联
                    gone = false;
                } else if (!target.exists()) {
                    // 回收站里本就没有（曾被外部清掉），顺手清掉幽灵记录
                    gone = true;
                } else {
                    FileOps.deleteTree(target);
                    gone = !target.exists();
                }
                if (gone) {
                    prefs(activity).edit().remove(item.trashName).commit();
                }
                final boolean ok = gone;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!ok) {
                            Ui.toast(activity, "删除失败，文件仍保留在回收站");
                        }
                        if (done != null) {
                            done.onDone();
                        }
                    }
                });
            }
        }, "lanjuan-trash-del").start();
    }

    /** 清空回收站：只清真的删掉了（或本来就不在）的记录，卷不可用的留着下次再清 */
    public static void empty(final Activity activity, final Done done) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                SharedPreferences sp = prefs(activity);
                SharedPreferences.Editor editor = sp.edit();
                int kept = 0;
                // 记录里清不掉的名字：孤儿清扫时跳过，否则同一文件会被数两次
                java.util.Set<String> counted = new java.util.HashSet<>();
                // 按记录遍历而不是按 prefs 键遍历：只有记录带着原路径，才能区分
                // 「卷还在、文件已不在」与「卷拔了、文件看不见」。前者是幽灵记录要清掉，
                // 后者记录必须留着——否则文件还在卡里却再也没人认领。
                for (Item item : items(activity)) {
                    File target = item.trashFile(activity);
                    if (target == null) {
                        // 原卷不可用：删记录会让文件永久失联
                        kept++;
                        counted.add(item.trashName);
                        continue;
                    }
                    if (target.exists()) {
                        FileOps.deleteTree(target);
                    }
                    if (target.exists()) {
                        kept++;
                        counted.add(item.trashName);
                    } else {
                        // 卷可用而文件已不在（曾被外部清掉）：幽灵记录必须清掉，
                        // 否则「清空」永远报「N 项未能清除」，下次进来它们还在
                        editor.remove(item.trashName);
                    }
                }
                // 无记录的遗留项：清空是用户按过确认的动作，一并清掉。
                // 否则点了「清空」，回收站里还剩几个不出现在记录里的文件，反而更让人心里没底。
                for (StorageRoots.Root root : StorageRoots.list(activity)) {
                    if (root.dir == null) {
                        continue;
                    }
                    File[] files = new File(root.dir, ".lanjuan_trash").listFiles();
                    if (files == null) {
                        continue;
                    }
                    for (File file : files) {
                        if (file == null || counted.contains(file.getName())) {
                            continue;
                        }
                        FileOps.deleteTree(file);
                        if (file.exists()) {
                            kept++;
                        }
                    }
                }
                editor.commit();
                final int keptCount = kept;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (keptCount > 0) {
                            Ui.toast(activity, keptCount + " 项未能清除，稍后可重试");
                        }
                        if (done != null) {
                            done.onDone();
                        }
                    }
                });
            }
        }, "lanjuan-trash-empty").start();
    }

    /**
     * 清除超过保留期（60 天）的记录与文件，每次进入前台时调用。
     * 只处理有记录、且带合法删除时间的项：孤儿与损坏记录一律跳过，它们不参与自动清除。
     */
    public static void purgeExpired(final Activity activity) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                long deadline = System.currentTimeMillis() - RETAIN_MILLIS;
                SharedPreferences sp = prefs(activity);
                SharedPreferences.Editor editor = sp.edit();
                boolean changed = false;
                for (java.util.Map.Entry<String, ?> e : sp.getAll().entrySet()) {
                    String[] parts = String.valueOf(e.getValue()).split("\t", -1);
                    if (parts.length < 2) {
                        // 记录损坏：宁可留着让人看见，也不能当成「早已过期」删文件
                        continue;
                    }
                    long at = parse(parts[1], -1L);
                    if (at < 0) {
                        continue;
                    }
                    if (at >= deadline) {
                        continue;
                    }
                    // 用原路径定位卷，而不是「文件存在的那个卷」：卷在、文件已被外部清掉时，
                    // 这条记录同样要摘掉，否则永远过期不掉，每次进前台都白扫一遍
                    File target = new Item(e.getKey(), parts[0], at).trashFile(activity);
                    if (target == null) {
                        // 卷未挂载：保留，等能访问时再清
                        continue;
                    }
                    if (target.exists()) {
                        FileOps.deleteTree(target);
                    }
                    if (!target.exists()) {
                        editor.remove(e.getKey());
                        changed = true;
                    }
                }
                if (changed) {
                    editor.commit();
                }
            }
        }, "lanjuan-trash-purge").start();
    }

    // ---------------- 内部 ----------------

    /** 文件所在存储根对应的回收站目录：<root>/.lanjuan_trash */
    private static File dirFor(Context context, String path) {
        StorageRoots.Root best = null;
        int bestLen = -1;
        for (StorageRoots.Root root : StorageRoots.list(context)) {
            if (root.dir == null) {
                continue;
            }
            String rootPath = root.dir.getAbsolutePath();
            // Android 上 separator 就是 /，与原判断等价；兼容 \ 是为桌面 JVM 可测性
            if ((path.equals(rootPath) || path.startsWith(rootPath + "/")
                    || path.startsWith(rootPath + File.separator))
                    && rootPath.length() > bestLen) {
                best = root;
                bestLen = rootPath.length();
            }
        }
        if (best == null) {
            return null;
        }
        return new File(best.dir, ".lanjuan_trash");
    }

    /** 只有记录名时，按名字前缀无法反推卷，退化到各根目录找一遍 */
    private static File dirForTrashName(Context context, String trashName) {
        for (StorageRoots.Root root : StorageRoots.list(context)) {
            if (root.dir == null) {
                continue;
            }
            File candidate = new File(root.dir, ".lanjuan_trash");
            if (new File(candidate, trashName).exists()) {
                return candidate;
            }
        }
        return null;
    }

    private static File uniqueTarget(File dir, String name) {
        File target = new File(dir, System.currentTimeMillis() + "_" + name);
        int i = 1;
        while (target.exists()) {
            target = new File(dir, System.currentTimeMillis() + "_" + i + "_" + name);
            i++;
        }
        return target;
    }

    /**
     * 从回收站文件名反推原名：剥掉 uniqueTarget 加的 13 位毫秒时间戳前缀。
     * 冲突时还会多一段「序号_」，但那段与「原名本身以数字开头」无法区分——
     * 宁可留着（用户看得出不对，能自己改名），也不猜着剥（万一剥掉的是原名的一部分就真丢了）。
     */
    private static String originalNameOf(String trashName) {
        int cut = 0;
        int underscore = trashName == null ? -1 : trashName.indexOf('_');
        if (underscore >= 13 && isDigits(trashName, 0, underscore)) {
            cut = underscore + 1;
        }
        String name = cut > 0 ? trashName.substring(cut) : trashName;
        return name == null || name.isEmpty() ? String.valueOf(trashName) : name;
    }

    private static boolean isDigits(String text, int from, int to) {
        for (int i = from; i < to; i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /** 解析失败返回 fallback——调用方据此区分「0 毫秒」与「记录坏了」 */
    private static long parse(String value, long fallback) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException nfe) {
            return fallback;
        }
    }
}
