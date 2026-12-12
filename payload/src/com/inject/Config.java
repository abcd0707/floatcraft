package com.inject;

import android.content.Context;
import android.util.Log;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

/** 注入时写进目标 APK assets/bo_inject.json 的配置。 */
final class Config {
    static final int MODE_SYSTEM = 0;
    static final int MODE_IN_APP = 1;
    static final String ASSET = "bo_inject.json";

    String title = "悬浮窗已注入";
    String text = "这是静态注入的悬浮窗，宿主原有代码未被修改。";
    int color = 0xFF2E7DF6;
    int sizeDp = 56;
    int x = 16;
    int y = 220;
    int mode = MODE_SYSTEM;
    boolean net;
    boolean time;
    double speed = 1.0;

    static Config read(Context ctx) {
        Config c = new Config();
        InputStream in = null;
        try {
            in = ctx.getAssets().open(ASSET);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            JSONObject o = new JSONObject(bos.toString("UTF-8"));
            c.title = o.optString("title", c.title);
            c.text = o.optString("text", c.text);
            c.color = parseColor(o.optString("color", "#2E7DF6"));
            c.sizeDp = o.optInt("size", c.sizeDp);
            c.x = o.optInt("x", c.x);
            c.y = o.optInt("y", c.y);
            c.mode = "app".equals(o.optString("mode", "system")) ? MODE_IN_APP : MODE_SYSTEM;
            c.net = "1".equals(o.optString("net", "0"));
            c.time = "1".equals(o.optString("time", "0"));
            c.speed = o.optDouble("speed", 1.0);
        } catch (Throwable t) {
            Log.i("BOInject", "config fallback: " + t);
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignore) {
                }
            }
        }
        return c;
    }

    static int parseColor(String s) {
        try {
            if (s == null) return 0xFF2E7DF6;
            return android.graphics.Color.parseColor(s.startsWith("#") ? s : "#" + s);
        } catch (Throwable t) {
            return 0xFF2E7DF6;
        }
    }
}
