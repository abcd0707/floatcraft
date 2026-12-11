package com.bo.injector;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileNotFoundException;

/** 只读、不导出：给系统安装器提供我们私有目录里的 apk 文件。 */
public class ApkFileProvider extends ContentProvider {
    public static final String AUTHORITY = "com.bo.injector.apk";
    private static final String APK_MIME = "application/vnd.android.package-archive";

    public static Uri uriFor(File file) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY)
                .path(file.getAbsolutePath()).build();
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = new File(uri.getPath());
        if (getContext() == null) throw new FileNotFoundException("no context");
        try {
            String path = f.getCanonicalPath();
            boolean allowed = false;
            for (File base : new File[]{getContext().getCacheDir(), getContext().getExternalFilesDir(null)}) {
                if (base != null && path.startsWith(base.getCanonicalPath())) {
                    allowed = true;
                    break;
                }
            }
            if (!allowed) {
                throw new FileNotFoundException("outside app dir: " + path);
            }
            if (!f.exists()) throw new FileNotFoundException(path);
            return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
        } catch (FileNotFoundException e) {
            throw e;
        } catch (Throwable t) {
            throw new FileNotFoundException(t.toString());
        }
    }

    @Override
    public String getType(Uri uri) {
        return APK_MIME;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }
}
