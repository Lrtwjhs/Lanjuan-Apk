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

        public File trashFile(Context context) {
            return new File(dirFor(context, originalPath), trashName);
        }

        /** 距自动清除还剩几天（不足一天按 1 计） */
        public long daysLeft() {
            long left = RETAIN_MILLIS - (System.currentTimeMillis() - deletedAt);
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

    /** 记录数（设置页概览用） */
    public static int count(Context context) {
        return prefs(context).getAll().size();
    }

    /** 全部记录，按删除时间倒序 */
    public static List<Item> items(Context context) {
        List<Item> out = new ArrayList<>();
        SharedPreferences sp = prefs(context);
        for (java.util.Map.Entry<String, ?> e : sp.getAll().entrySet()) {
            String[] parts = String.valueOf(e.getValue()).split("\t", -1);
            if (parts.length < 2) {
                continue;
            }
            long at;
            try {
                at = Long.parseLong(parts[1]);
            } catch (NumberFormatException nfe) {
                at = 0L;
            }
            out.add(new Item(e.getKey(), parts[0], at));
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
                editor.apply();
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

    /** 恢复到原位置；原路径被占用时改名「xxx (恢复)」 */
    public static void restore(final Activity activity, final Item item, final Done done) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                File src = item.trashFile(activity);
                File target = new File(item.originalPath);
                File parent = target.getParentFile();
                final boolean sourceMissing = !src.exists();
                boolean ok = false;
                if (!sourceMissing) {
                    if (parent != null) {
                        //noinspection ResultOfMethodCallIgnored
                        parent.mkdirs();
                    }
                    if (target.exists()) {
                        target = new File(parent, target.getName() + " (恢复)");
                    }
                    ok = src.renameTo(target);
                }
                // 仅「已恢复」或「回收站内本就没有该文件」才删记录。
                // renameTo 失败时必须保留记录：否则文件滞留在 .lanjuan_trash 且再无记录，
                // 30 天自动清理永远扫不到它，等于永久占用空间。
                if (ok || sourceMissing) {
                    prefs(activity).edit().remove(item.trashName).apply();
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

    /** 彻底删除单条 */
    public static void deleteForever(final Activity activity, final Item item, final Done done) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                FileOps.deleteTree(item.trashFile(activity));
                prefs(activity).edit().remove(item.trashName).apply();
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (done != null) {
                            done.onDone();
                        }
                    }
                });
            }
        }, "lanjuan-trash-del").start();
    }

    /** 清空回收站 */
    public static void empty(final Activity activity, final Done done) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                SharedPreferences sp = prefs(activity);
                for (String name : sp.getAll().keySet()) {
                    File dir = dirForTrashName(activity, name);
                    if (dir != null) {
                        FileOps.deleteTree(new File(dir, name));
                    }
                }
                sp.edit().clear().apply();
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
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
                    long at = parts.length >= 2 ? parse(parts[1]) : 0L;
                    if (at >= deadline) {
                        continue;
                    }
                    File dir = dirForTrashName(activity, e.getKey());
                    if (dir != null) {
                        FileOps.deleteTree(new File(dir, e.getKey()));
                    }
                    editor.remove(e.getKey());
                    changed = true;
                }
                if (changed) {
                    editor.apply();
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

    private static long parse(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException nfe) {
            return 0L;
        }
    }
}
