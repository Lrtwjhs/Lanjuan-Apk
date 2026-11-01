package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

import com.lrtwjhs.lanjuan.core.NameLimit;
import com.lrtwjhs.lanjuan.core.RestorePlan;
import com.lrtwjhs.lanjuan.core.SafeRename;
import com.lrtwjhs.lanjuan.core.TransferPlan;
import com.lrtwjhs.lanjuan.core.Tx;
import com.lrtwjhs.lanjuan.data.AppDirs;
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
            // 名字必须是纯文件名。记录损坏或被篡改（含 ../ 或 /）时，拼出来的路径会指到
            // 回收站之外，彻底删除就会误删别处的文件——宁可当成「卷未就绪」原地不动。
            if (!isPlainName(trashName)) {
                return null;
            }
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

        /** 这一项在回收站里是不是目录：按实体判断，旧记录不必迁移格式 */
        public boolean isDirectory(Context context) {
            File file = trashFile(context);
            return file != null && file.isDirectory();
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
    /**
     * 单次进前台最多自动清理的项数。剩下的留到下次进前台继续，一次不会全没。
     *
     * <p>为什么要有这个上限：过期判定是「现在 − 删除时间 &gt; 60 天」。用户为了抢票、或被某个
     * App 要求，把系统时间拨到下一年，这一条就会一次跨过整个回收站——几百项当场全删，改回时间
     * 也救不回来。而「时钟被拨快」与「用户两年没打开 App」在数据上完全不可区分（都只是差值很大），
     * 没有任何时间戳条件能分辨两者，所以只能限制单次规模：让不可逆的一次性全灭变成有节奏、
     * 看得见、可以中途改回来的分批清理。
     *
     * <p>正常使用几乎碰不到这个上限（要 60 天一个都不删才攒得到 50 项）。
     * 性能上没有额外开销：清理本来就是逐项 deleteTree，截断只是少做事。
     */
    private static final int PURGE_BATCH = 50;
    private static final String PREFS = "lanjuan_trash";
    /** 回收站里的媒体屏蔽标记：别让系统媒体库把已删的照片重新扫回相册 */
    private static final String NOMEDIA = ".nomedia";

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
            String[] parts = parseRecord(String.valueOf(e.getValue()));
            // 记录损坏（缺时间戳）也要列出来：藏在后台不显示、又不会被清理，
            // 才是最糟的结果——用户看不见也就永远清不掉
            String originalPath = parts[0];
            long at = parts[1].isEmpty() ? 0L : parse(parts[1], 0L);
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
     * 拆开一条回收记录：「原路径 TAB 删除时间」。
     *
     * <p>必须从<b>最后一个</b> TAB 切。文件名里允许有 TAB（Linux 与 Android 只禁 {@code /}
     * 和 {@code \0}），{@code split("\t")} 会把路径里的 TAB 也当分隔符切成几段：路径只剩
     * 前半截，时间戳又从大半截路径里解析不出来，于是 {@code deletedAt} 记成 0。
     * 后果不是显示难看——恢复会往一个不存在的路径去写（还 mkdirs 出一串空目录），
     * 而「0 秒删除」在面板上显示成「即将清除」。
     *
     * @return 长度为 2 的数组：{原路径, 时间戳文本}。没有 TAB 时时间戳为空串，
     *         调用方据此当成损坏记录处理
     */
    private static String[] parseRecord(String value) {
        String text = value == null ? "" : value;
        int cut = text.lastIndexOf('\t');
        if (cut < 0) {
            return new String[]{text, ""};
        }
        return new String[]{text.substring(0, cut), text.substring(cut + 1)};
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
            File[] files = new File(root.dir, AppDirs.TRASH).listFiles();
            if (files == null) {
                continue;
            }
            for (File file : files) {
                if (file == null || known.contains(file.getName())) {
                    continue;
                }
                // .nomedia 是我们自己放的标记，不是遗留文件
                if (NOMEDIA.equals(file.getName())) {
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
     * 摘掉幽灵记录：记录还在，{@code .lanjuan_trash} 里的文件已被外部清掉
     * （手机管家「深度清理」、连电脑删隐藏目录、第三方文件管理器清空隐藏目录等）。
     * 这类记录不摘的话，面板数字永远虚高，行点进去是空壳：彻底删除只会说
     * 「文件已不在回收站，记录已清理」。
     *
     * <p>两条必须守住的例外，否则就是从「数字难看」变成「真丢东西」：
     * <ol>
     *   <li>卷不可用（存储卡拔出）：{@code trashFile()} 返回 null，文件只是暂时看不见，记录一律保留；
     *       记录名损坏、原路径不可解析的也走这条。</li>
     *   <li>正在彻底删除的项：两段式删除的第一步会把文件改名进 {@code <root>/.lanjuan_txn/<stamp>/}，
     *       这一瞬间它在回收站里同样「不存在」。若把记录摘了，删除失败回滚回回收站的文件
     *       就再也不知道原位置了。暂存区里有同名文件时保留。</li>
     * </ol>
     *
     * <p>只在进回收站页时调用（{@link TrashPage#reload()}）：读盘判定要花钱，不该放在
     * {@link #count(Context)} 这种纯记账的地方。摘掉的记录写回 prefs 用 commit，
     * 与删除/恢复同一条规则——记录层面的改动不留「下次再说」。
     *
     * @return 摘掉的条数
     */
    public static int pruneGhosts(Context context) {
        SharedPreferences sp = prefs(context);
        List<String> dead = new ArrayList<>();
        for (java.util.Map.Entry<String, ?> e : sp.getAll().entrySet()) {
            String name = e.getKey();
            String[] parts = parseRecord(String.valueOf(e.getValue()));
            Item item = new Item(name, parts[0], parts[1].isEmpty() ? 0L : parse(parts[1], 0L));
            File file = item.trashFile(context);
            if (file == null) {
                // 卷未就绪 / 记录名不合法：文件只是暂时（或永远）定位不到，保留记录
                continue;
            }
            if (file.exists()) {
                continue;
            }
            if (inStaging(context, name)) {
                // 正被彻底删除：真正的归属尚未落定，别替用户做决定
                continue;
            }
            dead.add(name);
        }
        if (dead.isEmpty()) {
            return 0;
        }
        SharedPreferences.Editor editor = sp.edit();
        for (String name : dead) {
            editor.remove(name);
        }
        //noinspection ResultOfMethodCallIgnored
        editor.commit();
        return dead.size();
    }

    /** 回收站里的这一项是否正躺在暂存区（彻底删除的第一段还没删完） */
    private static boolean inStaging(Context context, String trashName) {
        for (StorageRoots.Root root : StorageRoots.list(context)) {
            if (root.dir == null) {
                continue;
            }
            File[] batches = new File(root.dir, AppDirs.STAGING).listFiles();
            if (batches == null) {
                continue;
            }
            for (File batch : batches) {
                if (batch != null && new File(batch, trashName).exists()) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 删除入口：把文件移入回收站并登记。移动失败（跨卷等）时保留原位并报失败。
     * 迁移在后台线程执行，回调回主线程。
     */
    /**
     * 批量移入回收站：<b>事务级</b>——要么整批都进去，要么一个都不动。
     *
     * <p>为什么不能「逐项尽力」：选中的是一批目录时，第 17 项失败、前 16 项已经进了回收站，
     * 用户看到的就是「删了一半」。所以先把能预检的都预检掉（存在性、所在卷可用），
     * 执行阶段每搬一项就登记撤销动作，任一步失败立刻逆序搬回原处——记录与索引都放在
     * 全部搬完之后才写，回滚时无需清理，天然不会留下幽灵记录。
     */
    public static void moveTo(final Activity activity, final List<File> files, final Done done) {
        if (files == null || files.isEmpty()) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<File> work = new ArrayList<>();
                // 同批里既选了父目录、又选了它里面的子目录时，只留父目录：
                // 父目录先搬走后，子目录的源路径已经不存在，搬它会失败并把整批拖回滚
                // （实测提示「删除失败：「b」移动失败，已全部还原」）。子目录本就随父目录一起进回收站。
                for (File file : TransferPlan.dropNested(files)) {
                    if (file != null && file.exists()) {
                        work.add(file);
                    }
                }
                if (work.isEmpty()) {
                    finish(activity, done, "没有可删除的文件，未做任何改动");
                    return;
                }
                // 预检：不能定位所在卷的项直接挡住整批，别等搬了一半才发现
                for (File file : work) {
                    if (dirFor(activity, file.getAbsolutePath()) == null) {
                        finish(activity, done, "删除失败：所在存储卷未就绪，未做任何改动");
                        return;
                    }
                }
                Tx tx = new Tx();
                List<File> sources = new ArrayList<>();
                List<File> targets = new ArrayList<>();
                String failure = null;
                for (File file : work) {
                    File dir = dirFor(activity, file.getAbsolutePath());
                    if (!ensureTrashDir(dir)) {
                        failure = "无法创建回收站目录";
                        break;
                    }
                    final File source = file;
                    final File target = uniqueTarget(dir, file.getName());
                    // 避让名是 rename 前一刻算的，两条删除线程同时跑（连点两次删除）可能算出
                    // 同一个名字，而 POSIX 的 rename 会静默覆盖——后到的把先到的文件吃掉，
                    // 回收站里只剩一条记录，另一个文件凭空消失。SafeRename 被占即拒绝。
                    String moveWhy = SafeRename.back(source, target);
                    if (moveWhy != null) {
                        failure = "「" + source.getName() + "」移动失败";
                        break;
                    }
                    tx.onRollback(new Runnable() {
                        @Override
                        public void run() {
                            // 交给 SafeRename：失败抛异常（Tx 只按异常计数，静默返回 false 会被
                            // 当成「已还原」），原位置被占则拒绝覆盖（POSIX rename 会静默吃掉）
                            SafeRename.backOrThrow(target, source);
                        }
                    });
                    sources.add(source);
                    targets.add(target);
                }
                if (failure != null) {
                    boolean restored = tx.rollback();
                    finish(activity, done, "删除失败：" + failure
                            + (restored ? "，已全部还原" : "，部分项目请手动核对"));
                    return;
                }
                // 全部搬进去了才写记录：此刻回滚已经不需要，记录不会变成幽灵
                long now = System.currentTimeMillis();
                SharedPreferences.Editor editor = prefs(activity).edit();
                List<String> removedPaths = new ArrayList<>();
                for (int i = 0; i < sources.size(); i++) {
                    editor.putString(targets.get(i).getName(),
                            sources.get(i).getAbsolutePath() + "\t" + now);
                    removedPaths.add(sources.get(i).getAbsolutePath());
                }
                // 用 commit 而非 apply：这一步是「文件已离开原位」之后的登记，
                // 异步写入遇到进程被杀就会留下无记录的孤儿文件，等于永久占空间。
                //noinspection ResultOfMethodCallIgnored
                editor.commit();
                IndexStore index = IndexStore.get(activity);
                index.removeAll(removedPaths);
                index.persist();
                finish(activity, done, "已移入回收站 " + sources.size() + " 项");
            }
        }, "lanjuan-trash-in").start();
    }

    /** 后台线程收尾：回主线程提示一次，再通知调用方刷新 */
    private static void finish(final Activity activity, final Done done, final String message) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Ui.toast(activity, message);
                if (done != null) {
                    done.onDone();
                }
            }
        });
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
                String backWhy = null;
                boolean ok = false;
                if (!sourceMissing) {
                    // 原路径不可解析时 parent 为 null：无从还原，保留记录别让文件失联
                    if (parent != null) {
                        //noinspection ResultOfMethodCallIgnored
                        parent.mkdirs();
                        target = uniqueRestoreTarget(parent, target.getName(), src.isDirectory());
                        // 必须走 SafeRename：避让名是「rename 前一刻」算出来的，两条恢复同时进来
                        // 会算出同一个空位，而 POSIX 的 rename 对已存在的目标是静默覆盖——
                        // 后到的把先到的文件吃掉，用户只看到「少了一个文件」。
                        // SafeRename 在目标被占时拒绝并给出原因，宁可报失败也不覆盖。
                        backWhy = SafeRename.back(src, target);
                        ok = backWhy == null;
                    }
                }
                // 仅「已恢复」或「回收站内本就没有该文件」才删记录。
                // renameTo 失败时必须保留记录：否则文件滞留在 .lanjuan_trash 且再无记录，
                // 自动清理永远扫不到它（孤儿不参与清理），等于永久占用空间。
                if (ok || sourceMissing) {
                    prefs(activity).edit().remove(item.trashName).commit();
                } else if (backWhy != null) {
                    // 界面文案保持原样，原因只进日志：排查「恢复失败」时得知道是
                    // 原位置被占（别人的文件，不能覆盖）还是改名本身失败
                    android.util.Log.w("LanjuanTrash", "restore failed: " + backWhy
                            + " path=" + item.originalPath);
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

    /**
     * 还原目标的避让名：后缀插在扩展名之前，且整名必须压进单段名上限。
     *
     * <p>不压上限的后果不是「名字难看」而是「恢复失败」：原名本身有接近 255 字节的
     * （电脑拷来、下载的），再拼「 (恢复)」就建不出来，rename 返回 false，
     * 用户点了恢复只得到一句「恢复失败」。
     */
    private static String suffixedName(String name, boolean directory, int index) {
        String tail = index <= 1 ? " (恢复)" : " (恢复 " + index + ")";
        if (directory) {
            return NameLimit.fit(name, NameLimit.MAX_BYTES - NameLimit.utf8Length(tail)) + tail;
        }
        int dot = name.lastIndexOf('.');
        if (dot <= 0) {
            return NameLimit.fit(name, NameLimit.MAX_BYTES - NameLimit.utf8Length(tail)) + tail;
        }
        String ext = name.substring(dot);
        int room = NameLimit.MAX_BYTES - NameLimit.utf8Length(tail) - NameLimit.utf8Length(ext);
        return NameLimit.fit(name.substring(0, dot), room) + tail + ext;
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
                    // 同 restore：避让名不是原子的，目标这一刻被占就拒绝，不覆盖别人的文件
                    String why = SafeRename.back(src, target);
                    if (why == null) {
                        landed = target;
                        IndexStore index = IndexStore.get(activity);
                        index.addSubtree(target);
                        index.persist();
                    } else {
                        android.util.Log.w("LanjuanTrash", "restore orphan failed: " + why
                                + " file=" + orphan.trashName);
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

    /** 彻底删除未登记项：走两段式，删不掉就提示，不谎报成功 */
    public static void deleteOrphan(final Activity activity, final Orphan orphan, final Done done) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                DeleteOutcome outcome = deleteForeverTx(activity, null,
                        java.util.Collections.singletonList(orphan));
                final boolean gone = outcome.failure == null && outcome.stuck == null;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!gone) {
                            Ui.toast(activity, "删除失败，文件仍保留在回收站"
                                    + backFailedTail(outcome));
                        } else {
                            Ui.toast(activity, "已彻底删除「" + orphan.originalName + "」");
                        }
                        if (done != null) {
                            done.onDone();
                        }
                    }
                });
            }
        }, "lanjuan-trash-del").start();
    }

    /** 彻底删除单条：走两段式（先暂存后真删），确认文件真的没了才删记录 */
    public static void deleteForever(final Activity activity, final Item item, final Done done) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                DeleteOutcome outcome = deleteForeverTx(activity,
                        java.util.Collections.singletonList(item), null);
                // 回收站里本就没有该文件（幽灵记录）时 outcome 也算成功：记录已被清掉
                final boolean ok = outcome.failure == null && outcome.stuck == null;
                final boolean reallyDeleted = ok && outcome.deleted > 0;
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (!ok) {
                            Ui.toast(activity, "删除失败，文件仍保留在回收站"
                                    + backFailedTail(outcome));
                        } else if (reallyDeleted) {
                            Ui.toast(activity, "已彻底删除「" + item.trashName + "」");
                        } else {
                            Ui.toast(activity, "文件已不在回收站，记录已清理");
                        }
                        if (done != null) {
                            done.onDone();
                        }
                    }
                });
            }
        }, "lanjuan-trash-del").start();
    }

    // ---------------- 批量（事务级） ----------------

    /**
     * 批量放回原处：<b>事务级</b>，串行执行，任一项失败就把已放回的整批挪回回收站。
     *
     * <p>旧实现是「N 个后台任务各干各的」：放回 10 项里第 6 项失败，前 5 项已经回到原目录、
     * 后 4 项还在回收站，用户看到的是「放回了一半」。这里改成一条线程串行做完，
     * 每成功一项登记撤销动作，失败即整批逆向退回，记录也只在整批成功后才删。
     */
    public static void restoreAll(final Activity activity, final List<Item> items,
                                  final List<Orphan> orphans, final Done done) {
        // 放回是整项 renameTo，一项就是一步，所以数字行按顶层项数、用「项」
        final TransferProgress progress =
                new TransferProgress(activity, "正在放回原处", false, false);
        progress.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                Tx tx = new Tx();
                List<File> targets = new ArrayList<>();
                List<String> dropRecords = new ArrayList<>();
                String failure = null;
                final int total = (items == null ? 0 : items.size())
                        + (orphans == null ? 0 : orphans.size());
                // 浅的先放回：同批里既有父目录又有子目录时，父目录先落地，子目录才有位置可回。
                // 顺序反过来会先 mkdirs 出一个空的父目录，等真正的父目录回来时只能改名成
                // 「a (恢复)」——一棵树被打散成两棵（实测：a/b/c.txt 与 a (恢复)/x.txt）。
                // 只排本地副本，不动调用方传进来的列表。
                final List<Item> ordered = shallowFirst(items);
                int processed = 0;
                if (ordered != null) {
                    for (Item item : ordered) {
                        progress.update(nameOf(item.originalPath), processed, total);
                        failure = restoreOne(activity, item, tx, targets, dropRecords);
                        if (failure != null) {
                            break;
                        }
                        processed++;
                    }
                }
                if (failure == null && orphans != null) {
                    for (Orphan orphan : orphans) {
                        progress.update(orphan.originalName, processed, total);
                        failure = restoreOrphanNow(orphan, tx, targets);
                        if (failure != null) {
                            break;
                        }
                        processed++;
                    }
                }
                progress.closeOnUi();
                if (failure != null) {
                    boolean restored = tx.rollback();
                    finish(activity, done, "放回失败：" + failure
                            + (restored ? "，已全部退回回收站" : "，部分项目请手动核对"));
                    return;
                }
                if (!dropRecords.isEmpty()) {
                    SharedPreferences.Editor editor = prefs(activity).edit();
                    for (String name : dropRecords) {
                        editor.remove(name);
                    }
                    //noinspection ResultOfMethodCallIgnored
                    editor.commit();
                }
                if (!targets.isEmpty()) {
                    IndexStore index = IndexStore.get(activity);
                    index.addSubtrees(targets);
                    index.persist();
                }
                finish(activity, done, "已放回 " + targets.size() + " 项");
            }
        }, "lanjuan-trash-restore").start();
    }

    /**
     * 按原路径深度升序（浅先）排一份副本，用于整批放回。
     * 同深度的保持原顺序（{@link java.util.Collections#sort} 是稳定排序）。
     */
    private static List<Item> shallowFirst(List<Item> items) {
        if (items == null || items.size() < 2) {
            return items;
        }
        List<Item> copy = new ArrayList<>(items);
        java.util.Collections.sort(copy, new java.util.Comparator<Item>() {
            @Override
            public int compare(Item a, Item b) {
                return RestorePlan.compareByDepth(a.originalPath, b.originalPath);
            }
        });
        return copy;
    }

    /** 取路径最后一段当显示名：进度框里的「当前项」用它，不带回收站的时间前缀 */
    private static String nameOf(String path) {
        if (path == null) {
            return "";
        }
        int cut = path.lastIndexOf('/');
        return cut >= 0 && cut + 1 < path.length() ? path.substring(cut + 1) : path;
    }

    /** @return null 表示成功；否则是失败原因 */
    private static String restoreOne(Activity activity, Item item, Tx tx, List<File> targets,
                                     List<String> dropRecords) {
        final File source = item.trashFile(activity);
        if (source == null) {
            return "「" + item.trashName + "」所在存储卷未就绪";
        }
        if (!source.exists()) {
            // 回收站里本来就没有（曾被外部清掉）：不算失败，顺手把幽灵记录清掉
            dropRecords.add(item.trashName);
            return null;
        }
        if (item.originalPath == null || item.originalPath.isEmpty()) {
            return "「" + item.trashName + "」没有原位置记录";
        }
        File target = new File(item.originalPath);
        File parent = target.getParentFile();
        if (parent == null) {
            return "「" + item.trashName + "」原位置不可解析";
        }
        //noinspection ResultOfMethodCallIgnored
        parent.mkdirs();
        if (!parent.isDirectory()) {
            return "无法重建原目录 " + parent.getAbsolutePath();
        }
        target = uniqueRestoreTarget(parent, target.getName(), source.isDirectory());
        // 避让名是「rename 前一刻」算的，与单条 restore 走同一道闸：
        // 目标这一刻被外部占用就拒绝，绝不静默覆盖别人的文件
        if (SafeRename.back(source, target) != null) {
            return "「" + source.getName() + "」放回失败";
        }
        final File restored = target;
        tx.onRollback(new Runnable() {
            @Override
            public void run() {
                // 抛异常才算失败：Tx 只按异常计数（renameTo 静默返回 false 会被误判为已退回）；
                // 回收站里同位置已被占时也不覆盖，宁可报失败让人核对
                SafeRename.backOrThrow(restored, source);
            }
        });
        targets.add(target);
        dropRecords.add(item.trashName);
        return null;
    }

    /** @return null 表示成功；否则是失败原因 */
    private static String restoreOrphanNow(Orphan orphan, Tx tx, List<File> targets) {
        final File source = orphan.file;
        if (!source.exists()) {
            return null;
        }
        if (orphan.rootDir == null) {
            return "「" + orphan.trashName + "」所在存储根不可用";
        }
        File target = uniqueRestoreTarget(orphan.rootDir, orphan.originalName,
                source.isDirectory());
        // 与单条 restoreOrphan 同一道闸：目标被占即拒绝，不覆盖别人刚落地的文件
        if (SafeRename.back(source, target) != null) {
            return "「" + orphan.trashName + "」放回失败";
        }
        final File restored = target;
        tx.onRollback(new Runnable() {
            @Override
            public void run() {
                // 抛异常才算失败：Tx 只按异常计数（renameTo 静默返回 false 会被误判为已退回）；
                // 回收站里同位置已被占时也不覆盖
                SafeRename.backOrThrow(restored, source);
            }
        });
        targets.add(target);
        return null;
    }

    /** 暂存区里的一项：暂存位置、回收站里的原位置、所属记录名（孤儿为 null） */
    private static final class Staged {
        final File staged;
        final File origin;
        final String record;

        Staged(File staged, File origin, String record) {
            this.staged = staged;
            this.origin = origin;
            this.record = record;
        }
    }

    /**
     * 批量彻底删除：<b>两段式</b>——先把待删项全部改名进同卷隐藏暂存区，全部到位后才真删。
     *
     * <p>为什么要两段：删除不可逆，一旦「删了 3 项、第 4 项失败」就再也补不回来。改名是元数据
     * 操作（同卷几乎零成本、不占额外空间），把「能不能全部搬走」先验证完，再动手真删——
     * 搬的阶段任一步失败，全部改名退回，等于什么都没发生。
     *
     * <p>真删阶段仍可能撞上删不动的项（权限、只读挂载）。此时把该项与尚未开删的项一起退回
     * 回收站，记录保持不动，提示里如实说明「哪一项没删掉、已退回」。
     *
     * <p>暂存目录放在各存储根的 {@code .lanjuan_txn} 下：点开头，索引不扫；又在
     * {@code .lanjuan_trash} 之外，不会在回收站里多出「未登记」条目。
     */
    public static void deleteAllForever(final Activity activity, final List<Item> items,
                                        final List<Orphan> orphans, final Done done) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                DeleteOutcome outcome = deleteForeverTx(activity, items, orphans);
                String message;
                if (outcome.failure != null) {
                    message = "彻底删除失败：" + outcome.failure
                            + (outcome.rollbackOk ? "，未做任何改动" : "，部分项目请手动核对");
                } else if (outcome.stuck == null) {
                    message = "已彻底删除 " + outcome.deleted + " 项";
                } else if (outcome.deleted == 0) {
                    message = "彻底删除失败：「" + outcome.stuck + "」删不掉，已退回回收站"
                            + (outcome.stuckPartial ? "（内容可能不完整）" : "")
                            + backFailedTail(outcome);
                } else {
                    message = "已彻底删除 " + outcome.deleted + " 项；「" + outcome.stuck
                            + "」删不掉，已与其余项目一起退回回收站"
                            + (outcome.stuckPartial ? "（内容可能不完整）" : "")
                            + backFailedTail(outcome);
                }
                finish(activity, done, message);
            }
        }, "lanjuan-trash-del").start();
    }

    /**
     * 「退回回收站」没全成时的补充说明。
     *
     * <p>没退回的项仍在同卷隐藏暂存区（{@code .lanjuan_txn}）里，记录也还留着，
     * 下次进前台由 {@link #sweepStagingNow} 搬回面板——所以不是丢数据。
     * 但当下必须说出来：面板上少的那几项，用户会以为被删掉了。
     */
    private static String backFailedTail(DeleteOutcome outcome) {
        if (outcome.backFailed <= 0) {
            return "";
        }
        return "（另有 " + outcome.backFailed + " 项暂未回到面板，下次启动会自动退回）";
    }

    /** 两段式删除的结果 */
    private static final class DeleteOutcome {
        /** 搬阶段失败原因；非 null 表示一项都没删 */
        String failure;
        /** 搬阶段回滚是否全部成功 */
        boolean rollbackOk;
        /** 真删成功的项数 */
        int deleted;
        /** 真删阶段删不掉的项（已退回回收站）；null 表示全部删净 */
        String stuck;
        /** 被退回的那一项是否已经被删掉了一部分（内容不完整） */
        boolean stuckPartial;
        /**
         * 退回阶段没能搬回回收站的项数（0 = 全部退回成功）。
         * 这些项仍在隐藏暂存区里，记录也还在，下次进前台由 sweep 搬回；
         * 但当下必须如实说，不能让用户以为它们已经在面板上了。
         */
        int backFailed;
        /** 第一条退回失败的原因，用于提示与日志 */
        String backReason;
    }

    /**
     * 两段式删除的同步核心：先把待删项全部改名进同卷暂存区，全部到位后才真删。
     *
     * <p>同步执行，调用方负责线程与提示——单项删除与批量删除走同一套逻辑，语义不会分叉。
     */
    private static DeleteOutcome deleteForeverTx(Activity activity, List<Item> items,
                                                 List<Orphan> orphans) {
        DeleteOutcome result = new DeleteOutcome();
        Tx tx = new Tx();
        List<Staged> staged = new ArrayList<>();
        List<String> ghostRecords = new ArrayList<>();
        String failure = null;
        String stamp = String.valueOf(System.currentTimeMillis());
        if (items != null) {
            for (Item item : items) {
                File source = item.trashFile(activity);
                if (source == null) {
                    failure = "「" + item.trashName + "」所在存储卷未就绪";
                    break;
                }
                if (!source.exists()) {
                    ghostRecords.add(item.trashName);
                    continue;
                }
                File dest = stagingFile(source, stamp, item.trashName);
                if (dest == null || !source.renameTo(dest)) {
                    failure = "「" + source.getName() + "」暂存失败";
                    break;
                }
                tx.onRollback(stagedBack(dest, source));
                staged.add(new Staged(dest, source, item.trashName));
            }
        }
        if (failure == null && orphans != null) {
            for (Orphan orphan : orphans) {
                File source = orphan.file;
                if (!source.exists()) {
                    continue;
                }
                File dest = stagingFile(source, stamp, orphan.trashName);
                if (dest == null || !source.renameTo(dest)) {
                    failure = "「" + source.getName() + "」暂存失败";
                    break;
                }
                tx.onRollback(stagedBack(dest, source));
                staged.add(new Staged(dest, source, null));
            }
        }
        if (failure != null) {
            result.failure = failure;
            result.rollbackOk = tx.rollback();
            return result;
        }
        // 第二段：真删。删不动就把这一项与后面还没开删的一起退回收站
        List<String> dropRecords = new ArrayList<>(ghostRecords);
        int deleted = 0;
        String stuck = null;
        boolean stuckPartial = false;
        for (int i = 0; i < staged.size(); i++) {
            Staged s = staged.get(i);
            int before = nodeCount(s.staged);
            FileOps.deleteTree(s.staged);
            if (s.staged.exists()) {
                stuck = s.staged.getName();
                // deleteTree 可能删掉一部分才卡住：退回回收站的那一项内容已经不全，
                // 提示里必须说出来，否则用户以为拿回了完整文件
                stuckPartial = nodeCount(s.staged) < before;
                for (int j = i; j < staged.size(); j++) {
                    // 一项都别落下：这里失败不能中断循环，后面还有本该退回的项。
                    // 但失败必须记账——旧代码 //noinspection 吞掉返回值，界面照样说
                    // 「文件仍保留在回收站」，而它其实还藏在 .lanjuan_txn 里。
                    String why = SafeRename.back(staged.get(j).staged, staged.get(j).origin);
                    if (why != null) {
                        result.backFailed++;
                        if (result.backReason == null) {
                            result.backReason = why;
                        }
                    }
                }
                break;
            }
            deleted++;
            if (s.record != null) {
                dropRecords.add(s.record);
            }
        }
        if (!dropRecords.isEmpty()) {
            SharedPreferences.Editor editor = prefs(activity).edit();
            for (String name : dropRecords) {
                editor.remove(name);
            }
            //noinspection ResultOfMethodCallIgnored
            editor.commit();
        }
        result.deleted = deleted;
        result.stuck = stuck;
        result.stuckPartial = stuckPartial;
        result.rollbackOk = true;
        // 收尾：暂存目录（含 .lanjuan_txn 本身）能删就删，别在用户存储根上留空壳。
        // delete() 只在目录为空时成功，被退回的项自然保留它所在的目录。
        java.util.Set<File> dirs = new java.util.LinkedHashSet<>();
        for (Staged s : staged) {
            File dir = s.staged.getParentFile();
            if (dir != null) {
                dirs.add(dir);
            }
        }
        for (File dir : dirs) {
            //noinspection ResultOfMethodCallIgnored
            dir.delete();
            File holder = dir.getParentFile();
            if (holder != null) {
                //noinspection ResultOfMethodCallIgnored
                holder.delete();
            }
        }
        return result;
    }

    private static Runnable stagedBack(final File staged, final File origin) {
        return new Runnable() {
            @Override
            public void run() {
                // 失败必须抛：Tx 只认异常，renameTo 返回 false 会被当成「撤销成功」，
                // 于是界面报「已全部还原」而文件其实还留在暂存区（详见 Tx 类注释）；
                // 回收站里的原位若已被占，同样不覆盖
                SafeRename.backOrThrow(staged, origin);
            }
        };
    }

    /** 暂存路径：与源同卷（同一存储根的 .lanjuan_txn 下），点开头不进索引、不进回收站列表 */
    private static File stagingFile(File source, String stamp, String name) {
        // 与 Item.trashFile 同一道闸：名字不是纯文件名就拒绝，免得暂存到回收站之外
        if (!isPlainName(name)) {
            return null;
        }
        File trashDir = source.getParentFile();
        File root = trashDir == null ? null : trashDir.getParentFile();
        if (root == null) {
            return null;
        }
        File dir = new File(new File(root, AppDirs.STAGING), stamp);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return null;
        }
        return new File(dir, name);
    }

    /**
     * 统计一棵树的节点数（含根），用来判断「删不动退回」的那一项是否已被删掉一部分。
     * 只用在失败路径上（真删卡住时才调两次），不在热路径。
     */
    private static int nodeCount(File file) {
        if (file == null || !file.exists()) {
            return 0;
        }
        int count = 1;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    count += nodeCount(child);
                }
            }
        }
        return count;
    }

    /** 暂存批次超过这个时长还没收尾，就算「上次被中断留下的」：更新的批次可能正在跑，不碰 */
    private static final long STALE_STAGING_MS = 60_000L;

    /**
     * 清扫上次中断留下的暂存区（同步执行，调用方负责线程）。
     *
     * <p>彻底删除是两段式：先把待删项改名进 {@code <root>/.lanjuan_txn/<stamp>/}，全部到位才真删。
     * 若进程在「搬完了、还没删完」之间被杀（切后台被系统回收、崩溃、force-stop），文件就滞留在
     * 暂存区：<b>记录还在</b>，所以回收站列表照常显示这一项，但实体在隐藏目录里——索引不扫、
     * 列表不列，用户点「彻底删除」只会得到「文件已不在回收站，记录已清理」，记录没了、
     * 文件从此永久占空间。
     *
     * <p>处理方式是<b>搬回</b>而不是删：残留项在 {@code .lanjuan_trash} 里都有同名记录，搬回去
     * 就恢复成正常项；万一没有记录，它也会以「未登记」的样子出现在回收站里，用户能看见、
     * 能放回、能删。任何情况下都不静默丢数据。
     *
     * <p>只碰创建超过 {@link #STALE_STAGING_MS} 的批次：更新的批次可能正被另一个线程处理，
     * 动它会和正在进行的删除抢文件。
     *
     * @return 搬回回收站的项数
     */
    private static int sweepStagingNow(Activity activity) {
        int back = 0;
        for (StorageRoots.Root root : StorageRoots.list(activity)) {
            if (root.dir == null) {
                continue;
            }
            File holder = new File(root.dir, ".lanjuan_txn");
            File[] batches = holder.listFiles();
            if (batches == null || batches.length == 0) {
                //noinspection ResultOfMethodCallIgnored
                holder.delete();
                continue;
            }
            long now = System.currentTimeMillis();
            File trash = new File(root.dir, ".lanjuan_trash");
            for (File batch : batches) {
                if (!batch.isDirectory()) {
                    //noinspection ResultOfMethodCallIgnored
                    batch.delete();
                    continue;
                }
                long stamp = parse(batch.getName(), -1L);
                if (stamp >= 0 && now - stamp < STALE_STAGING_MS) {
                    continue;
                }
                File[] leftovers = batch.listFiles();
                if (leftovers != null) {
                    for (File item : leftovers) {
                        File restored = new File(trash, item.getName());
                        if (restored.exists()) {
                            // 同名已在回收站：两侧都有实体，属异常。不覆盖也不删，
                            // 留在暂存区并留日志，宁可占一点空间
                            android.util.Log.w("LanjuanTrash",
                                    "staging conflict: " + restored.getAbsolutePath());
                            continue;
                        }
                        //noinspection ResultOfMethodCallIgnored
                        ensureTrashDir(trash);
                        if (item.renameTo(restored)) {
                            back++;
                        }
                    }
                }
                // 空了才删得掉：还有冲突项没搬走的批次会保留到下次
                //noinspection ResultOfMethodCallIgnored
                batch.delete();
            }
            //noinspection ResultOfMethodCallIgnored
            holder.delete();
        }
        if (back > 0) {
            android.util.Log.i("LanjuanTrash", "staging swept back n=" + back);
        }
        return back;
    }

    /**
     * 清除超过保留期（60 天）的记录与文件，每次进入前台时调用。
     * 只处理有记录、且带合法删除时间的项：孤儿与损坏记录一律跳过，它们不参与自动清除。
     *
     * <p>清理走的是与手动彻底删除同一套两段式事务（{@link #deleteForeverTx}）：先把过期的
     * 全部改名进暂存区，全都搬得动才真删。自动清理同样是批量删除，一次删不完就不该删一半——
     * 搬不动就整批退回，记录保持原样，下次进前台再试。
     *
     * <p>提示只在真的清掉东西时弹一条汇总（用户 2026-10-31 定：清了才弹一条，没清不吵）。
     * 被单次上限（{@link #PURGE_BATCH}）截下来的那些不算「没清」——它们原样留在回收站，
     * 只在汇总尾巴上补一句还剩多少，下次进前台接着清。
     */
    public static void purgeExpired(final Activity activity) {
        purgeExpired(activity, null);
    }

    /**
     * 同上，并在这一趟跑完后回调一次（回调在 UI 线程）。
     *
     * <p>为什么要回调：{@code onResume} 里这边起的是后台线程，紧接着的 {@code trashPage.reload()}
     * 是同步读——读到的是清理前的列表；清理完成又没人告诉页面，用户就会看到「刚被自动删掉的
     * 条目还列在回收站里」，点一下才知道已经不在。
     *
     * <p>重入闸：{@code onResume} 每次都会调，快速切前后台会叠出多条线程各自扫同一份记录——
     * A 把某项搬进暂存区、B 见状当成幽灵记录删掉记录、A 再回滚搬回，文件就成了无主的孤儿。
     * 同一时刻只允许一条在跑，跑完再放行。
     */
    public static void purgeExpired(final Activity activity, final Done onChange) {
        if (!purging.compareAndSet(false, true)) {
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    purgeNow(activity);
                } finally {
                    // 无论中途是否异常都要放行，否则一次异常就把自动清理永久卡死
                    purging.set(false);
                    if (onChange != null) {
                        activity.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                onChange.onDone();
                            }
                        });
                    }
                }
            }
        }, "lanjuan-trash-purge").start();
    }

    /** 进前台这一趟的实际内容（同步执行，调用方负责线程与重入） */
    private static void purgeNow(Activity activity) {
        // 先收尾「上次没删完」的残局，再清过期项：两者都要动 .lanjuan_trash，
        // 放在同一条线程里天然串行，不会互抢（详见 sweepStagingNow）
        final int back = sweepStagingNow(activity);
        long deadline = System.currentTimeMillis() - RETAIN_MILLIS;
        SharedPreferences sp = prefs(activity);
        List<Item> expired = new ArrayList<>();
        for (java.util.Map.Entry<String, ?> e : sp.getAll().entrySet()) {
            String[] parts = parseRecord(String.valueOf(e.getValue()));
            if (parts[1].isEmpty()) {
                // 记录损坏：宁可留着让人看见，也不能当成「早已过期」删文件
                continue;
            }
            long at = parse(parts[1], -1L);
            if (at < 0 || at >= deadline) {
                continue;
            }
            Item item = new Item(e.getKey(), parts[0], at);
            // 用原路径定位卷，而不是「文件存在的那个卷」：卷在、文件已被外部清掉时，
            // 这条记录同样要摘掉，否则永远过期不掉，每次进前台都白扫一遍
            if (item.trashFile(activity) == null) {
                // 卷未挂载：保留，等能访问时再清
                continue;
            }
            expired.add(item);
        }
        if (back > 0) {
            // 这些是上次「已搬进暂存区、还没删完」就被打断的文件：记录一直在，
            // 实体却藏在隐藏目录里，用户点彻底删除只会得到「文件已不在回收站」。
            // 搬回回收站后立刻变回一个能看见、能操作的正常项。
            activity.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    Ui.toast(activity, "上次未删完的 " + back + " 项已退回回收站");
                }
            });
        }
        if (expired.isEmpty()) {
            return;
        }
        // 最老的先清。除了语义上最该走的先走，还保证限流后剩下的必然是较新的：
        // 下次进前台按同一顺序继续推进，不会出现某项因为迭代序漂移被反复跳过。
        java.util.Collections.sort(expired, new java.util.Comparator<Item>() {
            @Override
            public int compare(Item a, Item b) {
                return a.deletedAt < b.deletedAt ? -1 : (a.deletedAt > b.deletedAt ? 1 : 0);
            }
        });
        // 见 PURGE_BATCH：一次最多 50 项，剩下的下次继续
        final List<Item> batch = expired.size() > PURGE_BATCH
                ? new ArrayList<>(expired.subList(0, PURGE_BATCH))
                : expired;
        final int remaining = expired.size() - batch.size();
        final DeleteOutcome outcome = deleteForeverTx(activity, batch, null);
        android.util.Log.i("LanjuanTrash", "purge expired n=" + expired.size()
                + " batch=" + batch.size() + " remaining=" + remaining
                + " deleted=" + outcome.deleted
                + (outcome.failure != null ? " failure=" + outcome.failure : ""));
        if (outcome.deleted <= 0) {
            // 一条都没删掉（都是幽灵记录，或整批搬不动已退回）：无事可说
            return;
        }
        final String message = "回收站已自动删除 " + outcome.deleted + " 项超过 60 天的文件"
                + (remaining > 0 ? "，另有 " + remaining + " 项将于下次自动清理" : "");
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                Ui.toast(activity, message);
            }
        });
    }

    /** 自动清理的重入闸：同一时刻只允许一条在跑 */
    private static final java.util.concurrent.atomic.AtomicBoolean purging =
            new java.util.concurrent.atomic.AtomicBoolean(false);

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
        return new File(best.dir, AppDirs.TRASH);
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

    /**
     * 回收站内的目标名：时间戳前缀防重名。
     *
     * <p>必须压到单段名上限（255 字节）以内：前缀本身占 14 字节，而用户存储里
     * 电脑拷来 / 浏览器下载的文件名动辄两三字节一个字的一百多字，加上前缀就超限，
     * {@code renameTo} 直接失败——用户看到的是「删不掉」。名字只用于显示与定位，
     * 原来的完整路径另存在记录里，所以截断名字不影响恢复。
     */
    private static File uniqueTarget(File dir, String name) {
        long stamp = System.currentTimeMillis();
        File target = new File(dir, NameLimit.withPrefix(stamp + "_", name, NameLimit.MAX_BYTES));
        int i = 1;
        while (target.exists()) {
            target = new File(dir,
                    NameLimit.withPrefix(stamp + "_" + i + "_", name, NameLimit.MAX_BYTES));
            i++;
        }
        return target;
    }

    /**
     * 是否是纯文件名：非空、不含路径分隔符、不是 . 或 ..（防记录污染越界删除）。
     *
     * <p>{@code .nomedia} 也算非法：那是我们自己放进回收站的屏蔽标记，不是删除项。
     * 它每个卷的回收站里都有一份，若允许当记录名，{@code dirForTrashName} 的「按名字反查卷」
     * 会误判到错误的卷上（实测：拔卡后本该保留的记录被当成可清项）。
     */
    private static boolean isPlainName(String name) {
        if (name == null || name.isEmpty() || NOMEDIA.equals(name)) {
            return false;
        }
        if (".".equals(name) || "..".equals(name)) {
            return false;
        }
        return name.indexOf('/') < 0 && name.indexOf('\\') < 0;
    }

    /**
     * 回收站目录：建好，并放一个 {@code .nomedia}。
     * 不放的话系统媒体库会把回收站里的照片重新扫进相册，用户以为「删了还在」。
     * 建不出来只影响这一点，不影响删除本身，所以失败不报错。
     */
    private static boolean ensureTrashDir(File dir) {
        if (dir == null) {
            return false;
        }
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return false;
        }
        File noMedia = new File(dir, NOMEDIA);
        if (!noMedia.exists()) {
            try {
                //noinspection ResultOfMethodCallIgnored
                noMedia.createNewFile();
            } catch (Exception ignored) {
                // 忽略：没权限就算了
            }
        }
        return true;
    }

    /** 从回收站文件名反推原名：剥掉 uniqueTarget 加的 13 位毫秒时间戳前缀。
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
