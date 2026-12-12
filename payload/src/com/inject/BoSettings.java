package com.inject;

import android.content.Context;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;

/** 悬浮球/菜单/主题等运行时设置，存在宿主缓存目录里。 */
final class BoSettings {
    static int sizeDp = 56;
    static int alpha = 100;          // 30..100
    static boolean rememberPos = true;
    static int theme = 0;            // 0=深色 1=亮色
    static int[] order = {0, 1, 2, 3, 4, 5};
    static double speed = 1.0; // 0=内存 1=图片 2=文件 3=网络
    static int posX = -1;
    static int posY = -1;

    private BoSettings() {
    }

    private static File file(Context ctx) {
        return new File(ctx.getCacheDir(), "bo_settings.json");
    }

    static void load(Context ctx) {
        try {
            File f = file(ctx);
            if (!f.exists()) return;
            StringBuilder sb = new StringBuilder();
            FileReader r = new FileReader(f);
            try {
                char[] buf = new char[4096];
                int n;
                while ((n = r.read(buf)) > 0) sb.append(buf, 0, n);
            } finally {
                r.close();
            }
            JSONObject o = new JSONObject(sb.toString());
            sizeDp = o.optInt("size", sizeDp);
            alpha = o.optInt("alpha", alpha);
            rememberPos = o.optBoolean("remember", rememberPos);
            theme = o.optInt("theme", theme);
            posX = o.optInt("x", posX);
            posY = o.optInt("y", posY);
            String ord = o.optString("order", "");
            if (ord.length() >= 11) {
                String[] parts = ord.split(",");
                if (parts.length >= 4) {
                    int[] arr = new int[6];
                    for (int i = 0; i < 6; i++) arr[i] = Integer.parseInt(parts[i].trim());
                    order = arr;
                }
            }
            speed = o.optDouble("speed", speed);
            if (Double.isNaN(speed) || speed < 0.25 || speed > 8) speed = 1.0;
            if (sizeDp < 36) sizeDp = 36;
            if (sizeDp > 80) sizeDp = 80;
            if (alpha < 30) alpha = 30;
            if (alpha > 100) alpha = 100;
        } catch (Throwable t) {
            Log.i("BOInject", "settings load: " + t);
        }
    }

    static void save(Context ctx) {
        try {
            JSONObject o = new JSONObject();
            o.put("size", sizeDp);
            o.put("alpha", alpha);
            o.put("remember", rememberPos);
            o.put("theme", theme);
            o.put("x", posX);
            o.put("y", posY);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < order.length; i++) {
                if (i > 0) sb.append(',');
                sb.append(order[i]);
            }
            o.put("order", sb.toString());
            o.put("speed", speed);
            FileWriter w = new FileWriter(file(ctx));
            try {
                w.write(o.toString());
            } finally {
                w.close();
            }
        } catch (Throwable t) {
            Log.i("BOInject", "settings save: " + t);
        }
    }
}
