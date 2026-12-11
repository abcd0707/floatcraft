package com.bo.injector;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * 真实的悬浮窗预览：在注入器自己的进程里用 WindowManager 拉起悬浮球 + 工具菜单。
 * 仅用于预览外观（尺寸/透明度/图标/背景图/主题），菜单项点了只提示，没有实际功能。
 */
public final class PreviewOverlay {
    private static final String TAG = "FloatCraft";

    private final Context ctx;
    private final WindowManager wm;
    private final byte[] ballPng;
    private final byte[] bgPng;
    private final int sizeDp;
    private final int alphaPct;

    private WindowManager.LayoutParams lp;
    private FrameLayout root;
    private LinearLayout menu;
    private boolean shown;
    private boolean menuOpen;
    private boolean light;

    public PreviewOverlay(Context ctx, byte[] ballPng, byte[] bgPng, int sizeDp, int alphaPct) {
        this.ctx = ctx;
        this.ballPng = ballPng;
        this.bgPng = bgPng;
        this.sizeDp = sizeDp;
        this.alphaPct = alphaPct;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    public boolean isShown() {
        return shown;
    }

    public void show() {
        if (shown) return;
        build();
        lp = params();
        wm.addView(root, lp);
        shown = true;
    }

    public void hide() {
        if (!shown) return;
        try {
            wm.removeView(root);
        } catch (Throwable t) {
            Log.i(TAG, "remove: " + t);
        }
        shown = false;
        menuOpen = false;
    }

    public void setLight(boolean value) {
        light = value;
        if (menu != null) styleMenu();
    }

    private WindowManager.LayoutParams params() {
        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        p.x = dp(16);
        p.y = dp(200);
        return p;
    }

    private void build() {
        root = new FrameLayout(ctx);
        root.setClipChildren(false);

        BallView ball = new BallView(ctx);
        int size = dp(sizeDp);
        root.addView(ball, new FrameLayout.LayoutParams(size, size));

        menu = buildMenu();
        menu.setVisibility(View.GONE);
        root.addView(menu, new FrameLayout.LayoutParams(dp(300), FrameLayout.LayoutParams.WRAP_CONTENT));
    }

    private LinearLayout buildMenu() {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(14), dp(12), dp(14), dp(12));

        Bitmap bg = decode(bgPng);
        if (bg != null) {
            box.setBackground(new CropDrawable(bg, dp(18)));
        } else {
            box.setBackground(round(light ? 0xF5F5F7FA : 0xF2131C2B, dp(18), 0x33000000));
        }


        String[] names = {"内存工具", "图片查看器", "文件", "网络监听"};
        String[] descs = {"搜索 / 修改 / 冻结进程内存", "内存 + 界面上的图片",
                "打开的文件 / 内存映射 / 应用目录", "查看请求网址、请求体与响应"};
        String[] icons = {"icon_mem.png", "icon_img.png", "icon_file.png", "icon_net.png"};
        for (int i = 0; i < names.length; i++) {
            final String name = names[i];
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(9), dp(4), dp(9));
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Toast.makeText(ctx, "预览模式：" + name + "（注入后才可用）", Toast.LENGTH_SHORT).show();
                }
            });

            ImageView icon = new ImageView(ctx);
            Bitmap ib = asset(icons[i]);
            if (ib != null) {
                icon.setImageBitmap(ib);
                icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            } else {
                icon.setBackground(round(0xFF3B82F6, dp(8), 0));
            }
            row.addView(icon, new LinearLayout.LayoutParams(dp(34), dp(34)));

            LinearLayout texts = new LinearLayout(ctx);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setPadding(dp(12), 0, 0, 0);
            TextView t = new TextView(ctx);
            t.setText(name);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            t.setTypeface(Typeface.DEFAULT_BOLD);
            t.setTextColor(light ? 0xFF16202B : 0xFFE8F1FF);
            texts.addView(t);
            TextView d = new TextView(ctx);
            d.setText(descs[i]);
            d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            d.setTextColor(light ? 0xFF5B6B7B : 0xFF8FA6BF);
            texts.addView(d);
            row.addView(texts, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            box.addView(row);
        }

        LinearLayout foot = new LinearLayout(ctx);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setPadding(0, dp(6), 0, 0);

        TextView theme = chip(light ? "切回深色" : "切到亮色");
        theme.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                light = !light;
                styleMenu();
            }
        });
        foot.addView(theme);

        TextView close = chip("关闭预览");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hide();
            }
        });
        foot.addView(close);
        box.addView(foot);
        return box;
    }

    private void styleMenu() {
        if (menu == null) return;
        Bitmap bg = decode(bgPng);
        if (bg != null) {
            menu.setBackground(new CropDrawable(bg, dp(18)));
        } else {
            menu.setBackground(round(light ? 0xF5F5F7FA : 0xF2131C2B, dp(18), 0x33000000));
        }
        for (int i = 0; i < menu.getChildCount(); i++) {
            View child = menu.getChildAt(i);
            if (child instanceof LinearLayout) {
                LinearLayout row = (LinearLayout) child;
                for (int j = 0; j < row.getChildCount(); j++) {
                    View v = row.getChildAt(j);
                    if (v instanceof LinearLayout) {
                        LinearLayout texts = (LinearLayout) v;
                        for (int k = 0; k < texts.getChildCount(); k++) {
                            View tv = texts.getChildAt(k);
                            if (tv instanceof TextView) {
                                ((TextView) tv).setTextColor(
                                        k == 0 ? (light ? 0xFF16202B : 0xFFE8F1FF)
                                                : (light ? 0xFF5B6B7B : 0xFF8FA6BF));
                            }
                        }
                    }
                }
            }
        }
    }

    private TextView chip(String text) {
        TextView v = new TextView(ctx);
        v.setText(text);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        v.setTextColor(light ? 0xFF16202B : 0xFFE8F1FF);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(10), dp(6), dp(10), dp(6));
        v.setBackground(round(light ? 0xFFE6EBF1 : 0xFF1B2738, dp(14), 0));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        p.rightMargin = dp(8);
        v.setLayoutParams(p);
        return v;
    }

    private GradientDrawable round(int color, int radius, int stroke) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        if (stroke != 0) d.setStroke(dp(1), stroke);
        return d;
    }

    private Bitmap decode(byte[] data) {
        if (data == null) return null;
        try {
            return BitmapFactory.decodeByteArray(data, 0, data.length);
        } catch (Throwable t) {
            return null;
        }
    }

    private Bitmap asset(String name) {
        try {
            return BitmapFactory.decodeStream(ctx.getAssets().open(name));
        } catch (Throwable t) {
            return null;
        }
    }

    private int dp(float v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }

    private void toggleMenu() {
        menuOpen = !menuOpen;
        menu.setVisibility(menuOpen ? View.VISIBLE : View.GONE);
    }

    /** 悬浮球 */
    private final class BallView extends View {
        private final Bitmap bmp = decode(ballPng);
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        private float downRawX, downRawY;
        private int startX, startY;
        private boolean dragging;

        BallView(Context c) {
            super(c);
            paint.setFilterBitmap(true);
            paint.setAlpha(Math.max(30, Math.min(100, alphaPct)) * 255 / 100);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) / 2f - dp(3);
            if (bmp != null) {
                RectF dst = new RectF(cx - r, cy - r, cx + r, cy + r);
                int bw = bmp.getWidth();
                int bh = bmp.getHeight();
                if (bw > 0 && bh > 0) {
                    float scale = Math.max(dst.width() / (float) bw, dst.height() / (float) bh);
                    float sw = dst.width() / scale;
                    float sh = dst.height() / scale;
                    android.graphics.Rect src = new android.graphics.Rect(
                            (int) ((bw - sw) / 2f), (int) ((bh - sh) / 2f),
                            (int) ((bw + sw) / 2f), (int) ((bh + sh) / 2f));
                    android.graphics.Rect dstR = new android.graphics.Rect(
                            (int) dst.left, (int) dst.top, (int) dst.right, (int) dst.bottom);
                    android.graphics.Path clip = new android.graphics.Path();
                    clip.addCircle(cx, cy, r, android.graphics.Path.Direction.CW);
                    canvas.save();
                    canvas.clipPath(clip);
                    canvas.drawBitmap(bmp, src, dstR, paint);
                    canvas.restore();
                }
            } else {
                Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
                g.setShader(new android.graphics.LinearGradient(0, 0, 0, h,
                        Color.parseColor("#3B82F6"), Color.parseColor("#7C5CFF"),
                        android.graphics.Shader.TileMode.CLAMP));
                g.setAlpha(paint.getAlpha());
                canvas.drawCircle(cx, cy, r, g);
                Paint d = new Paint(Paint.ANTI_ALIAS_FLAG);
                d.setColor(Color.WHITE);
                d.setAlpha(paint.getAlpha());
                for (int i = -1; i <= 1; i++) {
                    canvas.drawCircle(cx + i * dp(9), cy, dp(3.5f), d);
                }
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downRawX = e.getRawX();
                    downRawY = e.getRawY();
                    startX = lp.x;
                    startY = lp.y;
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - downRawX;
                    float dy = e.getRawY() - downRawY;
                    if (!dragging && (Math.abs(dx) > slop || Math.abs(dy) > slop)) dragging = true;
                    if (dragging) {
                        lp.x = startX + (int) dx;
                        lp.y = startY + (int) dy;
                        try {
                            wm.updateViewLayout(root, lp);
                        } catch (Throwable ignore) {
                        }
                    }
                    return true;
                }
                case MotionEvent.ACTION_UP:
                    if (!dragging) toggleMenu();
                    return true;
            }
            return super.onTouchEvent(e);
        }
    }

    /** 背景图居中裁剪 + 半透明 */
    private static final class CropDrawable extends android.graphics.drawable.Drawable {
        private final Bitmap bmp;
        private final float radius;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Matrix matrix = new android.graphics.Matrix();
        private final BitmapShaderHolder holder = new BitmapShaderHolder();

        CropDrawable(Bitmap b, int radiusPx) {
            bmp = b;
            radius = radiusPx;
            paint.setAlpha(215);
            holder.shader = new android.graphics.BitmapShader(b,
                    android.graphics.Shader.TileMode.CLAMP,
                    android.graphics.Shader.TileMode.CLAMP);
            paint.setShader(holder.shader);
        }

        @Override
        public void draw(Canvas canvas) {
            RectF b = new RectF(getBounds());
            float scale = Math.max(b.width() / (float) bmp.getWidth(),
                    b.height() / (float) bmp.getHeight());
            matrix.setScale(scale, scale);
            matrix.postTranslate((b.width() - bmp.getWidth() * scale) / 2f,
                    (b.height() - bmp.getHeight() * scale) / 2f);
            holder.shader.setLocalMatrix(matrix);
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(b, radius, radius, android.graphics.Path.Direction.CW);
            canvas.save();
            canvas.clipPath(clip);
            canvas.drawRect(b, paint);
            Paint scrim = new Paint(Paint.ANTI_ALIAS_FLAG);
            scrim.setColor(0x66000000);
            canvas.drawRect(b, scrim);
            canvas.restore();
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
            invalidateSelf();
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter cf) {
            paint.setColorFilter(cf);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }

        private static final class BitmapShaderHolder {
            android.graphics.BitmapShader shader;
        }
    }
}
