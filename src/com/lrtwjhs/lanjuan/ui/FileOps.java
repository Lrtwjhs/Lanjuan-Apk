package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.view.ViewGroup;
import android.webkit.MimeTypeMap;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.TypeRegistry;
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

    private static final int[] NEW_FILE_ICONS = {
            R.drawable.ic_kind_doc, R.drawable.ic_kind_doc, R.drawable.ic_kind_doc,
            R.drawable.ic_kind_doc, R.drawable.ic_kind_doc, R.drawable.ic_kind_doc,
            R.drawable.ic_kind_doc, R.drawable.ic_kind_doc, R.drawable.ic_kind_doc,
            R.drawable.ic_kind_doc, R.drawable.ic_kind_doc, R.drawable.ic_kind_doc,
            R.drawable.ic_kind_doc,
            R.drawable.ic_kind_code, R.drawable.ic_kind_code, R.drawable.ic_kind_code,
            R.drawable.ic_kind_code, R.drawable.ic_kind_code, R.drawable.ic_kind_code,
            R.drawable.ic_kind_code, R.drawable.ic_kind_code, R.drawable.ic_kind_code,
            R.drawable.ic_kind_code, R.drawable.ic_kind_code,
            R.drawable.ic_kind_image, R.drawable.ic_kind_archive};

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
        Dialogs.input(activity, "重命名", initial, "输入新名称", NAME_MAX,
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
                String finalName = name;
                if (!entry.directory && !entry.ext.isEmpty()
                        && TypeRegistry.extensionOf(name).isEmpty()) {
                    finalName = name + "." + entry.ext;
                }
                if (finalName.equals(entry.name)) {
                    return true;
                }
                final File target = new File(source.getParentFile(), finalName);
                // 仅大小写不同的改名在部分文件系统上会与自身冲突，需要借用临时名中转
                final boolean caseOnly = target.getAbsolutePath()
                        .equalsIgnoreCase(source.getAbsolutePath())
                        && !target.getAbsolutePath().equals(source.getAbsolutePath());
                if (!caseOnly && target.exists()) {
                    Ui.toast(activity, "同名的文件已存在");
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
                            Ui.toast(activity, "同名文件或文件夹已存在");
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
     * 在 parent 下新建空文件：先选类型定后缀，再输名称。
     * 早先是让用户自己打「名称（含扩展名）」，实际输入时后缀漏写、写成大写、写成中文标点的
     * 都很常见，建出来的文件既不被本 App 归类、也调不起能打开它的 App，所以改由类型定后缀。
     */
    public static void newFile(final Activity activity, final File parent, final Done done) {
        Dialogs.menu(activity, "新建文件", NEW_FILE_LABELS, NEW_FILE_ICONS,
                new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        if (index < 0 || index >= NEW_FILE_EXTS.length) {
                            return;
                        }
                        promptFileName(activity, parent, NEW_FILE_EXTS[index], done);
                    }
                });
    }

    /** 第二步：只要名字，后缀由上一步选定的类型决定 */
    private static void promptFileName(final Activity activity, final File parent,
                                       final String ext, final Done done) {
        Dialogs.input(activity, "新建 " + ext.toUpperCase(Locale.US) + " 文件",
                "", "文件名称", NAME_MAX, new Dialogs.InputHandler() {
                    @Override
                    public boolean onInput(String text) {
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
                        final File target = new File(parent, name);
                        if (target.exists()) {
                            Ui.toast(activity, "同名文件或文件夹已存在");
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

    /** 删除 = 移入回收站，30 天后自动清除；彻底删除走 Trash */
    public static void delete(final Activity activity, final List<File> files, final Done done) {
        if (files == null || files.isEmpty()) {
            return;
        }
        String text;
        if (files.size() == 1) {
            File file = files.get(0);
            text = "将把「" + file.getName() + "」"
                    + (file.isDirectory() ? "及其全部内容" : "") + "移入回收站，30 天后自动清除。";
        } else {
            text = "将把选中的 " + files.size() + " 项移入回收站，30 天后自动清除。";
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
        String childPath = child.getAbsolutePath();
        String parentPath = parent.getAbsolutePath();
        return childPath.equals(parentPath) || childPath.startsWith(parentPath + "/");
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
        for (File source : sources) {
            File parent = source.getParentFile();
            if (parent != null && parent.getAbsolutePath().equals(targetPath)) {
                skipped++;
            } else {
                work.add(source);
            }
        }
        if (work.isEmpty()) {
            Ui.toast(activity, move ? "所选项目已在目标目录中" : "目标目录与源目录相同");
            return;
        }
        final int skippedCount = skipped;
        final Progress progress = new Progress(activity, move ? "正在移动" : "正在复制");
        progress.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                int succeeded = 0;
                int failed = 0;
                List<String[]> moved = new ArrayList<>();
                List<File> copied = new ArrayList<>();
                List<File> resync = new ArrayList<>();
                try {
                    int total = 0;
                    for (File source : work) {
                        total += countNodes(source);
                    }
                    Task task = new Task(progress, Math.max(1, total));
                    for (File source : work) {
                        if (progress.cancelled) {
                            break;
                        }
                        File dst = uniqueTarget(targetDir, source.getName());
                        boolean ok = false;
                        if (move && source.renameTo(dst)) {
                            task.step(source.getName());
                            ok = true;
                        } else if (copyTree(source, dst, task)) {
                            if (move) {
                                deleteTree(source);
                                if (source.exists()) {
                                    resync.add(source);
                                }
                            }
                            ok = true;
                        } else {
                            // 复制失败可能留下半成品，及时清掉
                            deleteTree(dst);
                        }
                        if (ok) {
                            succeeded++;
                            if (move) {
                                moved.add(new String[]{source.getAbsolutePath(),
                                        dst.getAbsolutePath()});
                            } else {
                                copied.add(dst);
                            }
                        } else {
                            failed++;
                        }
                    }
                } catch (Exception e) {
                    failed++;
                }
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
                final int okCount = succeeded;
                final int failCount = failed;
                final String verb = move ? "移动" : "复制";
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        progress.close();
                        String text;
                        if (progress.cancelled) {
                            text = "已取消，" + verb + "完成 " + okCount + " 项";
                        } else if (failCount > 0) {
                            text = verb + "完成 " + okCount + " 项，失败 " + failCount + " 项";
                        } else {
                            text = "已" + verb + " " + okCount + " 项";
                        }
                        if (skippedCount > 0) {
                            text += "，跳过 " + skippedCount + " 项（已在目标目录）";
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

    private static int countNodes(File file) {
        if (!file.isDirectory()) {
            return 1;
        }
        int count = 1;
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                count += countNodes(child);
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
            return progress.cancelled;
        }

        void step(String name) {
            done++;
            long now = System.currentTimeMillis();
            if (now - lastUpdate > 90 || done >= total) {
                lastUpdate = now;
                progress.update(name, done, total);
            }
        }
    }

    private static final class Progress {
        private final Activity activity;
        private final AlertDialog dialog;
        private final ProgressBar bar;
        private final TextView label;
        volatile boolean cancelled = false;

        Progress(Activity activity, String title) {
            this.activity = activity;
            int pad = Ui.dp(activity, 20);
            LinearLayout box = new LinearLayout(activity);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(pad, Ui.dp(activity, 8), pad, 0);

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
            LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(activity, 6));
            barParams.topMargin = Ui.dp(activity, 14);
            box.addView(bar, barParams);

            dialog = new AlertDialog.Builder(activity)
                    .setTitle(title)
                    .setView(box)
                    .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface d, int which) {
                            cancelled = true;
                        }
                    })
                    .setCancelable(false)
                    .create();
        }

        void show() {
            dialog.show();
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
