package com.inject;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 在本进程内存里找 PNG/JPEG/GIF/WebP 的编码数据，并解码成缩略图。 */
final class ImageScanner {

    static final int MAX_IMAGES = 120;
    private static final int MAX_TRIES = 4000;
    private static final long MAX_SCAN = 600L * 1024 * 1024;
    private static final int READ_WIN = 1 << 20;
    private static final int CARRY = 16;

    /** 上次扫描的候选明细，给「诊断」视图用 */
    static final java.util.List<String> DEBUG = new java.util.ArrayList<String>();
    static volatile String LAST_BOUNDS = "?";

    interface Progress {
        void onProgress(String msg);
    }

    static class Result {
        final List<Shot> shots;
        final int candidates;
        final long scanned;

        Result(List<Shot> s, int c, long sc) {
            shots = s;
            candidates = c;
            scanned = sc;
        }
    }

    static class Shot {
        final Bitmap bmp;
        final long addr;
        final int w;
        final int h;
        final int encLen;
        final String mime;
        final String ext;

        Shot(Bitmap b, long a, int w, int h, int len, String m, String e) {
            bmp = b;
            addr = a;
            this.w = w;
            this.h = h;
            encLen = len;
            mime = m;
            ext = e;
        }
    }

    private ImageScanner() {
    }

    /** 扫描当前界面的视图树：ImageView 的图 + 背景图（对任何 App 都有效） */
    static List<Shot> fromViews(android.app.Activity activity) {
        List<Shot> out = new ArrayList<Shot>();
        if (activity == null) return out;
        try {
            android.view.View root = activity.getWindow().getDecorView();
            walk(root, out, 0);
        } catch (Throwable t) {
            android.util.Log.i("BOInject", "views: " + t);
        }
        return out;
    }

    private static void walk(android.view.View v, List<Shot> out, int depth) {
        if (v == null || depth > 60) return;
        try {
            if (v instanceof android.widget.ImageView) {
                addDrawable(((android.widget.ImageView) v).getDrawable(), out);
            }
            addDrawable(v.getBackground(), out);
            if (v instanceof android.view.ViewGroup) {
                android.view.ViewGroup g = (android.view.ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) {
                    walk(g.getChildAt(i), out, depth + 1);
                }
            }
        } catch (Throwable ignore) {
        }
    }

    private static void addDrawable(android.graphics.drawable.Drawable d, List<Shot> out) {
        try {
            android.graphics.Bitmap b = null;
            if (d instanceof android.graphics.drawable.BitmapDrawable) {
                b = ((android.graphics.drawable.BitmapDrawable) d).getBitmap();
            }
            if (b == null || b.isRecycled()) return;
            int w = b.getWidth();
            int h = b.getHeight();
            if (w < 32 || h < 32) return;
            android.graphics.Bitmap thumb = b;
            if (w > 480 || h > 480) {
                int max = Math.max(w, h);
                int sample = 1;
                while (max / sample > 320) sample *= 2;
                thumb = android.graphics.Bitmap.createScaledBitmap(b, w / sample, h / sample, true);
            }
            out.add(new Shot(thumb, 0, w, h, 0, "image/png", ".png"));
        } catch (Throwable ignore) {
        }
    }

    static long keyOf(Bitmap b, int w, int h) {
        long k = 0xcbf29ce484222325L ^ ((long) w << 20) ^ ((long) h << 4);
        int bw = b.getWidth();
        int bh = b.getHeight();
        if (bw <= 0 || bh <= 0) return k;
        for (int y = 0; y < 8; y++) {
            int py = Math.min(bh - 1, y * bh / 8);
            for (int x = 0; x < 8; x++) {
                int px = Math.min(bw - 1, x * bw / 8);
                k ^= b.getPixel(px, py);
                k *= 0x100000001b3L;
            }
        }
        return k;
    }

    static Result scan(Progress cb) {
        DEBUG.clear();
        List<Shot> shots = new ArrayList<Shot>();
        Set<Long> pixelKeys = new HashSet<Long>();
        byte[] buf = new byte[READ_WIN + CARRY];
        byte[] win = new byte[READ_WIN];
        long scanned = 0;
        int candidates = 0;
        int tries = 0;

        for (long[] r : Mem.readableRanges()) {
            long pos = r[0];
            int carry = 0;
            while (pos < r[1]) {
                if (scanned > MAX_SCAN || shots.size() >= MAX_IMAGES) {
                    if (cb != null) cb.onProgress("达到上限，已扫描 " + (scanned >> 20) + " MB");
                    return new Result(shots, candidates, scanned);
                }
                int len = (int) Math.min((long) READ_WIN, r[1] - pos);
                int n = Mem.nativeRead(pos, buf, CARRY, len);
                if (n <= 0) {
                    pos += len;
                    carry = 0;
                    continue;
                }
                int total = carry + n;
                long base = pos - carry;
                for (int i = 0; i + 16 <= total; i++) {
                    int st = sigType(buf, i, total);
                    if (st == 0) continue;
                    long addr = base + i;
                    int winLen = (int) Math.min((long) READ_WIN, r[1] - addr);
                    if (winLen < 32) continue;
                    int wn = Mem.nativeRead(addr, win, 0, winLen);
                    if (wn < 32) continue;
                    candidates++;
                    if (tries >= MAX_TRIES) break;
                    tries++;
                    Shot s = decode(win, wn, addr, st);
                    if (s == null) {
                        s = decodeShifted(addr, st);
                    }
                    DEBUG.add(String.format(java.util.Locale.US,
                            "0x%08X st=%d read=%d bounds=%s %s", addr, st, wn, LAST_BOUNDS,
                            s == null ? "解码失败" : ("OK " + s.w + "x" + s.h + " len=" + s.encLen)));
                    if (s != null) {
                        long key = pixelKey(s);
                        if (!pixelKeys.contains(key)) {
                            pixelKeys.add(key);
                            shots.add(s);
                            if (cb != null) {
                                cb.onProgress("已找到 " + shots.size() + " 张（扫描 " + (scanned >> 20) + " MB）");
                            }
                            if (shots.size() >= MAX_IMAGES) {
                                return new Result(shots, candidates, scanned);
                            }
                        }
                    }
                }
                int keep = Math.min(CARRY, total);
                System.arraycopy(buf, total - keep, buf, 0, keep);
                carry = keep;
                pos += len;
                scanned += len;
                if (cb != null && (scanned % (64 << 20)) < len) {
                    cb.onProgress("扫描中 " + (scanned >> 20) + " MB，已找到 " + shots.size() + " 张");
                }
            }
        }
        if (cb != null) {
            cb.onProgress("扫描完成：共 " + (scanned >> 20) + " MB，找到 " + shots.size()
                    + " 张，候选 " + candidates);
        }
        return new Result(shots, candidates, scanned);
    }

    /** 解码后按像素采样生成 key，用来去重（同一张图的不同副本） */
    private static long pixelKey(Shot s) {
        long h = 0xcbf29ce484222325L ^ ((long) s.w << 20) ^ ((long) s.h << 4);
        Bitmap b = s.bmp;
        int bw = b.getWidth();
        int bh = b.getHeight();
        if (bw <= 0 || bh <= 0) return h;
        for (int y = 0; y < 8; y++) {
            int py = Math.min(bh - 1, y * bh / 8);
            for (int x = 0; x < 8; x++) {
                int px = Math.min(bw - 1, x * bw / 8);
                h ^= b.getPixel(px, py);
                h *= 0x100000001b3L;
            }
        }
        return h;
    }

    private static int sigType(byte[] b, int i, int limit) {
        int c = b[i] & 0xFF;
        if (c == 0x89) {
            if (i + 16 <= limit && (b[i + 1] & 0xFF) == 0x50 && (b[i + 2] & 0xFF) == 0x4E
                    && (b[i + 3] & 0xFF) == 0x47 && (b[i + 4] & 0xFF) == 0x0D
                    && (b[i + 5] & 0xFF) == 0x0A && (b[i + 6] & 0xFF) == 0x1A
                    && (b[i + 7] & 0xFF) == 0x0A
                    && b[i + 12] == 'I' && b[i + 13] == 'H' && b[i + 14] == 'D' && b[i + 15] == 'R') {
                return 1;
            }
            return 0;
        }
        if (c == 0xFF) {
            if (i + 4 > limit) return 0;
            if ((b[i + 1] & 0xFF) != 0xD8 || (b[i + 2] & 0xFF) != 0xFF) return 0;
            int m = b[i + 3] & 0xFF;
            boolean ok = (m >= 0xE0 && m <= 0xEF) || m == 0xDB || (m >= 0xC0 && m <= 0xCF) || m == 0xFE;
            return ok ? 2 : 0;
        }
        if (c == 'G') {
            if (i + 6 <= limit && b[i + 1] == 'I' && b[i + 2] == 'F' && b[i + 3] == '8'
                    && (b[i + 4] == '9' || b[i + 4] == '7') && b[i + 5] == 'a') {
                return 3;
            }
            return 0;
        }
        if (c == 'R') {
            if (i + 12 <= limit && b[i + 1] == 'I' && b[i + 2] == 'F' && b[i + 3] == 'F'
                    && b[i + 8] == 'W' && b[i + 9] == 'E' && b[i + 10] == 'B' && b[i + 11] == 'P') {
                int size = (b[i + 4] & 0xFF) | ((b[i + 5] & 0xFF) << 8)
                        | ((b[i + 6] & 0xFF) << 16) | ((b[i + 7] & 0xFF) << 24);
                return (size > 16 && size < (64 << 20)) ? 4 : 0;
            }
            return 0;
        }
        return 0;
    }

    private static Shot decode(byte[] data, int len, long addr, int st) {
        return decode(data, 0, len, addr, st);
    }

    private static Shot decode(byte[] data, int off, int len, long addr, int st) {
        try {
            int enc = exactLength(data, off, len, st);
            if (enc <= 0) enc = len;
            int use = Math.min(len, enc);
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, use, bounds);
            LAST_BOUNDS = bounds.outWidth + "x" + bounds.outHeight;
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            if (bounds.outWidth > 8192 || bounds.outHeight > 8192) return null;

            int sample = 1;
            int max = Math.max(bounds.outWidth, bounds.outHeight);
            while (max / sample > 240) sample *= 2;

            Bitmap bmp = null;
            int[] lens = {use, use, len};
            for (int i = 0; i < lens.length && bmp == null; i++) {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = sample;
                if (i != 1) opts.inPreferredConfig = Bitmap.Config.RGB_565;
                bmp = BitmapFactory.decodeByteArray(data, off, lens[i], opts);
            }
            if (bmp == null) return null;
            String mime = st == 1 ? "image/png" : st == 2 ? "image/jpeg"
                    : st == 3 ? "image/gif" : "image/webp";
            String ext = st == 1 ? ".png" : st == 2 ? ".jpg" : st == 3 ? ".gif" : ".webp";
            return new Shot(bmp, addr, bounds.outWidth, bounds.outHeight, enc, mime, ext);
        } catch (Throwable t) {
            return null;
        }
    }

    /** 候选地址可能偏了几个字节，前后滑动重试 */
    private static Shot decodeShifted(long addr, int st) {
        try {
            long start = addr - 32;
            byte[] b = new byte[READ_WIN];
            int n = Mem.nativeRead(start, b, 0, READ_WIN);
            if (n < 64) return null;
            for (int off = 0; off <= 64 && off + 32 < n; off += 4) {
                Shot s = decode(b, off, n - off, start + off, st);
                if (s != null) return s;
            }
        } catch (Throwable ignore) {
        }
        return null;
    }

    /** 算出这张图在内存里的精确字节长度（找不到结尾就用窗口长度兜底） */
    private static int exactLength(byte[] d, int off, int len, int st) {
        try {
            if (st == 4 && len >= 8) {
                int size = (d[off + 4] & 0xFF) | ((d[off + 5] & 0xFF) << 8)
                        | ((d[off + 6] & 0xFF) << 16) | ((d[off + 7] & 0xFF) << 24);
                int total = 8 + size;
                if (total > 0 && total <= len) return total;
            }
            if (st == 1) {
                for (int i = off; i + 8 <= len; i++) {
                    if (d[i] == 'I' && d[i + 1] == 'E' && d[i + 2] == 'N' && d[i + 3] == 'D') {
                        return i + 8 - off;
                    }
                }
            }
            if (st == 2) {
                for (int i = off; i + 2 <= len; i++) {
                    if ((d[i] & 0xFF) == 0xFF && (d[i + 1] & 0xFF) == 0xD9) {
                        return i + 2 - off;
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        return len;
    }
}
