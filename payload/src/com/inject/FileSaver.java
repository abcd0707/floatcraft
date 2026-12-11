package com.inject;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/** 把文件导出到系统「下载」目录（Android 10+ 不需要权限）。 */
final class FileSaver {
    private static final String TAG = "BOInject";

    private FileSaver() {
    }

    static String mimeOf(String name) {
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        if (n.endsWith(".apk")) return "application/vnd.android.package-archive";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".jpg") || n.endsWith(".jpeg")) return "image/jpeg";
        if (n.endsWith(".webp")) return "image/webp";
        if (n.endsWith(".gif")) return "image/gif";
        if (n.endsWith(".json")) return "application/json";
        if (n.endsWith(".xml")) return "text/xml";
        if (n.endsWith(".txt") || n.endsWith(".log") || n.endsWith(".md")) return "text/plain";
        if (n.endsWith(".zip")) return "application/zip";
        if (n.endsWith(".mp3")) return "audio/mpeg";
        if (n.endsWith(".mp4")) return "video/mp4";
        return "application/octet-stream";
    }

    /** 返回保存位置描述；失败返回 null */
    static String save(Context ctx, String path, String displayName) {
        File src = new File(path);
        if (!src.exists() || !src.isFile()) return null;
        String name = displayName == null || displayName.isEmpty() ? src.getName() : displayName;
        String mime = mimeOf(name);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/BOInject");
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri uri = ctx.getContentResolver().insert(
                        MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
                if (uri == null) return null;
                OutputStream out = ctx.getContentResolver().openOutputStream(uri);
                if (out == null) return null;
                try {
                    copy(src, out);
                } finally {
                    out.close();
                }
                values.clear();
                values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                ctx.getContentResolver().update(uri, values, null, null);
                Log.i(TAG, "exported to Download/BOInject/" + name);
                return "下载/BOInject/" + name;
            }
            File dir = new File(ctx.getCacheDir(), "export");
            if (!dir.exists() && !dir.mkdirs()) return null;
            File dst = new File(dir, name);
            FileOutputStream fos = new FileOutputStream(dst);
            try {
                copy(src, fos);
            } finally {
                fos.close();
            }
            return dst.getAbsolutePath();
        } catch (Throwable t) {
            Log.e(TAG, "export failed", t);
            return null;
        }
    }

    private static void copy(File src, OutputStream out) throws Exception {
        InputStream in = new FileInputStream(src);
        try {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            in.close();
        }
    }
}
