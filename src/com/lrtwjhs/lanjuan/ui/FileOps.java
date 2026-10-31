package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.MimeTypeMap;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.MoveRestore;
import com.lrtwjhs.lanjuan.core.Tx;
import com.lrtwjhs.lanjuan.core.TypeRegistry;
import com.lrtwjhs.lanjuan.data.AccessLogStore;
import com.lrtwjhs.lanjuan.data.IndexStore;
import com.lrtwjhs.lanjuan.data.ShareProvider;

import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 文件操作：打开、分享、重命名、删除、新建文件夹、复制与移动。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class FileOps {

    public interface Done {
        void onDone();
    }

    /** 新建与重命名时可输名称的字数上限，与输入框过滤保持一致 */
    static final int NAME_MAX = 20;

    /**
     * 新建文件可选类型，标签按「后缀　中文说明」排，常用的在前。
     * 三个数组一一对应，后缀由选择决定，用户只填名称。
     */
    private static final String[] NEW_FILE_LABELS = {
            "TXT　纯文本", "MD　Markdown", "DOCX　Word 文档", "XLSX　Excel 表格",
            "PPTX　演示文稿", "PDF　便携文档", "CSV　表格数据", "HTML　网页",
            "JSON　数据", "XML　数据", "YAML　配置", "LOG　日志", "INI　配置",
            "JAVA　源代码", "KT　Kotlin", "JS　JavaScript", "TS　TypeScript",
            "PY　Python", "C　源代码", "CPP　C++", "GO　源代码", "SH　Shell 脚本",
            "SQL　语句", "CSS　样式", "SVG　矢量图", "ZIP　压缩包"};

    private static final String[] NEW_FILE_EXTS = {
            "txt", "md", "docx", "xlsx", "pptx", "pdf", "csv", "html",
            "json", "xml", "yml", "log", "ini",
            "java", "kt", "js", "ts", "py", "c", "cpp", "go", "sh", "sql", "css",
            "svg", "zip"};

    private FileOps() {
    }

    // ---------------- 打开与分享 ----------------

    public static String mimeOf(File file) {
        String ext = TypeRegistry.extensionOf(file.getName());
        if (!ext.isEmpty()) {
            String mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext);
            if (mime != null) {
                return mime;
            }
        }
        if ("apk".equals(ext)) {
            return "application/vnd.android.package-archive";
        }
        return "*/*";
    }

    public static void open(Activity activity, File file) {
        // 记一笔常开：检索同分时让刚打开过的靠前（不参与相关度分数）
        AccessLogStore.get(activity).note(file.getAbsolutePath());
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setDataAndType(ShareProvider.uriFor(file), mimeOf(file));
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(intent);
        } catch (Exception e) {
            Ui.toast(activity, "没有可打开此文件的程序");
        }
    }

    public static void share(Activity activity, File file) {
        Uri uri = ShareProvider.uriFor(file);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType(mimeOf(file));
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(Intent.createChooser(intent, "分享「" + file.getName() + "」"));
        } catch (Exception e) {
            Ui.toast(activity, "没有可分享的程序");
        }
    }

    /** 多文件分享 */
    public static void shareMany(Activity activity, List<File> files) {
        if (files == null || files.isEmpty()) {
            return;
        }
        if (files.size() == 1) {
            share(activity, files.get(0));
            return;
        }
        String type = mimeOf(files.get(0));
        ArrayList<Uri> uris = new ArrayList<>();
        for (File file : files) {
            if (!type.equals(mimeOf(file))) {
                type = "*/*";
            }
            uris.add(ShareProvider.uriFor(file));
        }
        Intent intent = new Intent(Intent.ACTION_SEND_MULTIPLE);
        intent.setType(type);
        intent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            activity.startActivity(Intent.createChooser(intent, "分享 " + files.size() + " 个文件"));
        } catch (Exception e) {
            Ui.toast(activity, "没有可分享的程序");
        }
    }

    // ---------------- 重命名 ----------------

    public static void rename(final Activity activity, final FileEntry entry, final Done done) {
        final File source = new File(entry.path);
        if (!source.exists()) {
            Ui.toast(activity, "文件已不存在");
            return;
        }
        String initial = entry.directory ? entry.name : stripExtension(entry.name);
        // 类型不在这里改，只在右侧标出后缀；文件夹与无后缀文件不占位，输入框自己铺满
        String shown = (entry.directory || entry.ext.isEmpty())
                ? null : "." + entry.ext.toUpperCase(Locale.US);
        Dialogs.inputWithSuffix(activity, "重命名", initial, "输入新名称", shown, NAME_MAX,
                new Dialogs.InputHandler() {
            @Override
            public boolean onInput(String text) {
                String name = text.trim();
                if (name.isEmpty()) {
                    Ui.toast(activity, "名称不能为空");
                    return false;
                }
                if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
                    Ui.toast(activity, "名称不能包含斜杠");
                    return false;
                }
                String finalName = renamedName(name, entry.ext, entry.directory);
                if (finalName.equals(entry.name)) {
                    return true;
                }
                final File target = new File(source.getParentFile(), finalName);
                // 仅大小写不同的改名在部分文件系统上会与自身冲突，需要借用临时名中转
                final boolean caseOnly = target.getAbsolutePath()
                        .equalsIgnoreCase(source.getAbsolutePath())
                        && !target.getAbsolutePath().equals(source.getAbsolutePath());
                if (!caseOnly && target.exists()) {
                    // 重命名不动后缀，撞上的文件必然是同后缀；撞上文件夹则属另一类
                    Ui.toast(activity, nameTakenTip(target, true, !entry.directory));
                    return false;
                }
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final boolean ok = renameNow(source, target, caseOnly);
                        if (ok) {
                            IndexStore index = IndexStore.get(activity);
                            index.renamePath(entry.path, target.getAbsolutePath());
                            index.persist();
                        }
                        activity.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (ok) {
                                    Ui.toast(activity, "已重命名为「" + target.getName() + "」");
                                    if (done != null) {
                                        done.onDone();
                                    }
                                } else {
                                    Ui.toast(activity, "重命名失败，可能无写入权限");
                                }
                            }
                        });
                    }
                }, "lanjuan-rename").start();
                return true;
            }
        });
    }

    /**
     * 重命名后落到磁盘的完整文件名。
     *
     * 弹窗右侧只读地标着原后缀、且明说「类型不在这里改」，所以输入框里的点一律算名字的
     * 一部分 —— 「2024.10.29」「v1.2 finale」都得原样保留，不能把 .29 / .2 当成新后缀，
     * 否则改个日期式文件名就会把 .txt 悄悄换成 .29。只有用户已经手打了同名后缀
     * （输入「报告.pdf」而原后缀就是 pdf）时不再叠加，避免出现「报告.pdf.pdf」。
     * 文件夹与原本无后缀的文件都不补。
     */
    static String renamedName(String input, String ext, boolean directory) {
        if (directory || ext == null || ext.isEmpty()) {
            return input;
        }
        String suffix = "." + ext;
        return input.toLowerCase(Locale.US).endsWith(suffix.toLowerCase(Locale.US))
                ? input : input + suffix;
    }

    /**
     * 重名时的提示语：按「撞上的是文件夹还是文件」分开说，别说错类型。
     *
     * <p>同一目录下文件与文件夹共用一个命名空间，系统层面不允许任何同名项，
     * 所以判重一律拦全部同名项（不能只拦同类，否则落到 mkdir/rename 才失败，
     * 用户只会看到「操作失败」）。但提示要说清撞上的是哪一类：
     * 文件夹重命名撞上同名文件时说「已存在该名字的文件夹」会误导人。</p>
     *
     * @param target   已经存在的那个同名项，用它区分文件夹与文件
     * @param renaming 是否重命名场景（新建传 false），决定要不要加「目录下」
     * @param sameKind 是否与待命名项同类型；只有「重命名同后缀文件」为 true，
     *                 此时说「同类型文件」比泛泛的「文件」更准确
     */
    static String nameTakenTip(File target, boolean renaming, boolean sameKind) {
        if (target.isDirectory()) {
            return "目录下已存在该名字的文件夹，请重新命名！";
        }
        if (!renaming) {
            return "已存在该名字的文件，请重新命名！";
        }
        return sameKind
                ? "已存在该名字的同类型文件，请重新命名！"
                : "目录下已存在该名字的文件，请重新命名！";
    }

    private static boolean renameNow(File source, File target, boolean caseOnly) {
        if (!caseOnly) {
            return source.renameTo(target);
        }
        File temp = new File(source.getParentFile(),
                ".lanjuan-rename-" + System.currentTimeMillis());
        if (!source.renameTo(temp)) {
            return false;
        }
        if (temp.renameTo(target)) {
            return true;
        }
        temp.renameTo(source);
        return false;
    }

    // ---------------- 新建文件夹 ----------------

    public static void newFolder(final Activity activity, final File parent, final Done done) {
        Dialogs.input(activity, "新建文件夹", "新建文件夹", "文件夹名称", NAME_MAX,
                new Dialogs.InputHandler() {
                    @Override
                    public boolean onInput(String text) {
                        String name = text.trim();
                        if (name.isEmpty()) {
                            Ui.toast(activity, "名称不能为空");
                            return false;
                        }
                        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) {
                            Ui.toast(activity, "名称不能包含斜杠");
                            return false;
                        }
                        final File target = new File(parent, name);
                        if (target.exists()) {
                            Ui.toast(activity, nameTakenTip(target, false, false));
                            return false;
                        }
                        new Thread(new Runnable() {
                            @Override
                            public void run() {
                                final boolean ok = target.mkdirs();
                                if (ok) {
                                    IndexStore index = IndexStore.get(activity);
                                    index.addSubtree(target);
                                    index.persist();
                                }
                                activity.runOnUiThread(new Runnable() {
                                    @Override
                                    public void run() {
                                        if (ok) {
                                            Ui.toast(activity, "已新建「" + target.getName() + "」");
                                            if (done != null) {
                                                done.onDone();
                                            }
                                        } else {
                                            Ui.toast(activity, "新建失败，可能无写入权限");
                                        }
                                    }
                                });
                            }
                        }, "lanjuan-mkdir").start();
                        return true;
                    }
                });
    }

    /**
     * 在 parent 下新建空文件：名称与类型在同一张卡片里填，后缀由右侧下拉的类型决定。
     * 早先是让用户自己打「名称（含扩展名）」，后缀漏写、写成大写、写成中文标点的都很常见，
     * 建出来的文件既不被本 App 归类、也调不起能打开它的 App，所以改由类型定后缀。
     */
    public static void newFile(final Activity activity, final File parent, final Done done) {
        Dialogs.inputWithType(activity, "新建文件", "", "文件名称",
                NEW_FILE_LABELS, NEW_FILE_EXTS, 0, NAME_MAX,
                new Dialogs.TypedInputHandler() {
                    @Override
                    public boolean onInput(String text, String ext) {
                        String base = text.trim();
                        if (base.isEmpty()) {
                            Ui.toast(activity, "名称不能为空");
                            return false;
                        }
                        if (base.indexOf('/') >= 0 || base.indexOf('\\') >= 0) {
                            Ui.toast(activity, "名称不能包含斜杠");
                            return false;
                        }
                        // 用户自己补了同名后缀就不再叠加，避免 note.txt.txt
                        String suffix = "." + ext;
                        String name = base.toLowerCase(Locale.US).endsWith(suffix)
                                ? base : base + suffix;
                        File target = new File(parent, name);
                        if (target.exists()) {
                            Ui.toast(activity, nameTakenTip(target, false, false));
                            return false;
                        }
                        createEmptyFile(activity, target, done);
                        return true;
                    }
                });
    }

    private static void createEmptyFile(final Activity activity, final File target,
                                        final Done done) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean created;
                try {
                    created = target.createNewFile();
                } catch (Exception e) {
                    created = false;
                }
                final boolean ok = created;
                if (ok) {
                    IndexStore index = IndexStore.get(activity);
                    index.addSubtree(target);
                    index.persist();
                }
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (ok) {
                            Ui.toast(activity, "已新建「" + target.getName() + "」");
                            if (done != null) {
                                done.onDone();
                            }
                        } else {
                            Ui.toast(activity, "新建失败，可能无写入权限");
                        }
                    }
                });
            }
        }, "lanjuan-newfile").start();
    }

    // ---------------- 删除（先入回收站） ----------------

    /** 删除 = 移入回收站，60 天后自动清除；彻底删除走 Trash */
    public static void delete(final Activity activity, final List<File> files, final Done done) {
        if (files == null || files.isEmpty()) {
            return;
        }
        String text;
        if (files.size() == 1) {
            File file = files.get(0);
            text = "将把「" + file.getName() + "」"
                    + (file.isDirectory() ? "及其全部内容" : "") + "移入回收站，60 天后自动清除。";
        } else {
            text = "将把选中的 " + files.size() + " 项移入回收站，60 天后自动清除。";
        }
        Dialogs.confirm(activity, "删除", text, "删除", new Runnable() {
            @Override
            public void run() {
                Trash.moveTo(activity, files, new Trash.Done() {
                    @Override
                    public void onDone() {
                        if (done != null) {
                            done.onDone();
                        }
                    }
                });
            }
        });
    }

    /** 递归删除，返回实际删除的条目数 */
    public static int deleteTree(File file) {
        int count = 0;
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            if (children != null) {
                for (File child : children) {
                    count += deleteTree(child);
                }
            }
        }
        return file.delete() ? count + 1 : count;
    }

    // ---------------- 复制与移动 ----------------

    /** child 是否位于 parent 之中（含同一路径） */
    public static boolean isInside(File child, File parent) {
        return com.lrtwjhs.lanjuan.core.TransferPlan.isInside(child, parent);
    }

    /**
     * 复制 / 移动的确认入口：先预检重名，再弹确认窗，用户确认后才真正执行。
     *
     * <p>四个入口（文件菜单、文件页、搜索页、分类详情）都走这里，交互只有一条：
     * <ul>
     *   <li>无重名 → 「确认 / 取消」，确认后照常执行；</li>
     *   <li>有重名 → 列出冲突项，「继续」全部递增命名、「跳过」只处理不冲突的、「取消」什么都不做。</li>
     * </ul>
     * 预检放后台线程：选中几百项时逐个 {@code exists()} 在主线程会卡一下。
     */
    public static void confirmTransfer(final Activity activity, final List<File> sources,
                                       final File targetDir, final boolean move,
                                       final Done done) {
        if (sources == null || sources.isEmpty()) {
            return;
        }
        if (targetDir == null || !targetDir.isDirectory()) {
            Ui.toast(activity, "目标目录不可用");
            return;
        }
        final List<File> work = com.lrtwjhs.lanjuan.core.TransferPlan.workable(sources, targetDir);
        if (work.isEmpty()) {
            Ui.toast(activity, move ? "所选项目已在目标目录中" : "目标目录与源目录相同");
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<File> clash = com.lrtwjhs.lanjuan.core.TransferPlan
                        .conflicts(work, targetDir);
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        TransferPrompt.show(activity, work, clash, targetDir, move,
                                new TransferPrompt.Callback() {
                                    @Override
                                    public void onConfirmed(List<File> picked) {
                                        transfer(activity, picked, targetDir, move, done);
                                    }
                                });
                    }
                });
            }
        }, "lanjuan-transfer-check").start();
    }

    public static void transfer(final Activity activity, final List<File> sources,
                                final File targetDir, final boolean move, final Done done) {
        if (sources == null || sources.isEmpty()) {
            return;
        }
        if (targetDir == null || !targetDir.isDirectory()) {
            Ui.toast(activity, "目标目录不可用");
            return;
        }
        final String targetPath = targetDir.getAbsolutePath();
        final List<File> work = new ArrayList<>();
        int skipped = 0;
        int invalid = 0;
        for (File source : sources) {
            File parent = source.getParentFile();
            if (parent != null && parent.getAbsolutePath().equals(targetPath)) {
                skipped++;
            } else if (source.isDirectory() && isInside(targetDir, source)) {
                // 兜底：目标落在源自身内部时，复制会一边往目标里写、一边把这些新文件
                // 当成源继续复制，直到磁盘写满；移动则会让源路径自我嵌套。
                // 各页面入口已拦，这里再挡一次，免得将来新增入口漏判。
                invalid++;
            } else {
                work.add(source);
            }
        }
        if (work.isEmpty()) {
            if (invalid > 0) {
                Ui.toast(activity, "不能复制或移动到自身目录内");
            } else {
                Ui.toast(activity, move ? "所选项目已在目标目录中" : "目标目录与源目录相同");
            }
            return;
        }
        final int skippedCount = skipped;
        final int invalidCount = invalid;
        final Progress progress = new Progress(activity, move ? "正在移动" : "正在复制");
        progress.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                int succeeded = 0;
                List<String[]> moved = new ArrayList<>();
                List<File> copied = new ArrayList<>();
                List<File> resync = new ArrayList<>();
                // 事务记账：每完成一项就登记它的撤销动作，任一项失败整批逆向撤销。
                // 单选一个文件夹同样走这里——一棵树复制到一半失败，必须整棵清掉。
                Tx tx = new Tx();
                String failure = null;
                boolean cancelled = false;
                try {
                    int total = 0;
                    for (File source : work) {
                        // 统计阶段也要能取消：几万个文件的目录，光统计就要好几秒，
                        // 这期间点了取消必须立刻生效，不能等统计跑完
                        if (progress.cancelled) {
                            cancelled = true;
                            break;
                        }
                        total += countNodes(source, progress);
                        if (progress.cancelled) {
                            cancelled = true;
                            break;
                        }
                    }
                    Task task = new Task(progress, Math.max(1, total));
                    for (File source : work) {
                        if (cancelled || progress.cancelled) {
                            cancelled = true;
                            break;
                        }
                        final File dst = uniqueTarget(targetDir, source.getName());
                        if (move && source.renameTo(dst)) {
                            task.step(source.getName());
                            tx.onRollback(renameBack(dst, source));
                        } else if (copyTree(source, dst, task)) {
                            if (move) {
                                // 跨卷移动：先拷后删。撤销要把源还原回去，不能只删副本
                                deleteTree(source);
                                tx.onRollback(moveBack(dst, source));
                            } else {
                                tx.onRollback(deleteLater(dst));
                            }
                        } else {
                            // 本项复制失败可能留下半成品，先清掉再整批回滚
                            deleteTree(dst);
                            if (progress.cancelled) {
                                // 用户点的是「取消」，不是失败：别把「我主动停了」
                                // 报成「复制失败」，那会让人以为出了错
                                cancelled = true;
                                break;
                            }
                            failure = "「" + source.getName() + "」" + (move ? "移动" : "复制")
                                    + "失败";
                            break;
                        }
                        succeeded++;
                        if (move) {
                            moved.add(new String[]{source.getAbsolutePath(),
                                    dst.getAbsolutePath()});
                            if (source.exists()) {
                                resync.add(source);
                            }
                        } else {
                            copied.add(dst);
                        }
                    }
                } catch (Exception e) {
                    failure = (move ? "移动" : "复制") + "失败：" + e.getMessage();
                }
                // 失败或中途取消都整批撤销：不留「一半已搬走」的中间态
                final boolean anyStep = succeeded > 0;
                final boolean rollback = failure != null || cancelled;
                final boolean rollbackOk = rollback && tx.rollback();
                if (rollback) {
                    succeeded = 0;
                    moved.clear();
                    copied.clear();
                    resync.clear();
                }
                if (!rollback) {
                    IndexStore index = IndexStore.get(activity);
                    boolean indexChanged = false;
                    for (String[] pair : moved) {
                        index.renamePath(pair[0], pair[1]);
                        indexChanged = true;
                    }
                    for (File dst : copied) {
                        index.addSubtree(dst);
                        indexChanged = true;
                    }
                    for (File source : resync) {
                        index.removePath(source.getAbsolutePath());
                        index.addSubtree(source);
                        indexChanged = true;
                    }
                    if (indexChanged) {
                        index.persist();
                    }
                }
                final int okCount = succeeded;
                final String failReason = failure;
                final boolean wasCancelled = cancelled;
                final boolean undone = rollbackOk;
                final String verb = move ? "移动" : "复制";
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        progress.close();
                        String text;
                        if (failReason != null) {
                            text = failReason + (undone ? "，已全部回滚" : "，部分项目请手动核对");
                        } else if (wasCancelled) {
                            // 一项都没开始就取消（含统计阶段就点取消）时说「已全部回滚」，
                            // 会让人以为动过文件又变了回来——那句该留给真的回滚过的情况
                            text = anyStep ? "已取消，" + verb + "已全部回滚" : "已取消，没有改动任何文件";
                        } else {
                            text = "已" + verb + " " + okCount + " 项";
                        }
                        if (!wasCancelled && okCount > 0) {
                            if (skippedCount > 0) {
                                text += "，跳过 " + skippedCount + " 项（已在目标目录）";
                            }
                            if (invalidCount > 0) {
                                text += "，跳过 " + invalidCount + " 项（不能放入自身目录）";
                            }
                        }
                        Ui.toast(activity, text);
                        if (okCount > 0 && done != null) {
                            done.onDone();
                        }
                    }
                });
            }
        }, "lanjuan-transfer").start();
    }

    /** 撤销「同卷移动」：把已搬走的搬回原路径 */
    private static Runnable renameBack(final File dst, final File source) {
        return new Runnable() {
            @Override
            public void run() {
                //noinspection ResultOfMethodCallIgnored
                dst.renameTo(source);
            }
        };
    }

    /**
     * 撤销「跨卷移动」：源已被删（<b>可能只删了一半</b>），先清残骸再拷回，成功后才删副本。
     *
     * <p>旧写法是 {@code if (!source.exists()) 拷回}：源被删掉一部分时 {@code exists()} 为真、
     * 拷回被跳过，紧接着删掉完整副本——用户只剩半截源。判断「源是否完整」不可靠，
     * 唯一可靠的做法是无条件重建（见 {@link MoveRestore}）。
     */
    private static Runnable moveBack(final File dst, final File source) {
        return new Runnable() {
            @Override
            public void run() {
                if (!MoveRestore.restore(dst, source)) {
                    // 恢复不成必须让这笔算作回滚失败：上层据此提示「部分项目请手动核对」。
                    // 此时副本被刻意留在目标目录里，数据没有丢，用户能自己搬回来。
                    throw new IllegalStateException("跨卷移动回滚失败：" + source.getAbsolutePath());
                }
            }
        };
    }

    /** 撤销「复制」：删掉本批产生的副本（含半成品） */
    private static Runnable deleteLater(final File dst) {
        return new Runnable() {
            @Override
            public void run() {
                deleteTree(dst);
            }
        };
    }

    /**
     * 统计一棵树的节点数，用于进度条总量。
     * 递归内部也要查取消：单个目录几万个文件，光统计就要好几秒，
     * 只在最外层循环查的话，用户点了取消还得等这棵统计完才停。
     */
    private static int countNodes(File file, Progress progress) {
        if (progress != null && progress.cancelled) {
            return 0;
        }
        if (!file.isDirectory()) {
            return 1;
        }
        int count = 1;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                if (progress != null && progress.cancelled) {
                    return count;
                }
                count += countNodes(child, progress);
            }
        }
        return count;
    }

    private static boolean copyTree(File source, File target, Task task) {
        if (task.cancelled()) {
            return false;
        }
        if (source.isDirectory()) {
            if (!target.exists() && !target.mkdirs()) {
                return false;
            }
            File[] children = source.listFiles();
            if (children != null) {
                for (File child : children) {
                    if (!copyTree(child, new File(target, child.getName()), task)) {
                        return false;
                    }
                }
            }
            target.setLastModified(source.lastModified());
            task.step(source.getName());
            return true;
        }
        if (!copyFile(source, target, task)) {
            return false;
        }
        task.step(source.getName());
        return true;
    }

    private static boolean copyFile(File source, File target, Task task) {
        FileInputStream in = null;
        FileOutputStream out = null;
        boolean success = false;
        try {
            in = new FileInputStream(source);
            out = new FileOutputStream(target);
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                if (task.cancelled()) {
                    return false;
                }
                out.write(buffer, 0, read);
            }
            out.flush();
            target.setLastModified(source.lastModified());
            success = true;
            return true;
        } catch (IOException e) {
            return false;
        } finally {
            closeQuietly(in);
            closeQuietly(out);
            if (!success) {
                target.delete();
            }
        }
    }

    private static File uniqueTarget(File dir, String name) {
        File target = new File(dir, name);
        if (!target.exists()) {
            return target;
        }
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        for (int i = 1; i < 10000; i++) {
            File candidate = new File(dir, base + " (" + i + ")" + ext);
            if (!candidate.exists()) {
                return candidate;
            }
        }
        return new File(dir, base + " (" + System.currentTimeMillis() + ")" + ext);
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static void closeQuietly(Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (IOException ignored) {
            }
        }
    }

    // ---------------- 进度 ----------------

    private static final class Task {
        private final Progress progress;
        private final int total;
        private int done;
        private long lastUpdate;

        Task(Progress progress, int total) {
            this.progress = progress;
            this.total = total;
        }

        boolean cancelled() {
            return progress != null && progress.cancelled;
        }

        void step(String name) {
            done++;
            if (progress == null) {
                return;
            }
            long now = System.currentTimeMillis();
            if (now - lastUpdate > 90 || done >= total) {
                lastUpdate = now;
                progress.update(name, done, total);
            }
        }
    }

    private static final class Progress {
        private final Activity activity;
        private final Dialog dialog;
        private final ProgressBar bar;
        private final TextView label;
        volatile boolean cancelled = false;

        Progress(Activity activity, String title) {
            this.activity = activity;
            int pad = Ui.dp(activity, 20);
            LinearLayout box = new LinearLayout(activity);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(pad, Ui.dp(activity, 10), pad, Ui.dp(activity, 6));

            label = new TextView(activity);
            label.setTextSize(13);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            label.setTextColor(activity.getResources().getColor(R.color.ink2));
            label.setText("正在统计…");
            box.addView(label, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            bar = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(1000);
            bar.setProgressTintList(ColorStateList.valueOf(
                    activity.getResources().getColor(R.color.jade)));
            LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 6));
            barParams.topMargin = Ui.dp(activity, 14);
            box.addView(bar, barParams);

            // 宣纸卡片：标题 + 分隔线 + 正文（进度）+ 分隔线 + 取消，与全站弹窗同一套语言
            LinearLayout column = new LinearLayout(activity);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setBackgroundResource(R.drawable.bg_dialog);
            column.setClipToOutline(true);

            TextView heading = new TextView(activity);
            heading.setText(title);
            heading.setTextSize(15);
            heading.setTextColor(activity.getResources().getColor(R.color.ink));
            heading.setTypeface(Typeface.create("serif", Typeface.NORMAL));
            heading.setGravity(Gravity.CENTER);      // 主标题一律居中，与 Dialogs 的弹窗同语言
            heading.setSingleLine(true);
            // 上下留白相等（原 18/13 不等会让文字偏上），与 Dialogs 的弹窗标题同尺度
            heading.setPadding(Ui.dp(activity, 22), Ui.dp(activity, 16),
                    Ui.dp(activity, 22), Ui.dp(activity, 16));
            column.addView(heading, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            View lineTop = new View(activity);
            lineTop.setBackgroundColor(activity.getResources().getColor(R.color.lineSoft));
            column.addView(lineTop, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 1)));
            column.addView(box, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            View lineBottom = new View(activity);
            lineBottom.setBackgroundColor(activity.getResources().getColor(R.color.lineSoft));
            column.addView(lineBottom, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 1)));

            TextView cancel = new TextView(activity);
            cancel.setText("取消");
            cancel.setTextSize(14);
            cancel.setTextColor(activity.getResources().getColor(R.color.vermilion));
            cancel.setGravity(Gravity.CENTER);
            cancel.setSingleLine(true);
            Dialogs.pressable(cancel, activity);
            cancel.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    cancelled = true;
                    dialog.dismiss();
                }
            });
            column.addView(cancel, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 47)));

            dialog = new Dialog(activity);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            dialog.setCancelable(false);
            dialog.setCanceledOnTouchOutside(false);
            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
                window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                WindowManager.LayoutParams attrs = window.getAttributes();
                attrs.dimAmount = 0.45f;
                window.setAttributes(attrs);
            }
            dialog.setContentView(column, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        void show() {
            // 与 Dialogs.show 同一道闸：Activity 已在收尾时再 show 会抛 BadTokenException
            if (activity.isFinishing()
                    || (android.os.Build.VERSION.SDK_INT >= 17 && activity.isDestroyed())) {
                return;
            }
            try {
                dialog.show();
            } catch (Exception ignored) {
            }
        }

        void update(final String name, final int done, final int total) {
            activity.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    if (!dialog.isShowing()) {
                        return;
                    }
                    label.setText(name);
                    bar.setProgress((int) (done * 1000L / Math.max(1, total)));
                }
            });
        }

        void close() {
            try {
                if (dialog.isShowing()) {
                    dialog.dismiss();
                }
            } catch (Exception ignored) {
            }
        }
    }
}
