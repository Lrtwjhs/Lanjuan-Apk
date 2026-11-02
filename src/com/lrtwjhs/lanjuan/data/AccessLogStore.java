package com.lrtwjhs.lanjuan.data;

import android.content.Context;

import com.lrtwjhs.lanjuan.core.AccessLog;
import com.lrtwjhs.lanjuan.core.SearchEngine;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * 常开文件记录仓：内存记账 + 30 秒节流落盘。
 *
 * <p>记录点挂在 {@code FileOps.open}——文件页、分类页、搜索页打开文件都走那一个入口，
 * 不必三处各接一遍。记录只在检索<b>同分</b>时决定先后，不参与相关度分数。
 *
 * <p>落盘节流：距上次写盘不足 30 秒只记内存，避免连点若干文件就反复写盘；
 * {@link #flush()} 供切后台时补写，别把最后几笔丢在内存里。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class AccessLogStore {

    private static final String FILE_NAME = "access-log.txt";
    private static final long SAVE_GAP_MS = 30_000;
    private static volatile AccessLogStore instance;

    private final AccessLog log = new AccessLog();
    private final File file;
    private long lastSaveAt = 0;
    private boolean dirty = false;

    private AccessLogStore(File file) {
        this.file = file;
        load();
    }

    public static AccessLogStore get(Context context) {
        AccessLogStore local = instance;
        if (local == null) {
            synchronized (AccessLogStore.class) {
                local = instance;
                if (local == null) {
                    Context app = context.getApplicationContext();
                    local = new AccessLogStore(new File(app.getFilesDir(), FILE_NAME));
                    instance = local;
                }
            }
        }
        return local;
    }

    /** 打开文件时记一笔；不足 30 秒只记内存 */
    public void note(String path) {
        long now = System.currentTimeMillis();
        log.note(path, now);
        if (now - lastSaveAt < SAVE_GAP_MS) {
            dirty = true;
            return;
        }
        lastSaveAt = now;
        dirty = false;
        final String text = log.toText();
        new Thread(new Runnable() {
            @Override
            public void run() {
                write(text);
            }
        }, "lanjuan-access-save").start();
    }

    /** 检索时取一份固定时间基准的权重函数，避免排序期间时间漂移导致次序抖动 */
    public SearchEngine.Boost boostAt(final long now) {
        return new SearchEngine.Boost() {
            @Override
            public int weightOf(String path) {
                return log.weight(path, now);
            }
        };
    }

    /** 切后台/退出时补一次落盘 */
    public void flush() {
        if (!dirty) {
            return;
        }
        dirty = false;
        lastSaveAt = System.currentTimeMillis();
        write(log.toText());
    }

    private void load() {
        if (file == null || !file.exists() || file.length() == 0) {
            return;
        }
        FileInputStream in = null;
        try {
            in = new FileInputStream(file);
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.min(file.length(), 1 << 20));
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
            }
            log.fromText(new String(out.toByteArray(), "UTF-8"));
        } catch (Exception ignored) {
            // 读不动就当没有记录，不影响打开文件
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (IOException ignored) {
                    // 忽略
                }
            }
        }
    }

    private void write(String text) {
        FileOutputStream out = null;
        try {
            out = new FileOutputStream(file);
            out.write(text.getBytes("UTF-8"));
        } catch (Exception ignored) {
            // 写不动不影响使用，下次再写
        } finally {
            if (out != null) {
                try {
                    out.close();
                } catch (IOException ignored) {
                    // 忽略
                }
            }
        }
    }
}
