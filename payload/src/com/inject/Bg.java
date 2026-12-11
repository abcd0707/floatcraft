package com.inject;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.Log;
import android.view.View;

import java.io.InputStream;

/** 悬浮窗背景：注入时可选的图片（居中裁剪 + 圆角 + 透明度）。 */
final class Bg {
    private static Bitmap sBmp;
    private static boolean sLoaded;

    private Bg() {
    }

    static synchronized Bitmap bitmap(Context ctx) {
        if (sLoaded) return sBmp;
        sLoaded = true;
        InputStream in = null;
        try {
            in = ctx.getAssets().open("bo_bg.png");
            sBmp = BitmapFactory.decodeStream(in);
            Log.i("BOInject", "bg loaded " + (sBmp == null ? "null" : sBmp.getWidth() + "x" + sBmp.getHeight()));
        } catch (Throwable t) {
            sBmp = null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignore) {
                }
            }
        }
        return sBmp;
    }

    static boolean available(Context ctx) {
        return bitmap(ctx) != null;
    }

    /** 有背景图就用图，否则用 fallback 纯色 */
    static void apply(Context ctx, View v, int radiusPx, GradientDrawable fallback) {
        Bitmap b = bitmap(ctx);
        if (b == null) {
            v.setBackground(fallback);
            return;
        }
        v.setBackground(new Img(b, radiusPx));
    }

    private static final class Img extends Drawable {
        private final Bitmap bmp;
        private final float radius;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix matrix = new Matrix();
        private final RectF dst = new RectF();
        private final BitmapShader shader;
        private int alpha = 210;

        Img(Bitmap b, int radiusPx) {
            bmp = b;
            radius = radiusPx;
            shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            paint.setShader(shader);
            paint.setAlpha(alpha);
        }

        @Override
        public void draw(Canvas canvas) {
            RectF b = new RectF(getBounds());
            dst.set(b);
            float scale = Math.max(b.width() / (float) bmp.getWidth(),
                    b.height() / (float) bmp.getHeight());
            matrix.setScale(scale, scale);
            matrix.postTranslate((b.width() - bmp.getWidth() * scale) / 2f,
                    (b.height() - bmp.getHeight() * scale) / 2f);
            shader.setLocalMatrix(matrix);
            Path clip = new Path();
            clip.addRoundRect(b, radius, radius, Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            canvas.drawRect(b, paint);
            // 压一层暗色保证文字可读
            Paint scrim = new Paint(Paint.ANTI_ALIAS_FLAG);
            scrim.setColor(0x66000000);
            canvas.drawRect(b, scrim);
            canvas.restore();
        }

        @Override
        public void setAlpha(int a) {
            alpha = a;
            paint.setAlpha(a);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter cf) {
            paint.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSLUCENT;
        }
    }
}
