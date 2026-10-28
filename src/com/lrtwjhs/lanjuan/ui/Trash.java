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
 * 原路径与删除时间记录在本地；30 天后于启动时自动清除，也可在设置页手动恢复或彻底删除。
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

    public interface Done {
        void onDone();
    }

    private static final long DAY_MILLIS = 24L * 60 * 60 * 1000;
    /** 保留期：30 天 */
    private static final long RETAIN_MILLIS = 30L * DAY_MILLIS;
    private static final String PREFS = "lanjuan_trash";

    private Trash() {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** 记录数（设置页概览用）。与面板同源，避免损坏记录让两处数字对不上 */
    public static int count(Context context) {
        return items(context).size();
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
                // 30 天自动清理永远扫不到它，等于永久占用空间。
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
                for (String name : new ArrayList<>(sp.getAll().keySet())) {
                    File dir = dirForTrashName(activity, name);
                    if (dir == null) {
                        kept++;
                        continue;
                    }
                    File target = new File(dir, name);
                    if (target.exists()) {
                        FileOps.deleteTree(target);
                    }
                    if (target.exists()) {
                        kept++;
                    } else {
                        editor.remove(name);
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

    /** 清除超过保留期的记录，启动时调用一次 */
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
                    File dir = dirForTrashName(activity, e.getKey());
                    if (dir == null) {
                        // 卷未挂载：保留，等能访问时再清
                        continue;
                    }
                    File target = new File(dir, e.getKey());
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
            if ((path.equals(rootPath) || path.startsWith(rootPath + "/"))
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

    /** 解析失败返回 fallback——调用方据此区分「0 毫秒」与「记录坏了」 */
    private static long parse(String value, long fallback) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException nfe) {
            return fallback;
        }
    }
}
