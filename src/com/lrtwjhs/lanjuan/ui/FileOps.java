package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.MoveRestore;
import com.lrtwjhs.lanjuan.core.SafeRename;
import com.lrtwjhs.lanjuan.core.Tx;
import com.lrtwjhs.lanjuan.core.TypeRegistry;
import com.lrtwjhs.lanjuan.data.AccessLogStore;
import com.lrtwjhs.lanjuan.data.IndexStore;
import com.lrtwjhs.lanjuan.data.ShareProvider;
import com.lrtwjhs.lanjuan.data.StorageRoots;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 文件操作：打开、分享、重命名、删除、新建文件夹、复制与移动。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class FileOps {

    public interface Done {
        void onDone();
    }

    /** 新建与重命名时可输名称的字数上限，与输入框过滤保持一致 */
    static final int NAME_MAX = 30;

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
        if (file == null || !file.exists()) {
            // 搜索结果来自索引快照（最长 6 小时），文件可能已被外部删掉或搬走。
            // 不先看存在性就会一路走到 startActivity，用户收到的是「没有可打开此程序的程序」，
            // 真实原因（文件没了）完全看不出来。
            Ui.toast(activity, "文件已不存在，可能已被移动或删除");
            return;
        }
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
        Dialogs.inputWithSuffix(activity, "重命名", "原名 " + entry.name,
                entry.directory ? R.drawable.ic_folder : R.drawable.ic_file_blank,
                initial, "输入新名称",
                shown == null ? "1–30 个字符" : "1–30 个字符，扩展名保持不变",
                shown, NAME_MAX,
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
                    // 撞上文件或文件夹说法不同；重命名这里不会出现「同后缀」这种细分（见 nameTakenTip）
                    Ui.toast(activity, nameTakenTip(target));
                    return false;
                }
                new Thread(new Runnable() {
                    @Override
                    public void run() {
                        final String why = renameNow(source, target, caseOnly);
                        final boolean ok = why == null;
                        if (ok) {
                            IndexStore index = IndexStore.get(activity);
                            index.renamePath(entry.path, target.getAbsolutePath());
                            index.persist();
                        }
                        // 目标在落地那一刻被占：按重名说话（复用现成的重名文案），
                        // 别笼统报「无写入权限」——那是完全不同的一件事
                        final String failTip = why != null
                                && why.startsWith(com.lrtwjhs.lanjuan.core.SafeRename.REASON_OCCUPIED)
                                ? nameTakenTip(target)
                                : "重命名失败，可能无写入权限";
                        activity.runOnUiThread(new Runnable() {
                            @Override
                            public void run() {
                                if (ok) {
                                    Ui.toast(activity, "已重命名为「" + target.getName() + "」");
                                    if (done != null) {
                                        done.onDone();
                                    }
                                } else {
                                    Ui.toast(activity, failTip);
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
     * 重名时的提示语：只按「撞上的是文件夹还是文件」分开说，别说错类型。
     *
     * <p>同一目录下文件与文件夹共用一个命名空间，系统层面不允许任何同名项，
     * 所以判重一律拦全部同名项（不能只拦同类，否则落到 mkdir/rename 才失败，
     * 用户只会看到「操作失败」）。但提示要说清撞上的是哪一类：
     * 文件夹重命名撞上同名文件时说「已存在该名字的文件夹」会误导人。</p>
     *
     * <p>文案只有两句，重命名、落地撞名、新建文件、新建文件夹、选目录新建一律共用。
     * 重命名曾单独说「已存在该名字的<b>同类型</b>文件」，但那三个字恒真且无用：
     * 撞上的东西必然带着目标这个完整名字，后缀也必然一致，用户拿不到任何判断信息，
     * 只是让同一件事有了两套说法。2026-10-31 定案收敛成两句。</p>
     *
     * @param target 已经存在的那个同名项，用它区分文件夹与文件
     */
    static String nameTakenTip(File target) {
        return target.isDirectory()
                ? "已存在该名字的文件夹，请重新命名！"
                : "已存在该名字的文件，请重新命名！";
    }

    /**
     * 落地改名。
     *
     * @return {@code null} 表示已改成；否则是失败原因，供界面分清「重名」与「无权限」
     */
    private static String renameNow(File source, File target, boolean caseOnly) {
        if (!caseOnly) {
            // 重名是在输入框里那一刻判的，真正落地可能已隔了几十秒（用户慢慢打字、接了个电话）。
            // 这期间相机、同步工具、另一个应用都可能落地同名文件，而 POSIX 的 rename 会
            // 静默覆盖目标——用户只会发现自己刚拍的照片不见了。交给 SafeRename 把闸门架在
            // rename 前一刻，被占就拒绝。
            return SafeRename.back(source, target);
        }
        File temp = new File(source.getParentFile(),
                ".lanjuan-rename-" + System.currentTimeMillis());
        if (!source.renameTo(temp)) {
            return "改名失败：" + source.getAbsolutePath();
        }
        if (temp.renameTo(target)) {
            return null;
        }
        // 改回原名也过同一道闸：失败要留痕，别让「.lanjuan-rename-*」悄悄留在用户目录里
        String why = SafeRename.back(temp, source);
        if (why != null) {
            android.util.Log.w("LanjuanRename", "rename rollback failed: " + why);
        }
        return "改名失败：" + source.getAbsolutePath();
    }

    // ---------------- 新建文件夹 ----------------

    /**
     * 新文件夹的默认名：从「新建文件夹」起找第一个空位，序号从 2 起。
     *
     * <p>后缀格式沿用 {@link #uniqueTarget} 的 {@code base + " (" + i + ")"}（半角括号带空格），
     * 与「复制时自动改名」的产物长得一样，用户不会看到两套编号风格。
     * 文件页与选目录弹窗（{@code DirPicker}）共用这一套，两个入口的默认名才一致。
     */
    public static String nextFolderName(File dir) {
        String base = "新建文件夹";
        if (dir == null) {
            return base;
        }
        if (!new File(dir, base).exists()) {
            return base;
        }
        for (int i = 2; i < 10000; i++) {
            String candidate = base + " (" + i + ")";
            if (!new File(dir, candidate).exists()) {
                return candidate;
            }
        }
        return base + " (" + System.currentTimeMillis() + ")";
    }

    /**
     * 输入弹窗副标题里的位置：卷名 + 相对路径，段与段之间用「›」。
     * 交代「建在哪里」，也是副标题倒金字塔换行的唯一素材。
     */
    static String locationOf(Activity activity, File dir) {
        return "创建于 " + volumePath(activity, dir);
    }

    static String atLocation(Activity activity, File dir) {
        return "在 " + volumePath(activity, dir);
    }

    /** 卷名与逐级目录，如「内部存储 › baidu」；不在已知卷时退回最后一级目录名 */
    private static String volumePath(Activity activity, File dir) {
        if (dir == null) {
            return "当前目录";
        }
        String path = dir.getAbsolutePath();
        for (StorageRoots.Root root : StorageRoots.list(activity)) {
            String base = root.dir.getAbsolutePath();
            if (path.equals(base)) {
                return root.label;
            }
            if (path.startsWith(base + File.separator)) {
                StringBuilder text = new StringBuilder(root.label);
                for (String seg : path.substring(base.length() + 1).split(File.separator)) {
                    if (!seg.isEmpty()) {
                        text.append(" › ").append(seg);
                    }
                }
                return text.toString();
            }
        }
        return dir.getName().isEmpty() ? "当前目录" : dir.getName();
    }

    public static void newFolder(final Activity activity, final File parent, final Done done) {
        // 预填按空位递增的名字：撞名时用户只需点确定，不用自己数到几了
        Dialogs.input(activity, "新建文件夹", locationOf(activity, parent),
                R.drawable.ic_folder, nextFolderName(parent), "文件夹名称",
                "同名文件夹会自动追加序号", NAME_MAX,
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
                            Ui.toast(activity, nameTakenTip(target));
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
        Dialogs.inputWithType(activity, "新建文件", locationOf(activity, parent),
                R.drawable.ic_file_blank, "", "文件名称",
                "点 .TXT 切换类型 · 名称最多 30 字",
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
                            Ui.toast(activity, nameTakenTip(target));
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

    /** 递归删除，返回实际删除的条目数（与 {@link com.lrtwjhs.lanjuan.core.TreeCopy} 同一实现） */
    public static int deleteTree(File file) {
        return com.lrtwjhs.lanjuan.core.TreeCopy.deleteTree(file);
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
        // 先剔掉「被同批祖先覆盖」的子项：父目录先搬走/拷走之后，子项的源路径就没了，
        // 再处理它必然失败并把整批拖回滚（移动时表现为「移不动」，复制时是多一份冗余副本）
        for (File source : com.lrtwjhs.lanjuan.core.TransferPlan.dropNested(sources)) {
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
        final TransferProgress progress =
                new TransferProgress(activity, move ? "正在移动" : "正在复制", true);
        progress.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                int succeeded = 0;
                List<String[]> moved = new ArrayList<>();
                List<File> copied = new ArrayList<>();
                // 事务记账：每完成一项就登记它的撤销动作，任一项失败整批逆向撤销。
                // 单选一个文件夹同样走这里——一棵树复制到一半失败，必须整棵清掉。
                Tx tx = new Tx();
                String failure = null;
                boolean cancelled = false;
                // 是否真的往目标写过东西：整棵复制到一半被取消时，顶层这一项没完成
                // （succeeded 仍是 0），但目标里已经有半棵树了，撤销时被删掉。
                // 提示要按「动过没有」而不是「完成几项」来说。
                boolean touched = false;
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
                        File dst = uniqueTarget(targetDir, source.getName());
                        boolean renamed = false;
                        if (move) {
                            // 同卷移动也走安全改名：目标在「算空位」之后被外部占用时绝不覆盖，
                            // 换一个空位重试一次；仍失败则退回跨卷复制路径
                            String why = SafeRename.back(source, dst);
                            if (why == null) {
                                renamed = true;
                            } else if (why.startsWith(SafeRename.REASON_OCCUPIED)) {
                                dst = uniqueTarget(targetDir, source.getName());
                                renamed = SafeRename.back(source, dst) == null;
                            }
                        }
                        if (renamed) {
                            task.step(source.getName());
                            tx.onRollback(renameBack(dst, source));
                        } else {
                            if (dst.exists()) {
                                // FileOutputStream 会截断已存在的目标：复制/跨卷移动落地前
                                // 再确认一次空位，绝不吃掉别人刚建的同名文件
                                dst = uniqueTarget(targetDir, source.getName());
                            }
                            if (copyTree(source, dst, task)) {
                                if (move) {
                                    // 跨卷移动：先拷后删。撤销要把源还原回去，不能只删副本。
                                    // 先登记再删：下面若发现源没删净，回滚要靠它把源恢复原样
                                    tx.onRollback(moveBack(dst, source));
                                    deleteTree(source);
                                    if (source.exists()) {
                                        // 源没删净（权限 / 占用）：副本完整不等于「移动完成」。
                                        // 按失败处理整批回滚，别报「已移动 N 项」却给用户留下半棵源
                                        failure = "「" + source.getName() + "」未能从原位置移除";
                                        break;
                                    }
                                } else {
                                    tx.onRollback(deleteLater(dst));
                                }
                            } else {
                                // 本项复制失败可能留下半成品，先清掉再整批回滚。
                                // 但要先记下「它确实动过」——整棵树拷了一半才被取消时，
                                // 半棵已经在目标里了，虽未完成也算动过文件
                                final boolean partial = dst.exists();
                                deleteTree(dst);
                                if (progress.cancelled) {
                                    // 用户点的是「取消」，不是失败：别把「我主动停了」
                                    // 报成「复制失败」，那会让人以为出了错
                                    cancelled = true;
                                    touched = touched || partial;
                                    break;
                                }
                                failure = "「" + source.getName() + "」" + (move ? "移动" : "复制")
                                        + "失败";
                                break;
                            }
                        }
                        succeeded++;
                        if (move) {
                            moved.add(new String[]{source.getAbsolutePath(),
                                    dst.getAbsolutePath()});
                        } else {
                            copied.add(dst);
                        }
                    }
                } catch (Exception e) {
                    failure = (move ? "移动" : "复制") + "失败：" + e.getMessage();
                }
                // 失败或中途取消都整批撤销：不留「一半已搬走」的中间态
                final boolean anyStep = succeeded > 0 || touched;
                final boolean rollback = failure != null || cancelled;
                final boolean rollbackOk = rollback && tx.rollback();
                if (rollback) {
                    succeeded = 0;
                    moved.clear();
                    copied.clear();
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
                            // 一项都没落地时说「已全部回滚」会让人以为动过又变回来了；
                            // 反过来，整棵树拷了一半再撤销也不能说「没动过」。
                            // 按 anyStep 分开说，两种都是事实
                            text = anyStep ? "已取消，" + verb + "已全部回滚"
                                    : "已取消，未留下任何改动";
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
                // 失败必须抛：Tx 只按异常计数，renameTo 返回 false 会被当成撤销成功，
                // 界面就会报「已全部回滚」而文件其实还留在目标目录（详见 Tx 类注释）；
                // 原位置在这期间被别人占了也不能覆盖——那是别人的文件
                SafeRename.backOrThrow(dst, source);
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
                // 删完还在（权限 / 占用）说明回滚没成事，必须让这笔算作失败：
                // 否则界面报「已全部回滚」，用户却能在目标目录里看见多出来的副本
                if (dst.exists()) {
                    throw new IllegalStateException("副本清理失败：" + dst.getAbsolutePath());
                }
            }
        };
    }

    /**
     * 统计一棵树的节点数，用于进度条总量。
     * 递归内部也要查取消：单个目录几万个文件，光统计就要好几秒，
     * 只在最外层循环查的话，用户点了取消还得等这棵统计完才停。
     */
    private static int countNodes(File file, TransferProgress progress) {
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

    /**
     * 递归复制：算法统一走 {@link com.lrtwjhs.lanjuan.core.TreeCopy}，这里只把 Task 当进度回调传进去。
     *
     * <p>为什么不在这里再写一份：这段与 {@code MoveRestore} 曾经各有一份，行为悄悄分叉，
     * 而分叉点正好是「源目录读不出子项时 {@code listFiles()} 返回 null」——旧写法当空目录、
     * 返回成功，于是复制报「已复制 1 项」但目标是个空文件夹。现在两份合到 TreeCopy 一处，
     * 任何一侧的修复都同时生效。
     */
    private static boolean copyTree(File source, File target, Task task) {
        return com.lrtwjhs.lanjuan.core.TreeCopy.copy(source, target, task);
    }

    /**
     * 目标目录里的空位名：重名时按「名 (1).ext」递增。
     *
     * <p>拼接后的整名可能超过单段名上限（255 字节）：源文件名本身就有接近上限的
     * （电脑拷来、下载的），再加序号就建不出来。所以递增时先按剩余预算压名字，
     * 否则用户看到的是「复制失败」而不是「复制成 报告 (1).pdf」。
     */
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
            File candidate = new File(dir,
                    numberedName(base, ext, " (" + i + ")"));
            if (!candidate.exists()) {
                return candidate;
            }
        }
        return new File(dir, numberedName(base, ext, " (" + System.currentTimeMillis() + ")"));
    }

    /** 把序号后缀拼在扩展名之前，并把整名压进单段名上限 */
    private static String numberedName(String base, String ext, String suffix) {
        int room = com.lrtwjhs.lanjuan.core.NameLimit.MAX_BYTES
                - com.lrtwjhs.lanjuan.core.NameLimit.utf8Length(suffix + ext);
        return com.lrtwjhs.lanjuan.core.NameLimit.fit(base, room) + suffix + ext;
    }

    private static String stripExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    // ---------------- 进度 ----------------

    private static final class Task implements com.lrtwjhs.lanjuan.core.TreeCopy.Step {
        private final TransferProgress progress;
        private final int total;
        private int done;

        Task(TransferProgress progress, int total) {
            this.progress = progress;
            this.total = total;
        }

        @Override
        public boolean cancelled() {
            return progress != null && progress.cancelled;
        }

        @Override
        public void step(String name) {
            done++;
            if (progress != null) {
                // 节流放在 TransferProgress.update 里（90ms 一帧，跑满那一帧必刷）
                progress.update(name, done, total);
            }
        }
    }

}
