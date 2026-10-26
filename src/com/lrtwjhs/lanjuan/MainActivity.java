package com.lrtwjhs.lanjuan;

import android.app.Activity;
import android.os.Bundle;
import android.os.Environment;
import android.os.StatFs;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.ui.Ui;
import com.lrtwjhs.lanjuan.util.Format;

/**
 * 主界面：文件浏览、分类、搜索、设置四区共用一屏。
 * 当前阶段仅搭建外壳与存储概览，后续阶段逐步填入。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public class MainActivity extends Activity {

    private static final int TAB_FILES = 0;
    private static final int TAB_TYPES = 1;
    private static final int TAB_SEARCH = 2;
    private static final int TAB_SETTINGS = 3;

    private final int[] navItemIds = {
            R.id.navFiles, R.id.navTypes, R.id.navSearch, R.id.navSettings};
    private final int[] navIconIds = {
            R.id.navFilesIcon, R.id.navTypesIcon, R.id.navSearchIcon, R.id.navSettingsIcon};
    private final int[] navLabelIds = {
            R.id.navFilesLabel, R.id.navTypesLabel, R.id.navSearchLabel, R.id.navSettingsLabel};

    private View chipScroll;
    private FrameLayout contentHost;
    private LinearLayout emptyView;
    private TextView emptyText;
    private LinearLayout storageBarHost;
    private View storageBarUsed;
    private int currentTab = TAB_FILES;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        Ui.lightBars(this, getResources().getColor(R.color.paper));

        chipScroll = findViewById(R.id.chipScroll);
        contentHost = findViewById(R.id.contentHost);
        emptyView = findViewById(R.id.emptyView);
        emptyText = findViewById(R.id.emptyText);
        storageBarHost = findViewById(R.id.storageBarHost);
        storageBarUsed = findViewById(R.id.storageBarUsed);

        bindNav();
        bindHeader();
        refreshStorage();
        selectTab(TAB_FILES);
    }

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
                Ui.toast(MainActivity.this, "更多功能随索引就绪");
            }
        });
        findViewById(R.id.btnRefresh).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                refreshStorage();
                Ui.toast(MainActivity.this, "已重新统计存储空间");
            }
        });
        findViewById(R.id.btnUp).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Ui.toast(MainActivity.this, "已在存储根目录");
            }
        });
    }

    private void selectTab(int tab) {
        currentTab = tab;
        boolean filesTab = tab == TAB_FILES;
        chipScroll.setVisibility(filesTab ? View.VISIBLE : View.GONE);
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

        emptyView.setVisibility(View.VISIBLE);
        switch (tab) {
            case TAB_TYPES:
                emptyText.setText("分类卷册整理中");
                break;
            case TAB_SEARCH:
                emptyText.setText("全盘检索铺设中");
                break;
            case TAB_SETTINGS:
                emptyText.setText("设置项筹备中");
                break;
            default:
                emptyText.setText("正在梳理此间卷册…");
                break;
        }
    }

    /** 读取内部存储的已用与可用空间，按比例绘制进度条 */
    private void refreshStorage() {
        try {
            StatFs stat = new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());
            long total = stat.getBlockCountLong() * stat.getBlockSizeLong();
            long free = stat.getAvailableBlocksLong() * stat.getBlockSizeLong();
            long used = Math.max(0, total - free);
            TextView freeView = findViewById(R.id.storageFree);
            freeView.setText(getString(R.string.storage_free, Format.size(free), Format.size(total)));
            setStorageBar(used, Math.max(1, total - used));
        } catch (Exception e) {
            TextView freeView = findViewById(R.id.storageFree);
            freeView.setText(R.string.storage_calc);
        }
    }

    private void setStorageBar(long usedWeight, long freeWeight) {
        storageBarHost.removeAllViews();
        LinearLayout.LayoutParams usedParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, usedWeight));
        storageBarUsed.setLayoutParams(usedParams);
        storageBarHost.addView(storageBarUsed);

        View spacer = new View(this);
        spacer.setBackgroundColor(getResources().getColor(R.color.paperDeep));
        LinearLayout.LayoutParams spacerParams = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, freeWeight));
        spacer.setLayoutParams(spacerParams);
        storageBarHost.addView(spacer);
    }
}
