package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewParent;
import android.widget.AbsListView;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.FileFilterSpec;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.SortSpec;
import com.lrtwjhs.lanjuan.data.LocalBrowser;
import com.lrtwjhs.lanjuan.data.StorageRoots;
import com.lrtwjhs.lanjuan.util.Format;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 文件页：目录浏览、面包屑、列表与 3/4/5 宫格、类型与日期筛选、排序、缩略图。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class FilesPage {

    public interface Shell {
        void showMessage(String text, String actionLabel, View.OnClickListener action);

        /** 目录为空的中央引导：两枚签条（新建文件夹 / 新建文件） */
        void showEmptyChoices(String text, String aLabel, View.OnClickListener a,
                              String bLabel, View.OnClickListener b);

        void clearMessage();

        void toast(String text);
    }

    private static final long DAY = 24L * 60 * 60 * 1000;
    private static final FileKind[] TYPE_KINDS = {
            null, FileKind.IMAGE, FileKind.VIDEO, FileKind.AUDIO, FileKind.DOCUMENT,
            FileKind.ARCHIVE, FileKind.APK, FileKind.CODE, FileKind.OTHER};
    private static final String[] TYPE_LABELS = {
            "全部类型", "图片", "视频", "音频", "文档", "压缩包", "安装包", "代码", "其他"};
    private static final String[] DATE_LABELS = {"全部日期", "今天", "近 7 天", "近 30 天", "今年"};
    private static final String[] VIEW_LABELS = {"列表", "3 宫格", "4 宫格", "5 宫格"};
    private static final String[] SORT_FIELDS = {"按名称", "按修改日期", "按大小", "按类型"};

    private final Activity activity;
    private final Shell shell;
    private final TextView chipType;
    private final TextView chipDate;
    private final TextView chipSort;
    private final TextView chipView;
    private final LinearLayout crumbHost;
    private final View btnSortDir;
    private final ImageButton btnViewToggle;
    private final FrameLayout page;
    private final ListView listView;
    private final GridView gridView;
    private final FileAdapter listAdapter;
    private final FileAdapter gridAdapter;
    private final List<FileEntry> current = new ArrayList<>();
    private final Set<String> selection = new LinkedHashSet<>();
    private LinearLayout selectionBar;
    private TextView selectionCount;
    private boolean selecting = false;

    private List<StorageRoots.Root> roots = new ArrayList<>();
    private File currentDir;
    private int viewMode = 0;
    private int lastGridMode = 2;
    private FileKind typeKind = null;
    private int dateMode = 0;
    private SortSpec sort = SortSpec.DEFAULT;
    private int generation = 0;
    private boolean visible = false;
    private boolean showHidden = false;
    /** 刚切到新目录，等这一批数据落位时做一次入场过渡 */
    private boolean enterPending = false;

    public FilesPage(Activity activity, Shell shell, FrameLayout contentHost,
                     TextView chipType, TextView chipDate, TextView chipSort, TextView chipView,
                     LinearLayout crumbHost, View btnSortDir, ImageButton btnViewToggle) {
        this.activity = activity;
        this.shell = shell;
        this.chipType = chipType;
        this.chipDate = chipDate;
        this.chipSort = chipSort;
        this.chipView = chipView;
        this.crumbHost = crumbHost;
        this.btnSortDir = btnSortDir;
        this.btnViewToggle = btnViewToggle;

        FileAdapter.Listener open = new FileAdapter.Listener() {
            @Override
            public void onOpen(FileEntry entry) {
                if (selecting) {
                    toggleSelection(entry);            // 多选模式：点按即切换选中
                    return;
                }
                if (entry.directory) {
                    openPath(new File(entry.path));   // 文件夹：单击即进入
                } else {
                    showFileMenu(entry);              // 文件：单击出操作菜单（打开在菜单里）
                }
            }
        };
        listAdapter = new FileAdapter(activity, false, open);
        gridAdapter = new FileAdapter(activity, true, open);

        FileAdapter.LongPressListener longPress = new FileAdapter.LongPressListener() {
            @Override
            public void onLongPress(final FileEntry entry) {
                if (entry.directory) {
                    showFileMenu(entry);              // 文件夹：长按出操作菜单
                } else {
                    enterSelection(entry);            // 文件：长按触发多选，底部出现操作栏
                }
            }
        };
        listAdapter.setLongPressListener(longPress);
        gridAdapter.setLongPressListener(longPress);

        listView = new ListView(activity);
        listView.setBackgroundColor(activity.getResources().getColor(com.lrtwjhs.lanjuan.R.color.paper));
        listView.setDivider(new ColorDrawable(activity.getResources().getColor(
                com.lrtwjhs.lanjuan.R.color.lineSoft)));
        listView.setDividerHeight(Ui.dp(activity, 0.5f));
        listView.setPadding(0, Ui.dp(activity, 2), 0, Ui.dp(activity, 8));
        listView.setClipToPadding(false);
        listView.setAdapter(listAdapter);

        gridView = new GridView(activity);
        gridView.setBackgroundColor(activity.getResources().getColor(com.lrtwjhs.lanjuan.R.color.paper));
        gridView.setNumColumns(3);
        gridView.setHorizontalSpacing(Ui.dp(activity, 6));
        gridView.setVerticalSpacing(Ui.dp(activity, 2));
        gridView.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        gridView.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 4), Ui.dp(activity, 14),
                Ui.dp(activity, 8));
        gridView.setClipToPadding(false);
        gridView.setAdapter(gridAdapter);

        page = new FrameLayout(activity);
        page.addView(listView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        page.addView(gridView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        buildSelectionBar();
        page.setVisibility(View.GONE);
        contentHost.addView(page, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        bindChips();
        btnSortDir.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sort = sort.toggled();
                updateChips();
                refresh();
            }
        });
        btnViewToggle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleView();
            }
        });
        updateChips();
    }

    public boolean visible() {
        return visible;
    }

    public void show() {
        visible = true;
        boolean wasHidden = page.getVisibility() != View.VISIBLE;
        page.setVisibility(View.VISIBLE);
        if (wasHidden) {
            Ui.fadeIn(page);
        }
        if (currentDir == null) {
            reloadRoots();
        } else {
            refresh();
        }
        updateChips();
    }

    public void hide() {
        visible = false;
        page.setVisibility(View.GONE);
        exitSelection();
    }

    /** 权限变化或外部存储卷变化后调用 */
    public void reloadRoots() {
        roots = StorageRoots.list(activity);
        if (roots.isEmpty()) {
            currentDir = null;
            shell.showMessage("未能找到可访问的存储空间", null, null);
            rebuildCrumbs();
            return;
        }
        if (currentDir == null || !underAnyRoot(currentDir)) {
            currentDir = roots.get(0).dir;
        }
        rebuildCrumbs();
        refresh();
    }

    public void refreshCurrent() {
        if (currentDir == null) {
            reloadRoots();
        } else {
            refresh();
        }
    }

    /** 是否显示隐藏文件（设置页开关） */
    public void setShowHidden(boolean on) {
        if (showHidden == on) {
            return;
        }
        showHidden = on;
        if (visible) {
            refresh();
        }
    }

    public void showRootPicker() {
        if (roots.isEmpty()) {
            reloadRoots();
        }
        if (roots.isEmpty()) {
            shell.toast("没有可切换的存储空间");
            return;
        }
        final String[] labels = new String[roots.size()];
        int checked = 0;
        String path = currentDir == null ? "" : currentDir.getAbsolutePath();
        for (int i = 0; i < roots.size(); i++) {
            StorageRoots.Root root = roots.get(i);
            labels[i] = root.label + " · 可用 " + Format.size(StorageRoots.freeBytes(root.dir));
            String rootPath = root.dir.getAbsolutePath();
            if (!path.isEmpty() && (path.equals(rootPath) || path.startsWith(rootPath + "/"))) {
                checked = i;
            }
        }
        Dialogs.choose(activity, "存储位置", labels, checked, new Dialogs.Chooser() {
            @Override
            public void onChosen(int index) {
                navigate(roots.get(index).dir);
            }
        });
    }

    // ---------------- 目录与列表 ----------------

    private void refresh() {
        final File dir = currentDir;
        if (dir == null) {
            return;
        }
        final int gen = ++generation;
        final SortSpec spec = sort;
        new Thread(new Runnable() {
            @Override
            public void run() {
                FileFilterSpec filter = new FileFilterSpec();
                filter.showHidden = showHidden;
                final LocalBrowser.Result result = LocalBrowser.list(dir, filter, spec);
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        apply(dir, gen, result);
                    }
                });
            }
        }, "lanjuan-browse").start();
    }

    private void apply(File dir, int gen, LocalBrowser.Result result) {
        if (gen != generation || currentDir == null || !currentDir.equals(dir)) {
            return;
        }
        List<FileEntry> visibleEntries = new ArrayList<>();
        for (FileEntry entry : result.entries) {
            if (accept(entry)) {
                visibleEntries.add(entry);
            }
        }
        current.clear();
        current.addAll(visibleEntries);
        listAdapter.setEntries(current);
        gridAdapter.setEntries(current);
        updateContentVisibility();
        if (enterPending) {
            enterPending = false;
            if (!visibleEntries.isEmpty()) {
                Ui.riseIn(viewMode == 0 ? listView : gridView);
            }
        }
        if (visibleEntries.isEmpty()) {
            String text;
            if (!result.exists) {
                text = "此目录已不存在";
            } else if (!result.readable) {
                text = "无权读取此目录";
            } else {
                text = "此间尚无卷册";
            }
            if ("此间尚无卷册".equals(text)) {
                // 空目录给中央引导：新建就发生在当前目录
                shell.showEmptyChoices(text, "新建文件夹", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        newFolderHere();
                    }
                }, "新建文件", new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        newFileHere();
                    }
                });
            } else {
                shell.showMessage(text, null, null);
            }
        } else {
            shell.clearMessage();
        }
    }

    /** 浏览时文件夹始终保留，类型与日期只过滤文件 */
    private boolean accept(FileEntry entry) {
        if (entry.directory) {
            return true;
        }
        if (typeKind != null && entry.kind() != typeKind) {
            return false;
        }
        if (dateMode > 0 && entry.modified < dateFrom()) {
            return false;
        }
        return true;
    }

    private long dateFrom() {
        Calendar calendar = Calendar.getInstance();
        calendar.set(Calendar.HOUR_OF_DAY, 0);
        calendar.set(Calendar.MINUTE, 0);
        calendar.set(Calendar.SECOND, 0);
        calendar.set(Calendar.MILLISECOND, 0);
        long today = calendar.getTimeInMillis();
        switch (dateMode) {
            case 1:
                return today;
            case 2:
                return today - 6 * DAY;
            case 3:
                return today - 29 * DAY;
            case 4:
                calendar.set(Calendar.DAY_OF_YEAR, 1);
                return calendar.getTimeInMillis();
            default:
                return 0;
        }
    }

    private void updateContentVisibility() {
        boolean hasData = !current.isEmpty();
        listView.setVisibility(hasData && viewMode == 0 ? View.VISIBLE : View.GONE);
        gridView.setVisibility(hasData && viewMode > 0 ? View.VISIBLE : View.GONE);
    }

    private void navigate(File dir) {
        if (dir == null || !dir.isDirectory()) {
            shell.toast("目录不存在或不可访问");
            refresh();
            return;
        }
        exitSelection();
        currentDir = dir;
        enterPending = true;
        rebuildCrumbs();
        refresh();
        listView.setSelection(0);
        gridView.setSelection(0);
    }

    private void goUp() {
        File parent = LocalBrowser.parent(currentDir, roots);
        if (parent != null) {
            navigate(parent);
        }
    }

    public boolean canGoUp() {
        return currentDir != null && LocalBrowser.parent(currentDir, roots) != null;
    }

    public void goUpOneLevel() {
        goUp();
    }

    /** 供搜索页跳转到指定目录 */
    public void openPath(File dir) {
        if (dir == null || !dir.isDirectory()) {
            shell.toast("目录不存在或不可访问");
            return;
        }
        navigate(dir);
    }

    private void openEntry(FileEntry entry) {
        if (selecting) {
            toggleSelection(entry);
            return;
        }
        if (entry.directory) {
            navigate(new File(entry.path));
            return;
        }
        File file = new File(entry.path);
        if (!file.exists()) {
            shell.toast("文件已不存在");
            refresh();
            return;
        }
        FileOps.open(activity, file);
    }

    // ---------------- 多选 ----------------

    private static final int ACTION_OPEN = 0;
    private static final int ACTION_SHARE = 1;
    private static final int ACTION_RENAME = 2;
    private static final int ACTION_COPY = 3;
    private static final int ACTION_MOVE = 4;
    private static final int ACTION_DELETE = 5;
    private static final int ACTION_INFO = 6;
    private static final String[] ACTION_LABELS = {
            "打开", "分享", "重命名", "复制", "移动", "删除", "信息"};

    private void buildSelectionBar() {
        selectionBar = new LinearLayout(activity);
        selectionBar.setOrientation(LinearLayout.VERTICAL);
        selectionBar.setBackgroundColor(activity.getResources().getColor(
                com.lrtwjhs.lanjuan.R.color.card));
        selectionBar.setVisibility(View.GONE);

        View line = new View(activity);
        line.setBackgroundColor(activity.getResources().getColor(
                com.lrtwjhs.lanjuan.R.color.line));
        selectionBar.addView(line, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(activity, 1)));

        LinearLayout head = new LinearLayout(activity);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(android.view.Gravity.CENTER_VERTICAL);
        head.setPadding(Ui.dp(activity, 16), Ui.dp(activity, 8), Ui.dp(activity, 10), 0);

        selectionCount = new TextView(activity);
        selectionCount.setTextSize(13);
        selectionCount.setTextColor(activity.getResources().getColor(
                com.lrtwjhs.lanjuan.R.color.ink));
        head.addView(selectionCount, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView cancel = new TextView(activity);
        cancel.setText("取消");
        cancel.setTextSize(12);
        cancel.setTextColor(activity.getResources().getColor(
                com.lrtwjhs.lanjuan.R.color.jade));
        cancel.setPadding(Ui.dp(activity, 10), Ui.dp(activity, 5),
                Ui.dp(activity, 10), Ui.dp(activity, 5));
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exitSelection();
            }
        });
        head.addView(cancel);
        selectionBar.addView(head);

        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 2), Ui.dp(activity, 12),
                Ui.dp(activity, 8));
        for (int i = 0; i < ACTION_LABELS.length; i++) {
            final int action = i;
            TextView chip = new TextView(activity);
            chip.setText(ACTION_LABELS[i]);
            chip.setTextSize(12);
            chip.setSingleLine(true);
            chip.setGravity(android.view.Gravity.CENTER);
            chip.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 6),
                    Ui.dp(activity, 12), Ui.dp(activity, 6));
            Ui.styleChip(chip, false);
            if (action == ACTION_DELETE) {
                chip.setTextColor(activity.getResources().getColor(
                        com.lrtwjhs.lanjuan.R.color.vermilion));
            }
            chip.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    runSelectionAction(action);
                }
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                params.setMarginStart(Ui.dp(activity, 6));
            }
            row.addView(chip, params);
        }

        TextView selectAll = new TextView(activity);
        selectAll.setText("全选");
        selectAll.setTextSize(12);
        selectAll.setGravity(android.view.Gravity.CENTER);
        selectAll.setPadding(Ui.dp(activity, 12), Ui.dp(activity, 6),
                Ui.dp(activity, 12), Ui.dp(activity, 6));
        Ui.styleChip(selectAll, true);
        selectAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectAllEntries();
            }
        });
        LinearLayout.LayoutParams allParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        allParams.setMarginStart(Ui.dp(activity, 6));
        row.addView(selectAll, allParams);

        HorizontalScrollView scroll = new HorizontalScrollView(activity);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(row, new HorizontalScrollView.LayoutParams(
                HorizontalScrollView.LayoutParams.WRAP_CONTENT,
                HorizontalScrollView.LayoutParams.WRAP_CONTENT));
        selectionBar.addView(scroll);

        FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        barParams.gravity = android.view.Gravity.BOTTOM;
        page.addView(selectionBar, barParams);
    }

    private void enterSelection(FileEntry entry) {
        selecting = true;
        selection.clear();
        selection.add(entry.path);
        updateSelectionBar();
    }

    /** 文件/文件夹的操作菜单（与分类页、搜索页共用）；末尾「选择」可进入多选 */
    private void showFileMenu(final FileEntry entry) {
        FileMenu.show(activity, entry, new FileMenu.Host() {
            @Override
            public void onOpen(FileEntry e) {
                openEntry(e);
            }

            @Override
            public void onOpenFolder(String path) {
                openPath(new File(path));
            }

            @Override
            public void onChanged() {
                refresh();
            }
        }, "选择", new Runnable() {
            @Override
            public void run() {
                enterSelection(entry);
            }
        });
    }

    private void toggleSelection(FileEntry entry) {
        if (!selection.remove(entry.path)) {
            selection.add(entry.path);
        }
        if (selection.isEmpty()) {
            exitSelection();
            return;
        }
        updateSelectionBar();
    }

    private void selectAllEntries() {
        for (FileEntry entry : current) {
            selection.add(entry.path);
        }
        updateSelectionBar();
    }

    private void exitSelection() {
        selecting = false;
        selection.clear();
        updateSelectionBar();
    }

    /** 由返回键调用，处于多选时退选并吃掉事件 */
    public boolean cancelSelection() {
        if (!selecting) {
            return false;
        }
        exitSelection();
        return true;
    }

    private void updateSelectionBar() {
        if (selectionBar == null) {
            return;
        }
        if (selecting) {
            if (selectionBar.getVisibility() != View.VISIBLE) {
                Ui.slideUpIn(selectionBar);
            }
        } else {
            Ui.slideDownOut(selectionBar);
        }
        selectionCount.setText("已选 " + selection.size() + " 项");
        listAdapter.setSelection(selecting, selection);
        gridAdapter.setSelection(selecting, selection);
        int bottom = Ui.dp(activity, selecting ? 96 : 8);
        listView.setPadding(0, Ui.dp(activity, 2), 0, bottom);
        gridView.setPadding(Ui.dp(activity, 14), Ui.dp(activity, 4),
                Ui.dp(activity, 14), bottom);
    }

    private List<FileEntry> selectedEntries() {
        List<FileEntry> result = new ArrayList<>();
        for (FileEntry entry : current) {
            if (selection.contains(entry.path)) {
                result.add(entry);
            }
        }
        return result;
    }

    private List<File> selectedFiles() {
        List<File> files = new ArrayList<>();
        for (FileEntry entry : selectedEntries()) {
            files.add(new File(entry.path));
        }
        return files;
    }

    private void runSelectionAction(int action) {
        List<FileEntry> entries = selectedEntries();
        if (entries.isEmpty()) {
            exitSelection();
            return;
        }
        if (action == ACTION_OPEN) {
            if (entries.size() != 1) {
                shell.toast("打开仅支持单选");
                return;
            }
            FileEntry entry = entries.get(0);
            exitSelection();
            openEntry(entry);
        } else if (action == ACTION_SHARE) {
            List<File> files = new ArrayList<>();
            int dirCount = 0;
            for (FileEntry entry : entries) {
                if (entry.directory) {
                    dirCount++;
                } else {
                    files.add(new File(entry.path));
                }
            }
            if (files.isEmpty()) {
                shell.toast("文件夹无法分享");
                return;
            }
            if (dirCount > 0) {
                shell.toast("已跳过 " + dirCount + " 个文件夹");
            }
            exitSelection();
            FileOps.shareMany(activity, files);
        } else if (action == ACTION_RENAME) {
            if (entries.size() != 1) {
                shell.toast("重命名仅支持单选");
                return;
            }
            final FileEntry entry = entries.get(0);
            exitSelection();
            FileOps.rename(activity, entry, new FileOps.Done() {
                @Override
                public void onDone() {
                    refresh();
                }
            });
        } else if (action == ACTION_COPY || action == ACTION_MOVE) {
            final List<File> files = selectedFiles();
            final boolean move = action == ACTION_MOVE;
            File start = currentDir;
            if (start == null) {
                start = roots.isEmpty() ? null : roots.get(0).dir;
            }
            if (start == null) {
                shell.toast("尚未定位当前目录");
                return;
            }
            exitSelection();
            DirPicker.show(activity, move ? "移动到" : "复制到", start,
                    new DirPicker.Listener() {
                        @Override
                        public void onPicked(File dir) {
                            if (!validateTargets(files, dir)) {
                                return;
                            }
                            FileOps.transfer(activity, files, dir, move, new FileOps.Done() {
                                @Override
                                public void onDone() {
                                    refresh();
                                }
                            });
                        }
                    });
        } else if (action == ACTION_DELETE) {
            final List<File> files = selectedFiles();
            exitSelection();
            FileOps.delete(activity, files, new FileOps.Done() {
                @Override
                public void onDone() {
                    refresh();
                }
            });
        } else if (action == ACTION_INFO) {
            if (entries.size() != 1) {
                shell.toast("详细信息仅支持单选");
                return;
            }
            FileEntry entry = entries.get(0);
            exitSelection();
            FileInfo.show(activity, new File(entry.path));
        }
    }

    private boolean validateTargets(List<File> files, File targetDir) {
        for (File file : files) {
            if (file.isDirectory() && FileOps.isInside(targetDir, file)) {
                shell.toast("不能复制或移动到自身目录内");
                return false;
            }
        }
        return true;
    }

    // ---------------- 文件操作 ----------------

    /** 新建文件夹到当前目录 */
    public void newFolderHere() {
        if (currentDir == null) {
            shell.toast("尚未定位当前目录");
            return;
        }
        FileOps.newFolder(activity, currentDir, new FileOps.Done() {
            @Override
            public void onDone() {
                refresh();
            }
        });
    }

    /** 在当前目录新建空文件 */
    public void newFileHere() {
        if (currentDir == null) {
            shell.toast("尚未定位当前目录");
            return;
        }
        FileOps.newFile(activity, currentDir, new FileOps.Done() {
            @Override
            public void onDone() {
                refresh();
            }
        });
    }

    // ---------------- 芯片与对话框 ----------------

    private void bindChips() {
        chipType.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int checked = 0;
                for (int i = 1; i < TYPE_KINDS.length; i++) {
                    if (TYPE_KINDS[i] == typeKind) {
                        checked = i;
                        break;
                    }
                }
                Dialogs.choose(activity, "按类型筛选", TYPE_LABELS, checked, new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        typeKind = TYPE_KINDS[index];
                        updateChips();
                        refresh();
                    }
                });
            }
        });
        chipDate.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Dialogs.choose(activity, "按日期筛选", DATE_LABELS, dateMode, new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        dateMode = index;
                        updateChips();
                        refresh();
                    }
                });
            }
        });
        chipSort.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Dialogs.choose(activity, "排序方式", SORT_FIELDS, fieldIndex(),
                        new Dialogs.Chooser() {
                            @Override
                            public void onChosen(int index) {
                                sort = sortForField(fieldAt(index));
                                updateChips();
                                refresh();
                            }
                        });
            }
        });
        chipView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Dialogs.choose(activity, "展示方式", VIEW_LABELS, viewMode, new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        final View from = viewMode == 0 ? listView : gridView;
                        viewMode = index;
                        if (viewMode > 0) {
                            lastGridMode = viewMode;
                            gridView.setNumColumns(viewMode + 2);
                        }
                        updateChips();
                        swapMode(from);
                    }
                });
            }
        });
    }

    private static SortSpec.Field fieldAt(int index) {
        switch (index) {
            case 1:
                return SortSpec.Field.DATE;
            case 2:
                return SortSpec.Field.SIZE;
            case 3:
                return SortSpec.Field.TYPE;
            default:
                return SortSpec.Field.NAME;
        }
    }

    private int fieldIndex() {
        switch (sort.field) {
            case DATE:
                return 1;
            case SIZE:
                return 2;
            case TYPE:
                return 3;
            default:
                return 0;
        }
    }

    /** 切换排序字段时给出该字段惯用的方向：名称与类型升序，日期与大小降序 */
    private SortSpec sortForField(SortSpec.Field field) {
        if (sort.field == field) {
            return sort;
        }
        boolean ascending = field == SortSpec.Field.NAME || field == SortSpec.Field.TYPE;
        return new SortSpec(field, ascending, true);
    }

    private void toggleView() {
        final View from = viewMode == 0 ? listView : gridView;
        if (viewMode == 0) {
            viewMode = lastGridMode;
            gridView.setNumColumns(viewMode + 2);
        } else {
            lastGridMode = viewMode;
            viewMode = 0;
        }
        updateChips();
        swapMode(from);
    }

    /** 列表与宫格交替：交叉淡出接手，两套视图不再硬切 */
    private void swapMode(View from) {
        View to = viewMode == 0 ? listView : gridView;
        if (to == from || current.isEmpty()) {
            updateContentVisibility();
            return;
        }
        ((AbsListView) to).setSelection(0);
        Ui.crossFade(from, to);
    }

    private void updateChips() {
        chipType.setText(typeKind == null ? "全部类型" : typeKind.label);
        Ui.styleChip(chipType, typeKind != null);

        chipDate.setText(DATE_LABELS[dateMode]);
        Ui.styleChip(chipDate, dateMode > 0);

        // 芯片只表达「按什么排」，升降序交给路径行左侧按钮，避免两处重复表态
        chipSort.setText(SORT_FIELDS[fieldIndex()]);
        Ui.styleChip(chipSort, sort.field != SortSpec.Field.NAME);

        chipView.setText(VIEW_LABELS[viewMode]);
        Ui.styleChip(chipView, viewMode > 0);

        btnSortDir.setContentDescription(sort.ascending ? "当前升序，点按改为降序" : "当前降序，点按改为升序");
        if (btnViewToggle != null) {
            btnViewToggle.setImageResource(viewMode == 0
                    ? com.lrtwjhs.lanjuan.R.drawable.ic_grid
                    : com.lrtwjhs.lanjuan.R.drawable.ic_list);
        }
        if (btnSortDir instanceof ImageButton) {
            ((ImageButton) btnSortDir).setImageResource(sort.ascending
                    ? com.lrtwjhs.lanjuan.R.drawable.ic_sort_asc
                    : com.lrtwjhs.lanjuan.R.drawable.ic_sort_desc);
        }
    }

    // ---------------- 面包屑 ----------------

    private void rebuildCrumbs() {
        crumbHost.removeAllViews();
        if (currentDir == null) {
            return;
        }
        String path = currentDir.getAbsolutePath();
        List<String> labels = new ArrayList<>();
        List<String> paths = new ArrayList<>();
        StorageRoots.Root root = rootOf(path);
        if (root != null) {
            String rootPath = root.dir.getAbsolutePath();
            labels.add(root.label);
            paths.add(rootPath);
            String relative = path.substring(rootPath.length());
            StringBuilder acc = new StringBuilder(rootPath);
            for (String segment : relative.split("/")) {
                if (segment.isEmpty()) {
                    continue;
                }
                acc.append('/').append(segment);
                labels.add(segment);
                paths.add(acc.toString());
            }
        } else {
            labels.add("/");
            paths.add("/");
            StringBuilder acc = new StringBuilder();
            for (String segment : path.split("/")) {
                if (segment.isEmpty()) {
                    continue;
                }
                acc.append('/').append(segment);
                labels.add(segment);
                paths.add(acc.toString());
            }
        }

        for (int i = 0; i < labels.size(); i++) {
            if (i > 0) {
                TextView separator = new TextView(activity);
                separator.setText("›");
                separator.setTextSize(12);
                separator.setTextColor(activity.getResources().getColor(
                        com.lrtwjhs.lanjuan.R.color.ink3));
                separator.setPadding(Ui.dp(activity, 3), 0, Ui.dp(activity, 3), 0);
                crumbHost.addView(separator);
            }
            final boolean last = i == labels.size() - 1;
            final String target = paths.get(i);
            TextView crumb = new TextView(activity);
            crumb.setText(labels.get(i));
            crumb.setTextSize(12);
            crumb.setSingleLine(true);
            crumb.setMaxWidth(Ui.dp(activity, 160));
            crumb.setEllipsize(android.text.TextUtils.TruncateAt.START);
            crumb.setPadding(Ui.dp(activity, 4), Ui.dp(activity, 2),
                    Ui.dp(activity, 4), Ui.dp(activity, 2));
            crumb.setTextColor(activity.getResources().getColor(last
                    ? com.lrtwjhs.lanjuan.R.color.ink
                    : com.lrtwjhs.lanjuan.R.color.jade));
            if (!last) {
                crumb.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        navigate(new File(target));
                    }
                });
            }
            crumbHost.addView(crumb);
        }
        crumbHost.post(new Runnable() {
            @Override
            public void run() {
                ViewParent parent = crumbHost.getParent();
                if (parent instanceof HorizontalScrollView) {
                    ((HorizontalScrollView) parent).fullScroll(View.FOCUS_RIGHT);
                }
            }
        });
    }

    private StorageRoots.Root rootOf(String path) {
        StorageRoots.Root best = null;
        int bestLength = -1;
        for (StorageRoots.Root root : roots) {
            String rootPath = root.dir.getAbsolutePath();
            if ((path.equals(rootPath) || path.startsWith(rootPath + "/"))
                    && rootPath.length() > bestLength) {
                best = root;
                bestLength = rootPath.length();
            }
        }
        return best;
    }

    private boolean underAnyRoot(File dir) {
        return rootOf(dir.getAbsolutePath()) != null;
    }
}
