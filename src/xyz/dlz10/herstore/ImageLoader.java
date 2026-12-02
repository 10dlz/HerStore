package xyz.dlz10.herstore;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Smooth async memory + disk image cache for screenshots, avatars and chat photos. */
final class ImageLoader {
    private static final LruCache<String, Bitmap> MEMORY = new LruCache<String, Bitmap>((int) (Math.min(Runtime.getRuntime().maxMemory() / 8, 24 * 1024 * 1024))) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };
    private static final ExecutorService POOL = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    interface BitmapDone {
        void onBitmap(Bitmap bmp);
    }

    static Bitmap cached(String key) {
        return key == null ? null : MEMORY.get(key);
    }

    static void putMemory(String key, Bitmap bmp) {
        if (key != null && bmp != null) MEMORY.put(key, bmp);
    }

    static void loadUrl(Context ctx, String rawUrl, int maxDim, ImageView target, BitmapDone onReady) {
        if (rawUrl == null || rawUrl.trim().isEmpty()) return;
        final String fullUrl = resolveUrl(rawUrl.trim());
        if (fullUrl == null) return;
        final String cacheKey = fullUrl + "#" + maxDim;
        if (target != null) target.setTag(cacheKey);

        Bitmap hit = MEMORY.get(cacheKey);
        if (hit != null && !hit.isRecycled()) {
            if (target != null) target.setImageBitmap(hit);
            if (onReady != null) onReady.onBitmap(hit);
            return;
        }

        if (fullUrl.startsWith("data:image/")) {
            POOL.execute(() -> {
                Bitmap bmp = decodeDataUrl(fullUrl, maxDim);
                if (bmp == null) return;
                MEMORY.put(cacheKey, bmp);
                MAIN.post(() -> {
                    if (target != null && cacheKey.equals(target.getTag())) target.setImageBitmap(bmp);
                    if (onReady != null) onReady.onBitmap(bmp);
                });
            });
            return;
        }

        final Context app = ctx.getApplicationContext();
        POOL.execute(() -> {
            Bitmap bmp = readDisk(app, cacheKey, maxDim);
            if (bmp == null) {
                byte[] bytes = fetchBytes(fullUrl);
                if (bytes != null) {
                    writeDisk(app, cacheKey, bytes);
                    bmp = decodeBounded(bytes, maxDim);
                }
            }
            if (bmp == null) return;
            MEMORY.put(cacheKey, bmp);
            final Bitmap finalBmp = bmp;
            MAIN.post(() -> {
                if (target != null && cacheKey.equals(target.getTag())) target.setImageBitmap(finalBmp);
                if (onReady != null) onReady.onBitmap(finalBmp);
            });
        });
    }

    static String resolveUrl(String raw) {
        if (raw.startsWith("data:image/")) return raw;
        if (raw.startsWith("https://")) return raw;
        if (raw.startsWith("http://")) return null;
        if (raw.startsWith("/")) return ApiClient.HOME + raw;
        return ApiClient.HOME + "/" + raw;
    }

    static Bitmap decodeDataUrl(String dataUrl, int maxDim) {
        try {
            int comma = dataUrl.indexOf(',');
            if (comma < 0) return null;
            byte[] bytes = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT);
            return decodeBounded(bytes, maxDim);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static Bitmap decodeBounded(byte[] bytes, int maxDim) {
        if (bytes == null || bytes.length == 0) return null;
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null;
        int sample = 1;
        while (Math.max(opts.outWidth, opts.outHeight) / sample > maxDim) sample *= 2;
        opts.inJustDecodeBounds = false;
        opts.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.length, opts);
    }

    private static byte[] fetchBytes(String urlStr) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            if (!"https".equals(url.getProtocol())) return null;
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            conn.setInstanceFollowRedirects(true);
            if (conn.getResponseCode() != 200) return null;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            try (InputStream in = conn.getInputStream()) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                    if (out.size() > 6 * 1024 * 1024) return null;
                }
            }
            return out.toByteArray();
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static File cacheFile(Context app, String key) throws Exception {
        File dir = new File(app.getCacheDir(), "img_v1");
        if (!dir.isDirectory()) dir.mkdirs();
        byte[] d = MessageDigest.getInstance("SHA-256").digest(key.getBytes("UTF-8"));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 16; i++) sb.append(String.format("%02x", d[i]));
        return new File(dir, sb.toString());
    }

    private static Bitmap readDisk(Context app, String key, int maxDim) {
        try {
            File f = cacheFile(app, key);
            if (!f.isFile() || f.length() == 0) return null;
            byte[] data = new byte[(int) f.length()];
            try (FileInputStream in = new FileInputStream(f)) {
                int off = 0, r;
                while (off < data.length && (r = in.read(data, off, data.length - off)) != -1) off += r;
            }
            return decodeBounded(data, maxDim);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void writeDisk(Context app, String key, byte[] bytes) {
        try {
            File f = cacheFile(app, key);
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(bytes);
            }
        } catch (Exception ignored) {
        }
    }
}
