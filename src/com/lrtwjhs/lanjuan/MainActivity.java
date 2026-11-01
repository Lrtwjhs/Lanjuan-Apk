package com.lrtwjhs.lanjuan;

import android.app.Activity;
import android.animation.ValueAnimator;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.BuildInfo;
import com.lrtwjhs.lanjuan.data.AccessLogStore;
import com.lrtwjhs.lanjuan.data.RescanJobService;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.TypeRegistry;
import com.lrtwjhs.lanjuan.data.IndexStore;
import com.lrtwjhs.lanjuan.data.StorageAccess;
import com.lrtwjhs.lanjuan.ui.Dialogs;
import com.lrtwjhs.lanjuan.ui.FilesPage;
import com.lrtwjhs.lanjuan.ui.SafPage;
import com.lrtwjhs.lanjuan.ui.SearchPage;
import com.lrtwjhs.lanjuan.ui.SettingsPage;
import com.lrtwjhs.lanjuan.ui.Trash;
import com.lrtwjhs.lanjuan.ui.TrashPage;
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
    private final List<View> barSegments = new ArrayList<>();
    private float[] barWeights = new float[0];
    private ValueAnimator barAnimator;

    private IndexStore store;
    private FilesPage filesPage;
    private SearchPage searchPage;
    private TypesPage typesPage;
    private SettingsPage settingsPage;
    private SafPage safPage;
    private TrashPage trashPage;
    private int currentTab = TAB_FILES;
    private boolean permissionApplied = false;
    private boolean awaitingRescanDone = false;

    private final IndexStore.Callback indexCallback = new IndexStore.Callback() {
        @Override
        public void onReady() {
            // 只有玩家亲手点了索引编目，收尾才提示；首次装载快照不打扰
            if (awaitingRescanDone) {
                awaitingRescanDone = false;
                Ui.toast(MainActivity.this, getString(R.string.scan_done));
            }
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
        public void showEmptyChoices(String text, String aLabel, View.OnClickListener a,
                                     String bLabel, View.OnClickListener b) {
            if (currentTab == TAB_FILES && hasPermission()) {
                showEmpty(text, aLabel, a);
                setSecondEmptyAction(bLabel, b);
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
        public void openTrash() {
            trashPage.show();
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
                findViewById(R.id.btnSortDir),
                (ImageButton) findViewById(R.id.btnViewToggle));
        searchPage = new SearchPage(this, searchShell, contentHost, store);
        typesPage = new TypesPage(this, typesShell, contentHost, store);
        settingsPage = new SettingsPage(this, settingsShell, contentHost, store);
        safPage = new SafPage(this, safShell, contentHost);
        // 回收站子级页面：盖在内容区上（存储栏之下、底部导航之上），退场时刷新设置页概览
        trashPage = new TrashPage(this, contentHost, new TrashPage.Host() {
            @Override
            public void onHidden() {
                if (currentTab == TAB_SETTINGS) {
                    settingsPage.show();
                }
            }
        });
        filesPage.setShowHidden(settingsPage.isShowHidden());

        bindNav();
        bindHeader();
        bindStorageCard();
        refreshStorage();
        selectTab(TAB_FILES);
    }

    @Override
    protected void onStop() {
        // 常开记录按 30 秒节流落盘，切后台时补写最后一笔；onDestroy 不保证被调用，
        // 只挂那里会让「打开文件后立刻退出」丢记录
        AccessLogStore.get(this).flush();
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        // 摘除索引 watch 与监听线程；进程存活期的外部变化感知随进程结束自然终止
        AccessLogStore.get(this).flush();
        store.stopWatcher();
        super.onDestroy();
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
        if (granted) {
            // 回收站过期清理（60 天）：每回到前台扫一次，不只在冷启动时扫——
            // 长期不退出 App 的用户，否则永远等不到清理。
            // 清理在后台线程跑，跑完必须回头让回收站页重读：否则页面上还列着
            // 刚被自动删掉的条目，用户点一下才知道已经不在。
            Trash.purgeExpired(this, new Trash.Done() {
                @Override
                public void onDone() {
                    if (trashPage != null && trashPage.isVisible()) {
                        trashPage.reload();
                    }
                }
            });
        }
        if (granted && currentTab == TAB_FILES) {
            // 后台期间文件可能被外部增删，回前台按磁盘重列当前目录
            filesPage.refreshCurrent();
        }
        if (trashPage != null && trashPage.isVisible()) {
            // 回收站开着时回前台：过期项已被清理或外部有变动，重读记录与实体
            trashPage.reload();
        }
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
        if (trashPage != null && trashPage.handleBack()) {
            return;
        }
        if (currentTab == TAB_FILES && filesPage.cancelSelection()) {
            return;
        }
        // 搜索页多选：返回先退多选，不退页
        if (currentTab == TAB_SEARCH && searchPage.cancelSelection()) {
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

    /**
     * 按下时只让图标淡到 0.55，抬起 180ms 渐回；44dp 热区本身不留痕迹。
     *
     * <p>按下必须零延迟（先变才算「即时反馈」），恢复才用渐变——一次点击只有
     * 五六十毫秒，瞬变的淡入淡出根本抓不住，看起来就跟没反应一样。手指滑出热区
     * 立即算抬起，否则会出现「手已经离开、图标还淡着」的假按住态。</p>
     */
    private void attachIconPress(final View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View view, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        view.animate().cancel();
                        view.setAlpha(0.55f);
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        fadeBack(view);
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if (view.getAlpha() < 1f && isOutside(view, event)) {
                            fadeBack(view);
                        }
                        break;
                    default:
                        break;
                }
                return false;
            }
        });
    }

    /** 手指是否已滑出视图边界：出界后仍会继续收到 MOVE，用坐标判断更可靠 */
    private static boolean isOutside(View view, MotionEvent event) {
        return event.getX() < 0 || event.getY() < 0
                || event.getX() > view.getWidth() || event.getY() > view.getHeight();
    }

    /** 恢复：180ms 缓出，快了抓不住、慢了拖手 */
    private static void fadeBack(View view) {
        view.animate().cancel();
        view.animate().alpha(1f).setDuration(180)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    private void bindHeader() {
        ImageButton search = findViewById(R.id.btnHeaderSearch);
        // 44dp 热区不变，按下只让图标自身淡一点：外圈无痕，又不会让人怀疑没点中
        attachIconPress(search);
        search.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Dialogs.search(MainActivity.this, new Dialogs.SearchHandler() {
                    @Override
                    public void onSearch(String keyword) {
                        searchPage.searchFor(keyword);
                        selectTab(TAB_SEARCH);
                    }
                });
            }
        });
        ImageButton more = findViewById(R.id.btnHeaderMore);
        attachIconPress(more);
        more.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showAbout();
            }
        });

        // 新建：非空目录也能建，不必等目录空了才有入口
        ImageButton btnNew = findViewById(R.id.btnNew);
        btnNew.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (safPage != null && safPage.isVisible()) {
                    Ui.toast(MainActivity.this, "只读授权目录内暂不支持新建");
                    return;
                }
                if (filesPage == null) {
                    return;
                }
                Dialogs.menu(MainActivity.this, "新建",
                        new String[]{"新建文件夹", "新建文件"},
                        new int[]{R.drawable.ic_folder, R.drawable.ic_file_blank},
                        new Dialogs.Chooser() {
                            @Override
                            public void onChosen(int index) {
                                if (index == 0) {
                                    filesPage.newFolderHere();
                                } else if (index == 1) {
                                    filesPage.newFileHere();
                                }
                            }
                        });
            }
        });
    }

    /** 右上角三点：关于揽卷（版本、体积、作者、用途），不带字段名，四行同字号同行距 */
    private void showAbout() {
        String apkSize = "—";
        try {
            apkSize = Format.size(new File(getApplicationInfo().sourceDir).length());
        } catch (Exception e) {
            apkSize = "—";
        }
        // 先落版本、体积与作者，末行压用途收尾
        String text = "Version " + BuildInfo.APP_VER + " (" + BuildInfo.APP_CODE + ")\n"
                + apkSize + "\n"
                + BuildInfo.AUTHOR + "\n"
                + "全盘检索、分类浏览与文件管理";
        // 四行都是独立信息、没有字段名，行距按默认放宽一档才不会读串；
        // 12dp 又拉得太开，10dp 是四行纯文本的舒适值
        Dialogs.message(this, getString(R.string.about_title), text, 10);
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
        if ((tab == TAB_SEARCH || tab == TAB_TYPES) && !hasPermission()) {
            // 无权限时索引为空，搜索与分类只会给出空结果，先引导授权
            Ui.toast(this, "请先授予文件访问权限");
            tab = TAB_FILES;
        }
        currentTab = tab;
        // 索引会在运行中增量变化（监听热目录、后台补扫），统计行不能只在冷启动算一次，
        // 否则用户看着「已收录 38 项」而实际已经上千条，容易误判成索引坏了
        updateStorageSummary();
        if (safPage != null) {
            safPage.hide();
        }
        // 回收站是内容区上的浮层，切走标签页要一并收起
        if (trashPage != null) {
            trashPage.hide();
        }
        boolean filesTab = tab == TAB_FILES;
        chipScroll.setVisibility(filesTab ? View.VISIBLE : View.GONE);
        pathRow.setVisibility(filesTab ? View.VISIBLE : View.GONE);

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
        // 兜底校准的幂等登记：充电 + 闲置 + 3 天周期才会触发（RescanJobService）
        RescanJobService.schedule(this);
        store.ensureReady(this, indexCallback);
    }

    private void rescanIndex() {
        if (!hasPermission()) {
            Ui.toast(this, getString(R.string.scan_need_permission));
            return;
        }
        if (store.scanning()) {
            Ui.toast(this, "正在索引编目…");
            return;
        }
        Ui.toast(this, getString(R.string.scan_started));
        awaitingRescanDone = true;
        storageLegend.setText(R.string.storage_preparing);
        store.rescan(this, indexCallback);
    }

    // ---------------- 存储概览 ----------------

    private TextView emptyAction2;   // 空目录中央引导的第二枚签条，懒创建

    private void showEmpty(String text, String actionLabel, View.OnClickListener action) {
        // 先掐掉可能仍在跑的退场，否则它的收尾会把刚显示的空态又藏起来
        emptyView.animate().cancel();
        boolean wasVisible = emptyView.getVisibility() == View.VISIBLE;
        emptyView.setVisibility(View.VISIBLE);
        emptyText.setText(text);
        if (emptyAction2 != null) {
            emptyAction2.setVisibility(View.GONE);
            emptyAction2.setOnClickListener(null);
        }
        if (actionLabel == null || action == null) {
            emptyAction.setVisibility(View.GONE);
            emptyAction.setOnClickListener(null);
        } else {
            emptyAction.setText(actionLabel);
            emptyAction.setVisibility(View.VISIBLE);
            emptyAction.setOnClickListener(action);
        }
        if (!wasVisible) {
            Ui.riseIn(emptyView, 6);
        }
    }

    /** 空目录的第二枚签条：样式与 emptyAction 同源，横向并排 */
    private void setSecondEmptyAction(String label, View.OnClickListener action) {
        if (emptyAction2 == null) {
            emptyAction2 = new TextView(this);
            emptyAction2.setBackgroundResource(R.drawable.bg_chip_active);
            emptyAction2.setTextColor(getResources().getColor(R.color.jade));
            emptyAction2.setTextSize(12);
            emptyAction2.setPadding(Ui.dp(this, 12), Ui.dp(this, 7), Ui.dp(this, 12), Ui.dp(this, 7));
            emptyAction2.setMinHeight(Ui.dp(this, 30));
            emptyAction2.setGravity(android.view.Gravity.CENTER_VERTICAL);
            // 第二枚签条直接排在 emptyAction 下面，上下留 10dp——横排会把两枚胶囊挤在一起
            LinearLayout.LayoutParams chipParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            chipParams.topMargin = Ui.dp(this, 10);
            emptyView.addView(emptyAction2, chipParams);
        }
        emptyAction2.setText(label);
        emptyAction2.setVisibility(View.VISIBLE);
        emptyAction2.setOnClickListener(action);
    }

    private void hideEmpty() {
        Ui.fadeOutAndHide(emptyView);
    }

    private void refreshStorage() {
        try {
            StatFs stat = new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());
            long total = stat.getBlockCountLong() * stat.getBlockSizeLong();
            long free = stat.getAvailableBlocksLong() * stat.getBlockSizeLong();
            long used = Math.max(0, total - free);
            storageFree.setText(getString(R.string.storage_free,
                    Format.size(free), Format.size(total)));

            List<Integer> colors = new ArrayList<>();
            List<Float> weights = new ArrayList<>();
            long counted = 0;
            if (store.isReady()) {
                Map<FileKind, long[]> stats = store.statistics();
                for (FileKind kind : SEGMENT_ORDER) {
                    long[] slot = stats.get(kind);
                    if (slot == null || slot[1] <= 0) {
                        continue;
                    }
                    colors.add(TypeRegistry.colorOf(kind));
                    weights.add((float) slot[1]);
                    counted += slot[1];
                }
            } else {
                colors.add(getResources().getColor(R.color.jade));
                weights.add((float) used);
                counted = used;
            }
            long rest = Math.max(0, used - counted);
            if (rest > 0) {
                colors.add(getResources().getColor(R.color.barRest));
                weights.add((float) rest);
            }
            if (free > 0) {
                colors.add(getResources().getColor(R.color.paperDeep));
                weights.add((float) free);
            }
            applyBar(colors, weights);
        } catch (Exception e) {
            storageFree.setText(R.string.storage_calc);
        }
    }

    /**
     * 比例条只在分段构成变化时重建视图，权重变化走插值动画。
     * 这样回到前台重算存储时，条子不会从空到满闪一下。
     */
    private void applyBar(List<Integer> colors, List<Float> weights) {
        boolean structureChanged = colors.size() != barSegments.size();
        if (!structureChanged) {
            for (int i = 0; i < colors.size(); i++) {
                if (!colors.get(i).equals(barSegments.get(i).getTag())) {
                    structureChanged = true;
                    break;
                }
            }
        }
        if (structureChanged) {
            if (barAnimator != null) {
                barAnimator.cancel();
                barAnimator = null;
            }
            storageBarHost.removeAllViews();
            barSegments.clear();
            for (int i = 0; i < colors.size(); i++) {
                View segment = new View(this);
                segment.setBackgroundColor(colors.get(i));
                segment.setTag(colors.get(i));
                storageBarHost.addView(segment, new LinearLayout.LayoutParams(0,
                        LinearLayout.LayoutParams.MATCH_PARENT, 0f));
                barSegments.add(segment);
            }
            barWeights = new float[colors.size()];
        }

        final int count = weights.size();
        final float[] target = new float[count];
        for (int i = 0; i < count; i++) {
            target[i] = weights.get(i);
        }
        final float[] from = barWeights.length == count ? barWeights.clone() : new float[count];
        if (sameWeights(from, target)) {
            return;
        }
        if (barAnimator != null) {
            barAnimator.cancel();
        }
        final List<View> segments = new ArrayList<>(barSegments);
        barAnimator = ValueAnimator.ofFloat(0f, 1f);
        barAnimator.setDuration(460);
        barAnimator.setInterpolator(new DecelerateInterpolator());
        barAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                float ratio = (Float) animation.getAnimatedValue();
                for (int i = 0; i < count && i < segments.size(); i++) {
                    float weight = from[i] + (target[i] - from[i]) * ratio;
                    barWeights[i] = weight;
                    LinearLayout.LayoutParams params =
                            (LinearLayout.LayoutParams) segments.get(i).getLayoutParams();
                    params.weight = weight;
                    segments.get(i).setLayoutParams(params);
                }
            }
        });
        barAnimator.start();
    }

    private static boolean sameWeights(float[] a, float[] b) {
        if (a.length != b.length) {
            return false;
        }
        for (int i = 0; i < a.length; i++) {
            // 千分之一以内视为未变，避免索引刷新时反复起动画
            if (Math.abs(a[i] - b[i]) > Math.max(1f, b[i] * 0.001f)) {
                return false;
            }
        }
        return true;
    }

    private void updateStorageSummary() {
        if (storageLegend == null) {
            // selectTab 在视图装配完成前也可能被调用，此时还没有统计行可写
            return;
        }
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
