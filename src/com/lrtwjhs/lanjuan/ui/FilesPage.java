package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.View;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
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
import java.util.List;

/**
 * 文件页：目录浏览、面包屑、列表与 3/4/5 宫格、类型与日期筛选、排序、缩略图。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class FilesPage {

    public interface Shell {
        void showMessage(String text, String actionLabel, View.OnClickListener action);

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
    private static final String[] SORT_LABELS = {
            "名称升序", "名称降序", "最新优先", "最早优先", "大小降序", "大小升序", "按类型"};

    private final Activity activity;
    private final Shell shell;
    private final TextView chipType;
    private final TextView chipDate;
    private final TextView chipSort;
    private final TextView chipView;
    private final LinearLayout crumbHost;
    private final View btnUp;
    private final FrameLayout page;
    private final ListView listView;
    private final GridView gridView;
    private final FileAdapter listAdapter;
    private final FileAdapter gridAdapter;
    private final List<FileEntry> current = new ArrayList<>();

    private List<StorageRoots.Root> roots = new ArrayList<>();
    private File currentDir;
    private int viewMode = 0;
    private FileKind typeKind = null;
    private int dateMode = 0;
    private SortSpec sort = SortSpec.DEFAULT;
    private int generation = 0;
    private boolean visible = false;

    public FilesPage(Activity activity, Shell shell, FrameLayout contentHost,
                     TextView chipType, TextView chipDate, TextView chipSort, TextView chipView,
                     LinearLayout crumbHost, View btnUp) {
        this.activity = activity;
        this.shell = shell;
        this.chipType = chipType;
        this.chipDate = chipDate;
        this.chipSort = chipSort;
        this.chipView = chipView;
        this.crumbHost = crumbHost;
        this.btnUp = btnUp;

        FileAdapter.Listener open = new FileAdapter.Listener() {
            @Override
            public void onOpen(FileEntry entry) {
                openEntry(entry);
            }
        };
        listAdapter = new FileAdapter(activity, false, open);
        gridAdapter = new FileAdapter(activity, true, open);

        FileAdapter.LongPressListener longPress = new FileAdapter.LongPressListener() {
            @Override
            public void onLongPress(FileEntry entry) {
                showEntryMenu(entry);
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
        gridView.setPadding(Ui.dp(activity, 6), Ui.dp(activity, 4), Ui.dp(activity, 6),
                Ui.dp(activity, 8));
        gridView.setClipToPadding(false);
        gridView.setAdapter(gridAdapter);

        page = new FrameLayout(activity);
        page.addView(listView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        page.addView(gridView, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        page.setVisibility(View.GONE);
        contentHost.addView(page, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        bindChips();
        btnUp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goUp();
            }
        });
        updateChips();
        updateUpState();
    }

    public boolean visible() {
        return visible;
    }

    public void show() {
        visible = true;
        page.setVisibility(View.VISIBLE);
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
    }

    /** 权限变化或外部存储卷变化后调用 */
    public void reloadRoots() {
        roots = StorageRoots.list(activity);
        if (roots.isEmpty()) {
            currentDir = null;
            shell.showMessage("未能找到可访问的存储空间", null, null);
            rebuildCrumbs();
            updateUpState();
            return;
        }
        if (currentDir == null || !underAnyRoot(currentDir)) {
            currentDir = roots.get(0).dir;
        }
        rebuildCrumbs();
        updateUpState();
        refresh();
    }

    public void refreshCurrent() {
        if (currentDir == null) {
            reloadRoots();
        } else {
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
                final LocalBrowser.Result result = LocalBrowser.list(dir, new FileFilterSpec(), spec);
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
        updateUpState();
        if (visibleEntries.isEmpty()) {
            String text;
            if (!result.exists) {
                text = "此目录已不存在";
            } else if (!result.readable) {
                text = "无权读取此目录";
            } else {
                text = "此间尚无卷册";
            }
            shell.showMessage(text, null, null);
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
        currentDir = dir;
        rebuildCrumbs();
        updateUpState();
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
        if (entry.directory) {
            navigate(new File(entry.path));
            return;
        }
        FileInfo.show(activity, entry);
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

    private void showEntryMenu(final FileEntry entry) {
        final List<String> actions = new ArrayList<>();
        actions.add("打开");
        if (!entry.directory) {
            actions.add("分享");
        }
        actions.add("重命名");
        actions.add("复制到…");
        actions.add("移动到…");
        actions.add("删除");
        actions.add("详细信息");
        Dialogs.choose(activity, entry.name, actions.toArray(new String[0]), -1,
                new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        handleAction(entry, actions.get(index));
                    }
                });
    }

    private void handleAction(FileEntry entry, String action) {
        final File file = new File(entry.path);
        if (!file.exists()) {
            shell.toast("文件已不存在，正在刷新");
            refresh();
            return;
        }
        if ("打开".equals(action)) {
            if (entry.directory) {
                navigate(file);
            } else {
                FileOps.open(activity, file);
            }
        } else if ("分享".equals(action)) {
            FileOps.share(activity, file);
        } else if ("重命名".equals(action)) {
            FileOps.rename(activity, entry, new FileOps.Done() {
                @Override
                public void onDone() {
                    refresh();
                }
            });
        } else if ("复制到…".equals(action)) {
            pickTarget(file, false);
        } else if ("移动到…".equals(action)) {
            pickTarget(file, true);
        } else if ("删除".equals(action)) {
            List<File> files = new ArrayList<>();
            files.add(file);
            FileOps.delete(activity, files, new FileOps.Done() {
                @Override
                public void onDone() {
                    refresh();
                }
            });
        } else if ("详细信息".equals(action)) {
            FileInfo.show(activity, file);
        }
    }

    private void pickTarget(final File source, final boolean move) {
        File start = currentDir;
        if (start == null) {
            start = roots.isEmpty() ? null : roots.get(0).dir;
        }
        if (start == null) {
            shell.toast("尚未定位当前目录");
            return;
        }
        DirPicker.show(activity, move ? "移动到" : "复制到", start, new DirPicker.Listener() {
            @Override
            public void onPicked(File dir) {
                if (source.isDirectory() && FileOps.isInside(dir, source)) {
                    shell.toast("不能复制或移动到自身目录内");
                    return;
                }
                List<File> files = new ArrayList<>();
                files.add(source);
                FileOps.transfer(activity, files, dir, move, new FileOps.Done() {
                    @Override
                    public void onDone() {
                        refresh();
                    }
                });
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
                Dialogs.choose(activity, "排序方式", SORT_LABELS, sortIndex(), new Dialogs.Chooser() {
                    @Override
                    public void onChosen(int index) {
                        sort = sortAt(index);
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
                        viewMode = index;
                        if (viewMode > 0) {
                            gridView.setNumColumns(viewMode + 2);
                        }
                        updateChips();
                        updateContentVisibility();
                        listView.setSelection(0);
                        gridView.setSelection(0);
                    }
                });
            }
        });
    }

    private int sortIndex() {
        if (sort.field == SortSpec.Field.NAME) {
            return sort.ascending ? 0 : 1;
        }
        if (sort.field == SortSpec.Field.DATE) {
            return sort.ascending ? 3 : 2;
        }
        if (sort.field == SortSpec.Field.SIZE) {
            return sort.ascending ? 5 : 4;
        }
        return 6;
    }

    private static SortSpec sortAt(int index) {
        switch (index) {
            case 1:
                return new SortSpec(SortSpec.Field.NAME, false, true);
            case 2:
                return new SortSpec(SortSpec.Field.DATE, false, true);
            case 3:
                return new SortSpec(SortSpec.Field.DATE, true, true);
            case 4:
                return new SortSpec(SortSpec.Field.SIZE, false, true);
            case 5:
                return new SortSpec(SortSpec.Field.SIZE, true, true);
            case 6:
                return new SortSpec(SortSpec.Field.TYPE, true, true);
            default:
                return new SortSpec(SortSpec.Field.NAME, true, true);
        }
    }

    private String sortLabel() {
        return SORT_LABELS[sortIndex()];
    }

    private void updateChips() {
        chipType.setText(typeKind == null ? "全部类型" : typeKind.label);
        Ui.styleChip(chipType, typeKind != null);

        chipDate.setText(DATE_LABELS[dateMode]);
        Ui.styleChip(chipDate, dateMode > 0);

        chipSort.setText(sortLabel());
        Ui.styleChip(chipSort, sortIndex() != 0);

        chipView.setText(VIEW_LABELS[viewMode]);
        Ui.styleChip(chipView, viewMode > 0);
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

    private void updateUpState() {
        boolean canGoUp = currentDir != null && LocalBrowser.parent(currentDir, roots) != null;
        btnUp.setEnabled(canGoUp);
        btnUp.setAlpha(canGoUp ? 1f : 0.35f);
    }
}
