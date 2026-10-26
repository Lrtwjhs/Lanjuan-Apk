package com.lrtwjhs.lanjuan;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.TypeRegistry;
import com.lrtwjhs.lanjuan.data.IndexStore;
import com.lrtwjhs.lanjuan.data.StorageAccess;
import com.lrtwjhs.lanjuan.ui.Dialogs;
import com.lrtwjhs.lanjuan.ui.FilesPage;
import com.lrtwjhs.lanjuan.ui.SafPage;
import com.lrtwjhs.lanjuan.ui.SearchPage;
import com.lrtwjhs.lanjuan.ui.SettingsPage;
import com.lrtwjhs.lanjuan.ui.TypesPage;
import com.lrtwjhs.lanjuan.ui.Ui;
import com.lrtwjhs.lanjuan.util.Format;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 主界面：文件浏览、分类、搜索、设置四区共用一屏。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public class MainActivity extends Activity {

    private static final int TAB_FILES = 0;
    private static final int TAB_TYPES = 1;
    private static final int TAB_SEARCH = 2;
    private static final int TAB_SETTINGS = 3;
    private static final int REQUEST_SAF_TREE = 4201;

    private static final FileKind[] SEGMENT_ORDER = {
            FileKind.IMAGE, FileKind.VIDEO, FileKind.AUDIO, FileKind.DOCUMENT,
            FileKind.ARCHIVE, FileKind.APK, FileKind.CODE, FileKind.OTHER};

    private final int[] navItemIds = {
            R.id.navFiles, R.id.navTypes, R.id.navSearch, R.id.navSettings};
    private final int[] navIconIds = {
            R.id.navFilesIcon, R.id.navTypesIcon, R.id.navSearchIcon, R.id.navSettingsIcon};
    private final int[] navLabelIds = {
            R.id.navFilesLabel, R.id.navTypesLabel, R.id.navSearchLabel, R.id.navSettingsLabel};

    private View chipScroll;
    private View pathRow;
    private FrameLayout contentHost;
    private LinearLayout emptyView;
    private TextView emptyText;
    private TextView emptyAction;
    private LinearLayout storageBarHost;
    private TextView storageLegend;
    private TextView storageFree;

    private IndexStore store;
    private FilesPage filesPage;
    private SearchPage searchPage;
    private TypesPage typesPage;
    private SettingsPage settingsPage;
    private SafPage safPage;
    private int currentTab = TAB_FILES;
    private boolean permissionApplied = false;

    private final IndexStore.Callback indexCallback = new IndexStore.Callback() {
        @Override
        public void onReady() {
            refreshStorage();
            updateStorageSummary();
            if (searchPage != null) {
                searchPage.onIndexReady();
            }
            if (typesPage != null) {
                typesPage.onIndexReady();
            }
            if (settingsPage != null) {
                settingsPage.onIndexReady();
            }
        }

        @Override
        public void onProgress(int scanned, String currentDir) {
            storageLegend.setText(getString(R.string.scan_progress, count(scanned)));
        }
    };

    private final FilesPage.Shell shell = new FilesPage.Shell() {
        @Override
        public void showMessage(String text, String actionLabel, View.OnClickListener action) {
            if (currentTab == TAB_FILES && hasPermission()) {
                showEmpty(text, actionLabel, action);
            }
        }

        @Override
        public void clearMessage() {
            if (currentTab == TAB_FILES && hasPermission()) {
                hideEmpty();
            }
        }

        @Override
        public void toast(String text) {
            Ui.toast(MainActivity.this, text);
        }
    };

    private final SearchPage.Shell searchShell = new SearchPage.Shell() {
        @Override
        public void openFolder(String path) {
            selectTab(TAB_FILES);
            filesPage.openPath(new File(path));
        }

        @Override
        public void toast(String text) {
            Ui.toast(MainActivity.this, text);
        }
    };

    private final TypesPage.Shell typesShell = new TypesPage.Shell() {
        @Override
        public void openFolder(String path) {
            selectTab(TAB_FILES);
            filesPage.openPath(new File(path));
        }

        @Override
        public void toast(String text) {
            Ui.toast(MainActivity.this, text);
        }
    };

    private final SettingsPage.Shell settingsShell = new SettingsPage.Shell() {
        @Override
        public void requestAccess() {
            requestAccess();
        }

        @Override
        public void rescan() {
            rescanIndex();
        }

        @Override
        public void openSaf() {
            safPage.show();
        }

        @Override
        public void toast(String text) {
            Ui.toast(MainActivity.this, text);
        }
    };

    private final SafPage.Shell safShell = new SafPage.Shell() {
        @Override
        public void pickTree() {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                    | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try {
                startActivityForResult(intent, REQUEST_SAF_TREE);
            } catch (Exception e) {
                Ui.toast(MainActivity.this, "系统不支持选择目录");
            }
        }

        @Override
        public void toast(String text) {
            Ui.toast(MainActivity.this, text);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        Ui.lightBars(this, getResources().getColor(R.color.paper));

        chipScroll = findViewById(R.id.chipScroll);
        pathRow = findViewById(R.id.pathRow);
        contentHost = findViewById(R.id.contentHost);
        emptyView = findViewById(R.id.emptyView);
        emptyText = findViewById(R.id.emptyText);
        emptyAction = findViewById(R.id.emptyAction);
        storageBarHost = findViewById(R.id.storageBarHost);
        storageLegend = findViewById(R.id.storageLegend);
        storageFree = findViewById(R.id.storageFree);
        storageBarHost.setClipToOutline(true);

        store = IndexStore.get(this);
        filesPage = new FilesPage(this, shell, contentHost,
                (TextView) findViewById(R.id.chipType),
                (TextView) findViewById(R.id.chipDate),
                (TextView) findViewById(R.id.chipSort),
                (TextView) findViewById(R.id.chipView),
                (LinearLayout) findViewById(R.id.crumbHost),
                findViewById(R.id.btnUp));
        searchPage = new SearchPage(this, searchShell, contentHost, store);
        typesPage = new TypesPage(this, typesShell, contentHost, store);
        settingsPage = new SettingsPage(this, settingsShell, contentHost, store);
        safPage = new SafPage(this, safShell, contentHost);
        filesPage.setShowHidden(settingsPage.isShowHidden());

        bindNav();
        bindHeader();
        bindStorageCard();
        refreshStorage();
        selectTab(TAB_FILES);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean granted = hasPermission();
        if (granted && !permissionApplied) {
            permissionApplied = true;
            filesPage.reloadRoots();
            ensureIndex();
            if (currentTab == TAB_FILES) {
                hideEmpty();
                filesPage.show();
            }
        } else if (!granted) {
            permissionApplied = false;
            if (currentTab == TAB_FILES) {
                filesPage.hide();
                showPermissionHint();
            }
        }
        refreshStorage();
        updateStorageSummary();
        if (currentTab == TAB_SETTINGS) {
            settingsPage.show();
        }
    }

    @Override
    public void onBackPressed() {
        if (safPage != null && safPage.isVisible()) {
            safPage.handleBack();
            return;
        }
        if (currentTab == TAB_FILES && filesPage.cancelSelection()) {
            return;
        }
        if (currentTab == TAB_FILES && filesPage.visible() && filesPage.canGoUp()) {
            filesPage.goUpOneLevel();
            return;
        }
        if (currentTab == TAB_TYPES && typesPage.canGoBack()) {
            typesPage.goBack();
            return;
        }
        if (currentTab != TAB_FILES) {
            selectTab(TAB_FILES);
            return;
        }
        super.onBackPressed();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == StorageAccess.REQUEST_LEGACY) {
            if (StorageAccess.granted(grantResults)) {
                permissionApplied = true;
                filesPage.reloadRoots();
                ensureIndex();
                selectTab(TAB_FILES);
            } else {
                Ui.toast(this, "未获授权，只能浏览应用自身目录");
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_SAF_TREE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                safPage.onTreePicked(data.getData());
                safPage.show();
            }
            return;
        }
    }

    // ---------------- 导航与标题区 ----------------

    private void bindNav() {
        for (int i = 0; i < navItemIds.length; i++) {
            final int tab = i;
            findViewById(navItemIds[i]).setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    selectTab(tab);
                }
            });
        }
    }

    private void bindHeader() {
        ImageButton search = findViewById(R.id.btnHeaderSearch);
        search.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selectTab(TAB_SEARCH);
            }
        });
        ImageButton more = findViewById(R.id.btnHeaderMore);
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Dialogs.choose(MainActivity.this, "更多",
                        new String[]{"新建文件夹", getString(R.string.menu_rescan),
                                getString(R.string.menu_about)},
                        -1, new Dialogs.Chooser() {
                            @Override
                            public void onChosen(int index) {
                                if (index == 0) {
                                    if (currentTab != TAB_FILES) {
                                        selectTab(TAB_FILES);
                                    }
                                    filesPage.newFolderHere();
                                } else if (index == 1) {
                                    rescanIndex();
                                } else {
                                    showAbout();
                                }
                            }
                        });
            }
        });
        findViewById(R.id.btnRefresh).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refreshStorage();
                updateStorageSummary();
                filesPage.refreshCurrent();
            }
        });
    }

    private void bindStorageCard() {
        findViewById(R.id.storageCard).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (!hasPermission()) {
                    selectTab(TAB_FILES);
                    showPermissionHint();
                    return;
                }
                if (currentTab != TAB_FILES) {
                    selectTab(TAB_FILES);
                }
                filesPage.showRootPicker();
            }
        });
    }

    private void selectTab(int tab) {
        currentTab = tab;
        if (safPage != null) {
            safPage.hide();
        }
        boolean filesTab = tab == TAB_FILES;
        chipScroll.setVisibility(filesTab ? View.VISIBLE : View.GONE);
        pathRow.setVisibility(filesTab ? View.VISIBLE : View.GONE);
        findViewById(R.id.btnUp).setVisibility(filesTab ? View.VISIBLE : View.INVISIBLE);
        findViewById(R.id.btnRefresh).setVisibility(filesTab ? View.VISIBLE : View.GONE);

        int active = getResources().getColor(R.color.jade);
        int idle = getResources().getColor(R.color.ink3);
        for (int i = 0; i < navItemIds.length; i++) {
            boolean on = i == tab;
            ImageView icon = findViewById(navIconIds[i]);
            TextView label = findViewById(navLabelIds[i]);
            Ui.tint(icon, on ? active : idle);
            label.setTextColor(on ? active : idle);
        }

        if (filesTab) {
            searchPage.hide();
            typesPage.hide();
            settingsPage.hide();
            filesPage.setShowHidden(settingsPage.isShowHidden());
            if (hasPermission()) {
                hideEmpty();
                filesPage.show();
            } else {
                filesPage.hide();
                showPermissionHint();
            }
            return;
        }

        filesPage.hide();
        if (tab == TAB_SEARCH) {
            typesPage.hide();
            settingsPage.hide();
            hideEmpty();
            searchPage.show();
            return;
        }
        searchPage.hide();
        switch (tab) {
            case TAB_TYPES:
                settingsPage.hide();
                if (hasPermission()) {
                    hideEmpty();
                    typesPage.show();
                } else {
                    typesPage.hide();
                    showPermissionHint();
                }
                break;
            case TAB_SETTINGS:
                typesPage.hide();
                hideEmpty();
                settingsPage.show();
                break;
            default:
                break;
        }
    }

    // ---------------- 权限 ----------------

    private boolean hasPermission() {
        return StorageAccess.hasAllFiles(this);
    }

    private void showPermissionHint() {
        showEmpty(getString(R.string.permission_hint), getString(R.string.permission_action),
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        requestAccess();
                    }
                });
    }

    private void requestAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                startActivity(StorageAccess.allFilesIntent(this));
            } catch (Exception e) {
                Ui.toast(this, "无法打开权限设置页，请在系统设置中授予「所有文件访问」");
            }
        } else {
            StorageAccess.requestLegacy(this);
        }
    }

    // ---------------- 索引 ----------------

    private void ensureIndex() {
        if (!hasPermission()) {
            return;
        }
        store.ensureReady(this, indexCallback);
    }

    private void rescanIndex() {
        if (!hasPermission()) {
            Ui.toast(this, getString(R.string.scan_need_permission));
            return;
        }
        if (store.scanning()) {
            Ui.toast(this, "正在编目…");
            return;
        }
        Ui.toast(this, getString(R.string.scan_started));
        storageLegend.setText(R.string.storage_preparing);
        store.rescan(this, indexCallback);
    }

    private void showAbout() {
        String text = "版本 " + BuildInfo.APP_VER + "\n"
                + "已收录 " + count(store.size()) + " 项 · 索引 "
                + Format.size(store.sizeBytes()) + "\n\n"
                + "作者 " + BuildInfo.AUTHOR;
        Dialogs.message(this, getString(R.string.about_title), text);
    }

    // ---------------- 存储概览 ----------------

    private void showEmpty(String text, String actionLabel, View.OnClickListener action) {
        emptyView.setVisibility(View.VISIBLE);
        emptyText.setText(text);
        if (actionLabel == null || action == null) {
            emptyAction.setVisibility(View.GONE);
            emptyAction.setOnClickListener(null);
        } else {
            emptyAction.setText(actionLabel);
            emptyAction.setVisibility(View.VISIBLE);
            emptyAction.setOnClickListener(action);
        }
    }

    private void hideEmpty() {
        emptyView.setVisibility(View.GONE);
    }

    private void refreshStorage() {
        try {
            StatFs stat = new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());
            long total = stat.getBlockCountLong() * stat.getBlockSizeLong();
            long free = stat.getAvailableBlocksLong() * stat.getBlockSizeLong();
            long used = Math.max(0, total - free);
            storageFree.setText(getString(R.string.storage_free,
                    Format.size(free), Format.size(total)));
            storageBarHost.removeAllViews();
            long counted = 0;
            if (store.isReady()) {
                Map<FileKind, long[]> stats = store.statistics();
                for (FileKind kind : SEGMENT_ORDER) {
                    long[] slot = stats.get(kind);
                    if (slot == null || slot[1] <= 0) {
                        continue;
                    }
                    addBarSegment(slot[1], TypeRegistry.colorOf(kind));
                    counted += slot[1];
                }
            } else {
                addBarSegment(used, getResources().getColor(R.color.jade));
                counted = used;
            }
            addBarSegment(Math.max(0, used - counted), getResources().getColor(R.color.barRest));
            addBarSegment(Math.max(0, free), getResources().getColor(R.color.paperDeep));
        } catch (Exception e) {
            storageFree.setText(R.string.storage_calc);
        }
    }

    private void addBarSegment(long weight, int color) {
        if (weight <= 0) {
            return;
        }
        View segment = new View(this);
        segment.setBackgroundColor(color);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, weight);
        storageBarHost.addView(segment, params);
    }

    private void updateStorageSummary() {
        if (!hasPermission()) {
            storageLegend.setText(R.string.storage_no_permission);
            return;
        }
        if (!store.isReady()) {
            storageLegend.setText(R.string.storage_preparing);
            return;
        }
        int total = store.size();
        if (total == 0) {
            storageLegend.setText(R.string.storage_summary_empty);
            return;
        }
        Map<FileKind, long[]> stats = store.statistics();
        List<FileKind> ranked = new ArrayList<>();
        for (FileKind kind : SEGMENT_ORDER) {
            long[] slot = stats.get(kind);
            if (slot != null && slot[1] > 0) {
                ranked.add(kind);
            }
        }
        java.util.Collections.sort(ranked, new Comparator<FileKind>() {
            @Override
            public int compare(FileKind a, FileKind b) {
                return Long.compare(statsOf(b), statsOf(a));
            }

            private long statsOf(FileKind kind) {
                long[] slot = stats.get(kind);
                return slot == null ? 0 : slot[1];
            }
        });
        StringBuilder detail = new StringBuilder();
        int shown = Math.min(3, ranked.size());
        for (int i = 0; i < shown; i++) {
            if (i > 0) {
                detail.append(" · ");
            }
            FileKind kind = ranked.get(i);
            detail.append(kind.label).append(' ').append(Format.size(stats.get(kind)[1]));
        }
        if (detail.length() == 0) {
            storageLegend.setText(getString(R.string.storage_summary_plain, count(total)));
        } else {
            storageLegend.setText(getString(R.string.storage_summary, count(total), detail.toString()));
        }
    }

    private static String count(int value) {
        return String.format(Locale.US, "%,d", value);
    }
}
