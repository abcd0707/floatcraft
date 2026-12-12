package com.inject;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.util.Log;

/**
 * 注入入口：系统在进程启动早期会 new 出这个 provider 并回调 onCreate。
 * 这里不碰宿主任何东西，只负责把悬浮窗拉起来。
 */
public class OverlayInit extends ContentProvider {
    private static final String TAG = "BOInject";

    /** 由 Application.onCreate hook 调用（无需新增 provider） */
    public static void install(Object app) {
        try {
            android.content.Context ctx = app instanceof android.content.Context
                    ? (android.content.Context) app : null;
            if (ctx != null) {
                OverlayHost.start(ctx);
                McpServer.start(ctx);
            }
        } catch (Throwable t) {
            android.util.Log.e("BOInject", "install failed", t);
        }
    }

    @Override
    public boolean onCreate() {
        try {
            OverlayHost.start(getContext());
            McpServer.start(getContext());
        } catch (Throwable t) {
            Log.e(TAG, "start failed", t);
        }
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection,
                        String[] selectionArgs, String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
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
