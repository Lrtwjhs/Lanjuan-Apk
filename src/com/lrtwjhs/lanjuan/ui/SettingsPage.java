package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.BuildInfo;
import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.data.IndexStore;
import com.lrtwjhs.lanjuan.util.Format;

import java.util.List;
import java.util.Locale;

/**
 * 设置页：权限状态、索引维护、浏览偏好、搜索历史与关于。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class SettingsPage {

    public interface Shell {
        void requestAccess();

        void rescan();

        void openSaf();

        void toast(String text);
    }

    private static final String PREFS = "lanjuan_settings";
    private static final String KEY_HIDDEN = "show_hidden";
    private static final String SEARCH_PREFS = "lanjuan_search";
    private static final String KEY_HISTORY = "history";

    private final Activity activity;
    private final Shell shell;
    private final IndexStore store;
    private final SharedPreferences prefs;
    private final FrameLayout page;
    private final LinearLayout box;
    private boolean visible = false;

    public SettingsPage(Activity activity, Shell shell, FrameLayout contentHost, IndexStore store) {
        this.activity = activity;
        this.shell = shell;
        this.store = store;
        this.prefs = activity.getSharedPreferences(PREFS, Activity.MODE_PRIVATE);

        page = new FrameLayout(activity);
        page.setBackgroundColor(color(R.color.paper));
        page.setVisibility(View.GONE);
        contentHost.addView(page, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        ScrollView scroll = new ScrollView(activity);
        box = new LinearLayout(activity);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(6), dp(18), dp(24));
        scroll.addView(box, new ScrollView.LayoutParams(
                ScrollView.LayoutParams.MATCH_PARENT, ScrollView.LayoutParams.WRAP_CONTENT));
        page.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
    }

    public boolean isShowHidden() {
        return prefs.getBoolean(KEY_HIDDEN, false);
    }

    public void show() {
        visible = true;
        boolean wasHidden = page.getVisibility() != View.VISIBLE;
        page.setVisibility(View.VISIBLE);
        if (wasHidden) {
            Ui.fadeIn(page);
        }
        rebuild();
    }

    public void hide() {
        visible = false;
        page.setVisibility(View.GONE);
    }

    public void onIndexReady() {
        if (visible) {
            rebuild();
        }
    }

    // ---------------- 内容 ----------------

    private void rebuild() {
        box.removeAllViews();

        box.addView(sectionTitle("全盘访问"));
        LinearLayout access = card();
        boolean granted = com.lrtwjhs.lanjuan.data.StorageAccess.hasAllFiles(activity);
        addInfo(access, "权限状态", granted
                ? "已获授「所有文件访问」，可检索整机文件"
                : "未获授权，仅能浏览应用自身目录", true);
        if (!granted) {
            addAction(access, "前往授权", new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    shell.requestAccess();
                }
            });
        }
        addAction(access, "SAF 目录兜底浏览", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shell.openSaf();
            }
        });
        box.addView(access);

        box.addView(sectionTitle("索引"));
        LinearLayout index = card();
        String updated = store.scannedAt() > 0
                ? Format.relativeTime(store.scannedAt(), System.currentTimeMillis())
                : "尚未建立";
        addInfo(index, "已收录", count(store.size()) + " 项 · "
                + Format.size(store.sizeBytes()), false);
        addInfo(index, "更新时间", updated, true);
        addInfo(index, "状态", store.scanning() ? "正在索引编目全盘文件…"
                : (store.isReady() ? "就绪" : "正在加载索引…"), true);
        addAction(index, "重建索引", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                shell.rescan();
            }
        });
        addAction(index, "查看索引详情", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Dialogs.message(activity, "索引", "已收录 " + count(store.size()) + " 项\n"
                        + "索引占用 " + Format.size(store.sizeBytes()) + "\n"
                        + "更新于 " + (store.scannedAt() > 0
                        ? Format.fullTime(store.scannedAt()) : "尚未建立"));
            }
        });
        box.addView(index);

        box.addView(sectionTitle("浏览"));
        LinearLayout browse = card();
        LinearLayout hiddenRow = new LinearLayout(activity);
        hiddenRow.setOrientation(LinearLayout.HORIZONTAL);
        hiddenRow.setGravity(Gravity.CENTER_VERTICAL);
        hiddenRow.setPadding(0, dp(10), 0, dp(10));
        TextView hiddenLabel = new TextView(activity);
        hiddenLabel.setText("显示隐藏文件");
        hiddenLabel.setTextSize(14);
        hiddenLabel.setTextColor(color(R.color.ink));
        hiddenRow.addView(hiddenLabel, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        final TextView hiddenState = new TextView(activity);
        hiddenState.setTextSize(12);
        hiddenState.setTextColor(color(R.color.jade));
        hiddenState.setPadding(dp(10), dp(4), dp(10), dp(4));
        hiddenState.setText(isShowHidden() ? "已开启" : "已关闭");
        Ui.styleChip(hiddenState, isShowHidden());
        hiddenRow.addView(hiddenState);
        browse.addView(hiddenRow);
        hiddenRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !isShowHidden();
                prefs.edit().putBoolean(KEY_HIDDEN, next).apply();
                hiddenState.setText(next ? "已开启" : "已关闭");
                Ui.styleChip(hiddenState, next);
            }
        });
        box.addView(browse);

        box.addView(sectionTitle("搜索"));
        LinearLayout search = card();
        addInfo(search, "搜索历史", historyCount() + " 条", true);
        addAction(search, "清空搜索历史", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int n = historyCount();
                if (n == 0) {
                    shell.toast("暂无搜索历史");
                    return;
                }
                Dialogs.confirm(activity, "清空搜索历史 " + n + " 条？",
                        "将删除全部 " + n + " 条搜索历史，<b>无法恢复</b>。",
                        "清空", new Runnable() {
                            @Override
                            public void run() {
                                activity.getSharedPreferences(SEARCH_PREFS, Activity.MODE_PRIVATE)
                                        .edit().remove(KEY_HISTORY).apply();
                                shell.toast("搜索历史已清空");
                                rebuild();
                            }
                        });
            }
        });
        box.addView(search);

        box.addView(sectionTitle("回收站"));
        LinearLayout trash = card();
        final int trashCount = Trash.count(activity);
        addInfo(trash, "回收站",
                trashCount == 0 ? "空 · 删除的文件在这里保留 30 天" : trashCount + " 项 · 保留 30 天", false);
        addAction(trash, "查看回收站", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showTrash();
            }
        });
        box.addView(trash);

        box.addView(sectionTitle("关于"));
        LinearLayout about = card();
        addInfo(about, "版本", "Version " + BuildInfo.APP_VER + " (" + BuildInfo.APP_CODE + ")", false);
        addInfo(about, "作者", BuildInfo.AUTHOR, false);
        addInfo(about, "用途", "全盘检索、分类浏览与文件管理", true);
        box.addView(about);
    }

    /** 回收站浏览：列出记录，末位「清空回收站」着朱红；选中项给恢复 / 彻底删除 */
    private void showTrash() {
        final List<Trash.Item> items = Trash.items(activity);
        if (items.isEmpty()) {
            shell.toast("回收站是空的");
            return;
        }
        String[] labels = new String[items.size() + 1];
        for (int i = 0; i < items.size(); i++) {
            Trash.Item item = items.get(i);
            String name = item.originalPath.substring(item.originalPath.lastIndexOf('/') + 1);
            labels[i] = name + " · 剩 " + item.daysLeft() + " 天";
        }
        labels[items.size()] = "清空回收站";
        Dialogs.menu(activity, "回收站", labels, null, items.size(), new Dialogs.Chooser() {
            @Override
            public void onChosen(final int index) {
                if (index == items.size()) {
                    confirmEmptyTrash(items.size());
                    return;
                }
                final Trash.Item item = items.get(index);
                String name = item.originalPath.substring(item.originalPath.lastIndexOf('/') + 1);
                Dialogs.menu(activity, name, new String[]{"恢复原位置", "彻底删除"},
                        null, 1, new Dialogs.Chooser() {
                            @Override
                            public void onChosen(int action) {
                                if (action == 0) {
                                    Trash.restore(activity, item, new Trash.Done() {
                                        @Override
                                        public void onDone() {
                                            rebuild();
                                        }
                                    });
                                } else {
                                    Trash.deleteForever(activity, item, new Trash.Done() {
                                        @Override
                                        public void onDone() {
                                            rebuild();
                                        }
                                    });
                                }
                            }
                        });
            }
        });
    }

    /** 清空回收站的二次确认：标题带数量，正文说清不可逆，朱红留给取消 */
    private void confirmEmptyTrash(final int count) {
        Dialogs.confirm(activity, "清空回收站 " + count + " 项？",
                "将彻底删除回收站里的全部文件，<b>无法恢复</b>。",
                "清空", new Runnable() {
                    @Override
                    public void run() {
                        Trash.empty(activity, new Trash.Done() {
                            @Override
                            public void onDone() {
                                shell.toast("回收站已清空");
                                rebuild();
                            }
                        });
                    }
                });
    }

    private int historyCount() {
        String raw = activity.getSharedPreferences(SEARCH_PREFS, Activity.MODE_PRIVATE)
                .getString(KEY_HISTORY, "");
        if (raw == null || raw.trim().isEmpty()) {
            return 0;
        }
        return raw.split("\n").length;
    }

    private TextView sectionTitle(String text) {
        TextView view = new TextView(activity);
        view.setText(text);
        view.setTextSize(11);
        view.setLetterSpacing(0.12f);
        view.setTextColor(color(R.color.ink3));
        view.setPadding(dp(2), dp(14), 0, dp(7));
        return view;
    }

    private LinearLayout card() {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(dp(14), dp(4), dp(14), dp(4));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(2);
        card.setLayoutParams(params);
        return card;
    }

    private void addInfo(LinearLayout card, String label, String value, boolean last) {
        if (card.getChildCount() > 0) {
            card.addView(divider());
        }
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(0, dp(9), 0, dp(9));

        TextView name = new TextView(activity);
        name.setText(label);
        name.setTextSize(11);
        name.setTextColor(color(R.color.ink3));
        row.addView(name);

        TextView text = new TextView(activity);
        text.setText(value);
        text.setTextSize(13);
        text.setTextColor(color(R.color.ink2));
        text.setPadding(0, dp(3), 0, 0);
        row.addView(text);
        card.addView(row);
    }

    private void addAction(LinearLayout card, String label, View.OnClickListener listener) {
        card.addView(divider());
        TextView action = new TextView(activity);
        action.setText(label);
        action.setTextSize(13);
        action.setTextColor(color(R.color.jade));
        action.setPadding(0, dp(11), 0, dp(11));
        action.setOnClickListener(listener);
        card.addView(action, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private View divider() {
        View line = new View(activity);
        line.setBackgroundColor(color(R.color.lineSoft));
        line.setLayoutParams(new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 1));
        return line;
    }

    private static String count(long value) {
        return String.format(Locale.US, "%,d", value);
    }

    private int dp(float value) {
        return Ui.dp(activity, value);
    }

    private int color(int id) {
        return activity.getResources().getColor(id);
    }
}
