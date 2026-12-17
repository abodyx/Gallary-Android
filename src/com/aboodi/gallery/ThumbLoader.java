package com.aboodi.gallery;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Size;
import android.widget.ImageView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ThumbLoader {
    private static final ExecutorService pool = Executors.newFixedThreadPool(4);
    private static final java.util.Map<String,Integer> retries = java.util.Collections.synchronizedMap(new java.util.HashMap<>());
    private static final java.util.Set<String> inFlight = java.util.Collections.synchronizedSet(new java.util.HashSet<>());
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> cache = new LruCache<String, Bitmap>(96 * 1024 * 1024) {
        protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };

    public static Bitmap cached(MediaItem item, int px) {
        return cache.get(item.uri.toString() + "@" + px);
    }

    /** Warm the cache without touching any view (used for pager neighbours). */
    public static void preload(Context ctx, MediaItem item, int px) {
        final String key = item.uri.toString() + "@" + px;
        if (cache.get(key) != null) return;
        if (!inFlight.add(key)) return;
        final Context app = ctx.getApplicationContext();
        pool.execute(() -> {
            try {
                Bitmap bmp = app.getContentResolver().loadThumbnail(item.uri, new Size(px, px), null);
                if (bmp != null) cache.put(key, bmp);
            } catch (Exception ignored) {}
            inFlight.remove(key);
        });
    }

    /** Like load(), but never fades and never blanks a view that already shows
     *  something while the replacement decodes. For the viewer pager, where a
     *  fade or a blank frame reads as flicker mid-drag. */
    public static void loadInstant(Context ctx, MediaItem item, ImageView iv, int px) {
        final String key = item.uri.toString() + "@" + px;
        iv.setTag(key);
        iv.animate().cancel();
        iv.setAlpha(1f);
        Bitmap hit = cache.get(key);
        if (hit != null) { iv.setImageBitmap(hit); return; }
        final Context app = ctx.getApplicationContext();
        pool.execute(() -> {
            Bitmap bmp = null;
            try { bmp = app.getContentResolver().loadThumbnail(item.uri, new Size(px, px), null); }
            catch (Exception ignored) {}
            if (bmp != null) cache.put(key, bmp);
            final Bitmap result = bmp;
            main.post(() -> {
                if (key.equals(iv.getTag()) && result != null) {
                    iv.setAlpha(1f);
                    iv.setImageBitmap(result);
                }
            });
        });
    }

    public static void load(Context ctx, MediaItem item, ImageView iv, int px) {
        final String key = item.uri.toString() + "@" + px;
        iv.setTag(key);
        Bitmap hit = cache.get(key);
        if (hit != null) { iv.animate().cancel(); iv.setAlpha(1f); iv.setImageBitmap(hit); return; }
        iv.animate().cancel();
        iv.setAlpha(1f);
        iv.setImageBitmap(null);
        if (!inFlight.add(key)) {
            // Another cell is already decoding this thumb; wait for the cache
            // instead of leaving this cell black forever.
            main.postDelayed(() -> {
                Bitmap ready = cache.get(key);
                if (ready != null && key.equals(iv.getTag())) { retries.remove(key); iv.setAlpha(1f); iv.setImageBitmap(ready); }
                else if (key.equals(iv.getTag())) {
                    int n = retries.getOrDefault(key, 0);
                    if (n < 3) { retries.put(key, n + 1); load(ctx, item, iv, px); }
                }
            }, 250);
            return;
        }
        final Context app = ctx.getApplicationContext();
        pool.execute(() -> {
            Bitmap bmp = null;
            try { bmp = app.getContentResolver().loadThumbnail(item.uri, new Size(px, px), null); }
            catch (Exception ignored) {}
            if (bmp != null) cache.put(key, bmp);
            inFlight.remove(key);
            final Bitmap result = bmp;
            main.post(() -> {
                if (key.equals(iv.getTag()) && result != null) {
                    iv.setAlpha(0f);
                    iv.setImageBitmap(result);
                    iv.animate().alpha(1f).setDuration(150).start();
                }
            });
        });
    }
}
