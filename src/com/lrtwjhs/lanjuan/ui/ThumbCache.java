package com.lrtwjhs.lanjuan.ui;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.LinkedBlockingDeque;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 图片缩略图缓存：内存 LRU + 两个后台解码线程，主线程回填。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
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

    private static final Set<String> PENDING = new HashSet<>();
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
            if (PENDING.contains(key)) {
                return;
            }
            if (POOL.getQueue().remainingCapacity() <= 0) {
                return;
            }
            PENDING.add(key);
        }
        POOL.execute(new Runnable() {
            @Override
            public void run() {
                final Bitmap bitmap = decode(path, targetPx);
                synchronized (PENDING) {
                    PENDING.remove(key);
                }
                if (bitmap == null) {
                    return;
                }
                CACHE.put(key, bitmap);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        callback.onThumb(path, bitmap);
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
