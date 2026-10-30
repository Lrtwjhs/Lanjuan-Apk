package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.Process;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.FolderSize;
import com.lrtwjhs.lanjuan.core.TypeRegistry;
import com.lrtwjhs.lanjuan.util.Format;

import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 文件信息弹窗（结构化字段表版式 · 方案 B+）。
 *
 * 头部小签 = 类型摘要；字段分「基本 / 位置 / 扩展」三组：
 *   基本：类型、大小（文件夹为整棵子树总量，异步算出）、修改时间、读写权限
 *   位置：所在目录、完整路径
 *   扩展（后台异步，仅文件）：图片分辨率、音视频时长与分辨率、安装包信息、MD5
 *
 * 文件夹体积不在列表里算——那要逐层递归整棵树，几千个目录逐个扫会把翻页拖垮；
 * 只有用户主动点开此弹窗时才算，且分两段：先带预算在 UI 线程当场算（普通目录几毫秒，
 * 数字随弹窗一起出现），预算用尽的超大目录才转后台，弹窗关掉即中止。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class FileInfo {

    private static final long MD5_LIMIT = 512L * 1024 * 1024;

    /** 文件夹体积未算出前的占位文案 */
    private static final String SIZE_PENDING = "计算中…";

    /**
     * 第一段（UI 线程当场算）的预算：10ms 比一帧（16.7ms）还短，
     * 普通文件夹在这之内就扫完，弹窗第一帧已带数字，用户看不到「计算中」。
     */
    private static final long SIZE_SYNC_BUDGET_MS = 10;

    private FileInfo() {
    }

    public static void show(Activity activity, FileEntry entry) {
        show(activity, new File(entry.path));
    }

    public static void show(final Activity activity, final File file) {
        final Dialogs.InfoCard card = Dialogs.infoCard(activity, file.getName(), subtitle(file));
        // 基本组 + 位置组在 UI 线程同步填好；文件夹的体积行返回值视图，留给后台回填
        final TextView dirSize = fillBase(card, file);
        if (dirSize != null) {
            // 文件夹没有扩展组：只剩体积这一项
            fillFolderSize(activity, card, file, dirSize);
            return;
        }
        // 扩展组后台算、回 UI 线程追加
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<Row> extra = computeExtra(activity, file);
                if (extra.isEmpty()) {
                    return;
                }
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        card.startGroup();
                        for (Row row : extra) {
                            card.addRow(row.label, row.value, row.mono);
                        }
                    }
                });
            }
        }, "lanjuan-file-info").start();
    }

    /** 头部小签：文件夹 = 「文件夹 · N 项」；文件 = 「类型（EXT） · 大小」 */
    private static String subtitle(File file) {
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            int n = children == null ? 0 : children.length;
            return "文件夹 · " + n + " 项";
        }
        String ext = TypeRegistry.extensionOf(file.getName());
        FileKind kind = TypeRegistry.kindOfExtension(ext);
        StringBuilder sb = new StringBuilder(kind.label);
        if (!ext.isEmpty()) {
            sb.append("（").append(ext.toUpperCase(Locale.US)).append("）");
        }
        sb.append(" · ").append(Format.size(file.length()));
        return sb.toString();
    }

    /** 基本组 + 位置组；文件夹的「大小」先占位，返回该行值视图供后台回填（文件返回 null） */
    private static TextView fillBase(Dialogs.InfoCard card, File file) {
        TextView dirSize = null;
        // 基本组
        if (file.isDirectory()) {
            File[] children = file.listFiles();
            int n = children == null ? 0 : children.length;
            card.addRow("类型", "文件夹（" + n + " 项）", false);
            dirSize = card.addRow("大小", SIZE_PENDING, false);
        } else {
            String ext = TypeRegistry.extensionOf(file.getName());
            FileKind kind = TypeRegistry.kindOfExtension(ext);
            String type = kind.label;
            if (!ext.isEmpty()) {
                type += "（" + ext.toUpperCase(Locale.US) + "）";
            }
            card.addRow("类型", type, false);
            card.addRow("大小", Format.size(file.length()), false);
        }
        card.addRow("修改时间", Format.fullTime(file.lastModified()), false);
        card.addRow("读写权限", (file.canRead() ? "可读" : "不可读") + " · "
                + (file.canWrite() ? "可写" : "只读"), false);

        // 位置组
        card.startGroup();
        File parent = file.getParentFile();
        card.addRow("所在目录", parent == null ? "/" : parent.getAbsolutePath(), false);
        card.addRow("完整路径", file.getAbsolutePath(), false);
        return dirSize;
    }

    /**
     * 文件夹体积，两段式。
     *
     * <p>第一段在 UI 线程带 {@link #SIZE_SYNC_BUDGET_MS} 预算当场算：普通文件夹（几十到
     * 几千项）几毫秒就完，数字和弹窗同一帧出现，用户看到的就是「打开即有」。
     * 预算用尽说明是几万文件的大目录（整块存储根目录、Android/data 之类），
     * 这时才落到第二段：先占位「计算中…」，后台低优先级线程接着算，算完回填，
     * 免得为了一个数字把弹窗按在原地等上几秒。
     */
    private static void fillFolderSize(final Activity activity, final Dialogs.InfoCard card,
                                       final File folder, final TextView sizeView) {
        FolderSize.Result quick = FolderSize.measure(folder,
                FolderSize.deadline(SIZE_SYNC_BUDGET_MS));
        if (!quick.cancelled) {
            sizeView.setText(quick.readable ? Format.size(quick.bytes) : "无法读取");
            return;
        }
        new Thread(new Runnable() {
            @Override
            public void run() {
                // 后台优先级：扫描大目录时把 CPU / IO 让给界面，宁可算慢一点
                Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
                final FolderSize.Result result = FolderSize.measure(folder, new FolderSize.Probe() {
                    @Override
                    public boolean cancelled() {
                        return !card.isOpen();
                    }
                });
                if (result.cancelled || !card.isOpen()) {
                    return;
                }
                final String text = result.readable ? Format.size(result.bytes) : "无法读取";
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        sizeView.setText(text);
                    }
                });
            }
        }, "lanjuan-folder-size").start();
    }

    /** 扩展组（后台线程）：按类型算分辨率 / 时长 / 安装包信息 / MD5 */
    private static List<Row> computeExtra(Activity activity, File file) {
        List<Row> rows = new ArrayList<>();
        FileKind kind = TypeRegistry.kindOfExtension(TypeRegistry.extensionOf(file.getName()));

        if (kind == FileKind.IMAGE) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            if (options.outWidth > 0) {
                rows.add(new Row("分辨率", options.outWidth + " × " + options.outHeight, false));
            }
        }

        if (kind == FileKind.VIDEO || kind == FileKind.AUDIO) {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(file.getAbsolutePath());
                String duration = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (duration != null) {
                    rows.add(new Row("时长", durationText(Long.parseLong(duration)), false));
                }
                if (kind == FileKind.VIDEO) {
                    String width = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
                    String height = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
                    if (width != null && height != null) {
                        rows.add(new Row("分辨率", width + " × " + height, false));
                    }
                }
            } catch (Exception ignored) {
                // 无元数据时直接跳过
            } finally {
                try {
                    retriever.release();
                } catch (Exception ignored) {
                }
            }
        }

        if (kind == FileKind.APK) {
            PackageManager manager = activity.getPackageManager();
            PackageInfo info = manager.getPackageArchiveInfo(file.getAbsolutePath(), 0);
            if (info != null) {
                rows.add(new Row("包名", info.packageName, false));
                rows.add(new Row("版本", info.versionName + "（" + info.versionCode + "）", false));
            }
        }

        if (file.length() <= MD5_LIMIT) {
            String md5 = md5(file);
            if (md5 != null) {
                rows.add(new Row("MD5", md5, true));
            }
        } else {
            rows.add(new Row("MD5", "文件较大，未计算", false));
        }

        return rows;
    }

    private static String durationText(long millis) {
        long totalSeconds = Math.max(0, millis) / 1000;
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) {
            return String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds);
        }
        return String.format(Locale.US, "%02d:%02d", minutes, seconds);
    }

    private static String md5(File file) {
        FileInputStream in = null;
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            in = new FileInputStream(file);
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
            byte[] result = digest.digest();
            StringBuilder hex = new StringBuilder(result.length * 2);
            for (byte value : result) {
                hex.append(String.format(Locale.US, "%02x", value & 0xff));
            }
            return hex.toString();
        } catch (Exception e) {
            return null;
        } finally {
            closeQuietly(in);
        }
    }

    private static void closeQuietly(Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (IOException ignored) {
            }
        }
    }

    /** 扩展组的一行字段 */
    private static final class Row {
        final String label;
        final String value;
        final boolean mono;

        Row(String label, String value, boolean mono) {
            this.label = label;
            this.value = value;
            this.mono = mono;
        }
    }
}
