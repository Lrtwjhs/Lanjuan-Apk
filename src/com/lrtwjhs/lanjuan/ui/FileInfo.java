package com.lrtwjhs.lanjuan.ui;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.view.ViewGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import com.lrtwjhs.lanjuan.R;
import com.lrtwjhs.lanjuan.core.FileEntry;
import com.lrtwjhs.lanjuan.core.FileKind;
import com.lrtwjhs.lanjuan.core.TypeRegistry;
import com.lrtwjhs.lanjuan.util.Format;

import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.Locale;

/**
 * 文件信息弹窗：类型、大小、时间、路径，另附 MD5、图片分辨率、音视频时长与安装包信息。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class FileInfo {

    private static final long MD5_LIMIT = 512L * 1024 * 1024;

    private FileInfo() {
    }

    public static void show(Activity activity, FileEntry entry) {
        show(activity, new File(entry.path));
    }

    public static void show(final Activity activity, final File file) {
        final TextView body = new TextView(activity);
        int pad = Ui.dp(activity, 20);
        body.setPadding(pad, Ui.dp(activity, 6), pad, 0);
        body.setTextSize(13);
        body.setTextColor(activity.getResources().getColor(R.color.ink2));
        body.setLineSpacing(Ui.dp(activity, 3), 1f);
        body.setTextIsSelectable(true);

        ScrollView scroll = new ScrollView(activity);
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        new AlertDialog.Builder(activity)
                .setTitle(file.getName())
                .setView(scroll)
                .setPositiveButton("知道了", null)
                .show();

        final String base = baseText(file);
        body.setText(base);
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String extra = extraText(activity, file);
                if (extra.isEmpty()) {
                    return;
                }
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        body.setText(base + "\n" + extra);
                    }
                });
            }
        }, "lanjuan-file-info").start();
    }

    private static String baseText(File file) {
        StringBuilder info = new StringBuilder();
        if (file.isDirectory()) {
            info.append("类型：文件夹");
            File[] children = file.listFiles();
            if (children != null) {
                info.append("（").append(children.length).append(" 项）");
            }
        } else {
            String ext = TypeRegistry.extensionOf(file.getName());
            FileKind kind = TypeRegistry.kindOfExtension(ext);
            info.append("类型：").append(kind.label);
            if (!ext.isEmpty()) {
                info.append("（").append(ext.toUpperCase(Locale.US)).append("）");
            }
            info.append("\n大小：").append(Format.size(file.length()));
        }
        info.append("\n修改时间：").append(Format.fullTime(file.lastModified()));
        File parent = file.getParentFile();
        info.append("\n所在目录：").append(parent == null ? "/" : parent.getAbsolutePath());
        info.append("\n完整路径：").append(file.getAbsolutePath());
        info.append("\n读写权限：").append(file.canRead() ? "可读" : "不可读")
                .append(" · ").append(file.canWrite() ? "可写" : "只读");
        return info.toString();
    }

    private static String extraText(Activity activity, File file) {
        if (file.isDirectory()) {
            return "";
        }
        StringBuilder extra = new StringBuilder();
        FileKind kind = TypeRegistry.kindOfExtension(TypeRegistry.extensionOf(file.getName()));

        if (kind == FileKind.IMAGE) {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getAbsolutePath(), options);
            if (options.outWidth > 0) {
                extra.append("分辨率：").append(options.outWidth).append(" × ")
                        .append(options.outHeight).append('\n');
            }
        }

        if (kind == FileKind.VIDEO || kind == FileKind.AUDIO) {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            try {
                retriever.setDataSource(file.getAbsolutePath());
                String duration = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (duration != null) {
                    extra.append("时长：").append(durationText(Long.parseLong(duration))).append('\n');
                }
                if (kind == FileKind.VIDEO) {
                    String width = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH);
                    String height = retriever.extractMetadata(
                            MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT);
                    if (width != null && height != null) {
                        extra.append("分辨率：").append(width).append(" × ")
                                .append(height).append('\n');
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
                extra.append("包名：").append(info.packageName).append('\n');
                extra.append("版本：").append(info.versionName)
                        .append("（").append(info.versionCode).append("）\n");
            }
        }

        if (file.length() <= MD5_LIMIT) {
            String md5 = md5(file);
            if (md5 != null) {
                extra.append("MD5：").append(md5).append('\n');
            }
        } else {
            extra.append("MD5：文件较大，未计算\n");
        }

        if (extra.length() > 0) {
            extra.setLength(extra.length() - 1);
        }
        return extra.toString();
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
}
