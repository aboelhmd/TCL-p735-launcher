package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.LruCache;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pictures for the shelf's cards: one small GET per picture, only for the http or https address another
 * app published with its own row (no cookies, no user data, no redirects followed), kept on disk so the
 * next visit costs nothing. http is allowed because many providers serve their pictures that way.
 *
 * Bounded everywhere: 400 KB per download, pictures shrunk while they are decoded, a small memory cache,
 * an on-disk cache that deletes its oldest files past 6 MB. A failure leaves the card with no picture.
 */
final class PosterCache {

    interface Callback {
        void onPoster(String url, Bitmap bitmap);
    }

    private static final String TAG = "TvHomePoster";
    static final int MAX_BYTES = 400 * 1024;
    static final long DISK_LIMIT = 6L * 1024 * 1024;
    private static final int TIMEOUT_MS = 6000;

    private final File dir;
    private final int targetWidth;
    private final LruCache<String, Bitmap> memory = new LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value.getByteCount();
        }
    };
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());

    PosterCache(Context context, int targetWidthPx) {
        this.dir = new File(context.getApplicationContext().getCacheDir(), "shelf");
        this.targetWidth = targetWidthPx;
    }

    /** The picture if it is already in memory, else null. */
    Bitmap peek(String url) {
        return url == null ? null : memory.get(url);
    }

    /** Delivers the picture on the main thread, from memory, disk or the network. A failure delivers nothing. */
    void load(String url, Callback cb) {
        if (url == null) return;
        Bitmap hit = memory.get(url);
        if (hit != null) {
            cb.onPoster(url, hit);
            return;
        }
        pool.execute(() -> {
            Bitmap b = null;
            try {
                File f = new File(dir, name(url));
                if (!f.isFile()) download(url, f);
                if (f.isFile()) {
                    b = decode(f);
                    f.setLastModified(System.currentTimeMillis());   // oldest-first trimming below
                }
            } catch (Throwable t) {
                Log.i(TAG, "no picture: " + t);
            }
            if (b != null) {
                memory.put(url, b);
                final Bitmap fb = b;
                main.post(() -> cb.onPoster(url, fb));
            }
        });
    }

    void clearMemory() {
        memory.evictAll();
    }

    private Bitmap decode(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0) {
            f.delete();
            return null;
        }
        int sample = 1;
        while (o.outWidth / (sample * 2) >= targetWidth) sample *= 2;
        o = new BitmapFactory.Options();
        o.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
        if (b == null) f.delete();
        return b;
    }

    private void download(String url, File to) throws IOException {
        if (!WatchRows.isWebAddress(url)) return;
        if (!dir.isDirectory() && !dir.mkdirs()) return;
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(TIMEOUT_MS);
        c.setReadTimeout(TIMEOUT_MS);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Accept", "image/*");
        try {
            int code = c.getResponseCode();
            if (code != 200) {
                Log.i(TAG, "picture refused: HTTP " + code);
                return;
            }
            if (c.getContentLength() > MAX_BYTES) return;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (InputStream in = c.getInputStream()) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    bytes.write(buf, 0, n);
                    if (bytes.size() > MAX_BYTES) return;    // too big: give up, keep nothing
                }
            }
            File tmp = new File(dir, to.getName() + ".part");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                bytes.writeTo(out);
            }
            if (!tmp.renameTo(to)) tmp.delete();
            trimDisk();
        } finally {
            c.disconnect();
        }
    }

    private void trimDisk() {
        File[] files = dir.listFiles();
        if (files == null) return;
        long total = 0;
        for (File f : files) total += f.length();
        if (total <= DISK_LIMIT) return;
        java.util.Arrays.sort(files, (a, b) -> Long.compare(a.lastModified(), b.lastModified()));
        for (File f : files) {
            if (total <= DISK_LIMIT * 3 / 4) break;
            total -= f.length();
            f.delete();
        }
    }

    /** File name for a URL: its SHA-1, so no part of the address (or what it carries) is on disk as text. */
    static String name(String url) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(url.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.append(".img").toString();
        } catch (Exception e) {
            return Integer.toHexString(url.hashCode()) + ".img";
        }
    }
}
