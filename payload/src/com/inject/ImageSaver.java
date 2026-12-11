package com.inject;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;

/** 把扫到的图片原始字节存到系统相册（Android 10+ 不需要任何权限）。 */
final class ImageSaver {
    private static final String TAG = "BOInject";

    private ImageSaver() {
    }

    /** 返回保存位置的可读描述；失败返回 null。 */
    static String save(Context ctx, byte[] data, String name, String mime) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues values = new ContentValues();
                values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/BOInject");
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
                Uri uri = ctx.getContentResolver().insert(
                        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values);
                if (uri == null) return null;
                OutputStream out = ctx.getContentResolver().openOutputStream(uri);
                if (out == null) return null;
                try {
                    out.write(data);
                } finally {
                    out.close();
                }
                values.clear();
                values.put(MediaStore.MediaColumns.IS_PENDING, 0);
                ctx.getContentResolver().update(uri, values, null, null);
                Log.i(TAG, "saved to Pictures/BOInject/" + name);
                return "图片/BOInject/" + name;
            }
            File dir = new File(ctx.getCacheDir(), "saved_images");
            if (!dir.exists() && !dir.mkdirs()) return null;
            File dst = new File(dir, name);
            FileOutputStream fos = new FileOutputStream(dst);
            try {
                fos.write(data);
            } finally {
                fos.close();
            }
            return dst.getAbsolutePath();
        } catch (Throwable t) {
            Log.e(TAG, "save failed", t);
            return null;
        }
    }
}
