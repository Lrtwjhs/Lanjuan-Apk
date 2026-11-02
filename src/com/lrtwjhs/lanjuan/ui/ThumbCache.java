package com.lrtwjhs.lanjuan.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 图片缩略图缓存：内存 LRU + 两个后台解码线程，主线程回填。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class ThumbCache {

    public interface Callback {
        void onThumb(String path, Bitmap bitmap);
    }

    /** 容量按 KB 计，约 48 MB */
    private static final LruCache<String, Bitmap> CACHE =
            new LruCache<String, Bitmap>(48 * 1024) {
                @Override
                protected int sizeOf(String key, Bitmap value) {
                    return Math.max(1, value.getByteCount() / 1024);
                }
            };

    /** 正在解码的键 → 等待该结果的回调；同一张图只解码一次 */
    private static final Map<String, List<Callback>> PENDING = new HashMap<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ThreadPoolExecutor POOL = new ThreadPoolExecutor(2, 2, 30,
            TimeUnit.SECONDS, new LinkedBlockingDeque<Runnable>(256));

    private ThumbCache() {
    }

    private static String keyOf(String path, long modified) {
        return path + "@" + modified;
    }

    /** 已缓存则直接返回，不触发解码 */
    public static Bitmap peek(String path, long modified) {
        return CACHE.get(keyOf(path, modified));
    }

    public static void request(final String path, final long modified, final int targetPx,
                               final Callback callback) {
        final String key = keyOf(path, modified);
        Bitmap cached = CACHE.get(key);
        if (cached != null) {
            callback.onThumb(path, cached);
            return;
        }
        synchronized (PENDING) {
            List<Callback> waiting = PENDING.get(key);
            if (waiting != null) {
                // 同一张图正在解码，登记后一起回填，避免后到的请求永远收不到结果
                waiting.add(callback);
                return;
            }
            if (POOL.getQueue().remainingCapacity() <= 0) {
                return;
            }
            waiting = new ArrayList<>(2);
            waiting.add(callback);
            PENDING.put(key, waiting);
        }
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bitmap = decode(path, targetPx);
                if (bitmap != null) {
                    CACHE.put(key, bitmap);
                }
                final List<Callback> batch;
                synchronized (PENDING) {
                    batch = PENDING.remove(key);
                }
                if (batch == null) {
                    return;
                }
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        for (Callback callback : batch) {
                            callback.onThumb(path, bitmap);
                        }
                    }
                });
            }
        });
    }

    private static Bitmap decode(String path, int targetPx) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return null;
            }
            int sample = 1;
            int shortest = Math.min(bounds.outWidth, bounds.outHeight);
            while (shortest / (sample * 2) >= Math.max(1, targetPx)) {
                sample *= 2;
            }
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeFile(path, options);
        } catch (Throwable t) {
            return null;
        }
    }
}
