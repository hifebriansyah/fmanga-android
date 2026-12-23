package id.febri.fmanga;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ApiClient {
    public static final String PREFS = "sumidoku_native_prefs";
    public static final String KEY_URL = "server_url";
    public static final String DEFAULT_URL = "http://192.168.0.42:3000";

    public static final ExecutorService EXEC = Executors.newCachedThreadPool();
    public static final ExecutorService SEARCH_EXEC = Executors.newFixedThreadPool(6);
    public static final ExecutorService IMG_EXEC = Executors.newFixedThreadPool(6);
    public static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Context appCtx;

    private static final LruCache<String, Bitmap> IMG_CACHE = new LruCache<String, Bitmap>(48 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };

    public static GradientDrawable roundedBg(int color, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(color);
        gd.setCornerRadius(radiusPx);
        return gd;
    }

    public static void clipRounded(View v, final float radiusPx) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), radiusPx);
            }
        });
        v.setClipToOutline(true);
    }

    @SuppressWarnings("deprecation")
    public static void applyFullscreen(Activity act) {
        if (act.getWindow() == null) return;
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = act.getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            act.getWindow().setAttributes(lp);
        }
        View decor = act.getWindow().peekDecorView();
        if (decor == null) return;
        if (Build.VERSION.SDK_INT >= 30) {
            act.getWindow().setDecorFitsSystemWindows(false);
            WindowInsetsController c = act.getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            decor.setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            | View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
        }
    }

    public static String getBaseUrl(Context ctx) {
        SharedPreferences p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return p.getString(KEY_URL, DEFAULT_URL);
    }

    public static void setBaseUrl(Context ctx, String url) {
        url = url.trim();
        if (url.isEmpty()) url = DEFAULT_URL;
        if (!url.startsWith("http://") && !url.startsWith("https://")) url = "http://" + url;
        while (url.endsWith("/")) url = url.substring(0, url.length() - 1);
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_URL, url).apply();
        IMG_CACHE.evictAll();
    }

    public static String request(String method, String fullUrl, String jsonBody) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(fullUrl).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(60000);
        if (jsonBody != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
        }
        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 400) ? conn.getInputStream() : conn.getErrorStream();
        String resp = "";
        if (is != null) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
            resp = new String(bos.toByteArray(), StandardCharsets.UTF_8);
            is.close();
        }
        conn.disconnect();
        if (code < 200 || code >= 300) {
            throw new RuntimeException("HTTP " + code + ": " + resp);
        }
        return resp;
    }

    public static void preloadImage(final String url, final int maxWidth) {
        if (url == null || url.isEmpty()) return;
        final String cacheKey = url + "@" + maxWidth;
        Bitmap cached = IMG_CACHE.get(cacheKey);
        if (cached != null && !cached.isRecycled()) return;
        IMG_EXEC.execute(() -> fetchBitmap(url, maxWidth, cacheKey));
    }

    public static void loadImage(final String url, final ImageView target, final int maxWidth) {
        if (target != null && appCtx == null) {
            appCtx = target.getContext().getApplicationContext();
        }
        if (url == null || url.isEmpty()) {
            target.setImageDrawable(null);
            return;
        }
        final String cacheKey = url + "@" + maxWidth;
        target.setTag(cacheKey);
        Bitmap cached = IMG_CACHE.get(cacheKey);
        if (cached != null && !cached.isRecycled()) {
            target.setImageBitmap(cached);
            return;
        }
        target.setImageDrawable(null);
        IMG_EXEC.execute(() -> {
            Bitmap bmp = fetchBitmap(url, maxWidth, cacheKey);
            if (bmp != null) {
                MAIN.post(() -> {
                    if (cacheKey.equals(target.getTag())) {
                        target.setImageBitmap(bmp);
                    }
                });
            }
        });
    }

    private static File diskCacheFile(String key) {
        Context ctx = appCtx;
        if (ctx == null) return null;
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder("img_");
            for (int i = 0; i < 16; i++) sb.append(String.format("%02x", d[i]));
            return new File(ctx.getCacheDir(), sb.toString());
        } catch (Exception e) {
            return new File(ctx.getCacheDir(), "img_" + Integer.toHexString(key.hashCode()) + "_" + key.length());
        }
    }

    private static Bitmap decodeSampled(byte[] data, int maxWidth) {
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, opts);
        int sample = 1;
        if (maxWidth > 0 && opts.outWidth > maxWidth) {
            while ((opts.outWidth / (sample * 2)) >= maxWidth) {
                sample *= 2;
            }
        }
        opts.inJustDecodeBounds = false;
        opts.inSampleSize = sample;
        return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
    }

    private static Bitmap fetchBitmap(String url, int maxWidth, String cacheKey) {
        try {
            File f = diskCacheFile(url);
            if (f != null && f.exists() && f.length() > 0) {
                byte[] data = new byte[(int) f.length()];
                try (FileInputStream fis = new FileInputStream(f)) {
                    int off = 0;
                    while (off < data.length) {
                        int r = fis.read(data, off, data.length - off);
                        if (r <= 0) break;
                        off += r;
                    }
                }
                Bitmap bmp = decodeSampled(data, maxWidth);
                if (bmp != null) {
                    IMG_CACHE.put(cacheKey, bmp);
                    return bmp;
                }
            }
            HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            int code = conn.getResponseCode();
            if (code >= 200 && code < 300) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                try (InputStream is = conn.getInputStream()) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = is.read(buf)) != -1) bos.write(buf, 0, n);
                }
                byte[] data = bos.toByteArray();
                Bitmap bmp = decodeSampled(data, maxWidth);
                if (bmp != null) {
                    if (f != null) {
                        try (FileOutputStream fos = new FileOutputStream(f)) {
                            fos.write(data);
                        } catch (Exception ignored) {}
                    }
                    IMG_CACHE.put(cacheKey, bmp);
                }
                conn.disconnect();
                return bmp;
            }
            conn.disconnect();
        } catch (Exception ignored) {
        }
        return null;
    }
}
