package com.inject;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.os.Build;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;

/** 只有一个悬浮球：拖动移动，点击打开内存工具面板。 */
final class OverlayPanel {
    private static final String TAG = "BOInject";

    private final Context ctx;
    private final Config cfg;
    private final WindowManager wm;
    private WindowManager.LayoutParams lp;
    private FrameLayout root;
    private android.graphics.Bitmap ballIcon;
    private BallView ball;
    private boolean attached;

    OverlayPanel(Context ctx) {
        this.ctx = ctx;
        this.cfg = Config.read(ctx);
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        build();
    }

    boolean isShown() {
        return attached;
    }

    private void build() {
        ballIcon = loadBallIcon();
        int size = dp(BoSettings.sizeDp);
        root = new FrameLayout(ctx);
        root.setClipChildren(false);
        ball = new BallView(ctx);
        root.addView(ball, new FrameLayout.LayoutParams(size, size));

        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        if (BoSettings.rememberPos && BoSettings.posX >= 0) {
            lp.x = BoSettings.posX;
            lp.y = BoSettings.posY;
        } else {
            lp.x = dp(cfg.x);
            lp.y = Math.max(dp(cfg.y), Ui.statusBar(ctx) + dp(6));
        }
    }

    private android.graphics.Bitmap loadBallIcon() {
        java.io.InputStream in = null;
        try {
            in = ctx.getAssets().open("bo_ball.png");
            return android.graphics.BitmapFactory.decodeStream(in);
        } catch (Throwable t) {
            return null;
        } finally {
            if (in != null) {
                try {
                    in.close();
                } catch (Throwable ignore) {
                }
            }
        }
    }

    private int alphaOf() {
        return Math.max(30, Math.min(100, BoSettings.alpha)) * 255 / 100;
    }

    private void clampPos() {
        try {
            android.util.DisplayMetrics m = ctx.getResources().getDisplayMetrics();
            int size = dp(BoSettings.sizeDp);
            int minY = Ui.statusBar(ctx);
            if (lp.x < 0) lp.x = 0;
            if (lp.x > m.widthPixels - size) lp.x = Math.max(0, m.widthPixels - size);
            if (lp.y < minY) lp.y = minY;
            if (lp.y > m.heightPixels - size) lp.y = Math.max(minY, m.heightPixels - size);
        } catch (Throwable ignore) {
        }
    }

    void relayout() {
        if (!attached) return;
        clampPos();
        try {
            wm.updateViewLayout(root, lp);
        } catch (Throwable ignore) {
        }
    }

    void show() {
        if (attached) return;
        clampPos();
        if (!OverlayHost.canDraw(ctx)) return;
        wm.addView(root, lp);
        attached = true;
        Anim.ballIn(ball);
        ball.invalidate();
    }

    void hide() {
        if (!attached) return;
        try {
            wm.removeView(root);
        } catch (Throwable t) {
            Log.i(TAG, "remove view: " + t);
        }
        attached = false;
    }

    private void updateLayout() {
        if (!attached || root == null) return;
        try {
            wm.updateViewLayout(root, lp);
        } catch (Throwable t) {
            Log.i(TAG, "update layout: " + t);
        }
    }

    void rememberPosition() {
        if (!BoSettings.rememberPos) return;
        BoSettings.posX = lp.x;
        BoSettings.posY = lp.y;
        BoSettings.save(ctx);
    }

    private int dp(float v) {
        return Ui.dpPx(ctx, (int) v);
    }

    private final class BallView extends View {
        private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int slop;
        private float downRawX, downRawY;
        private int startLpX, startLpY;
        private boolean dragging;

        BallView(Context c) {
            super(c);
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(dp(2));
            ring.setColor(0xFFFF4D4D);
            fill.setColor(cfg.color);
            dot.setColor(0xFFFFFFFF);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            float cx = w / 2f, cy = h / 2f;
            float r = Math.min(w, h) / 2f - dp(3);

            Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
            shadow.setColor(0x55000000);
            shadow.setAlpha(alphaOf() * 0x55 / 255);
            canvas.drawCircle(cx, cy + dp(2), r, shadow);

            if (ballIcon != null) {
                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
                p.setFilterBitmap(true);
                p.setAlpha(alphaOf());
                android.graphics.RectF dst = new android.graphics.RectF(cx - r, cy - r, cx + r, cy + r);
                int bw = ballIcon.getWidth();
                int bh = ballIcon.getHeight();
                if (bw > 0 && bh > 0) {
                    // 居中裁剪（保持比例，铺满圆形）+ 圆形遮罩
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
                    canvas.drawBitmap(ballIcon, src, dstR, p);
                    canvas.restore();
                }
            } else {
                fill.setColor(cfg.color);
                fill.setAlpha(alphaOf());
                canvas.drawCircle(cx, cy, r, fill);
                ring.setAlpha(alphaOf());
                canvas.drawCircle(cx, cy, r - dp(6), ring);
                float d = dp(3.5f);
                dot.setAlpha(alphaOf());
                for (int i = -1; i <= 1; i++) {
                    canvas.drawCircle(cx + i * dp(9), cy, d, dot);
                }
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    Anim.press(this, true);
                    downRawX = e.getRawX();
                    downRawY = e.getRawY();
                    startLpX = lp.x;
                    startLpY = lp.y;
                    dragging = false;
                    return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - downRawX;
                    float dy = e.getRawY() - downRawY;
                    if (!dragging && (Math.abs(dx) > slop || Math.abs(dy) > slop)) {
                        dragging = true;
                    }
                    if (dragging) {
                        lp.x = startLpX + (int) dx;
                        lp.y = startLpY + (int) dy;
                        updateLayout();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                    Anim.press(this, false);
                    if (!dragging) {
                        OverlayHost.openMenu();
                    } else {
                        clamp();
                        rememberPosition();
                    }
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    Anim.press(this, false);
                    return true;
            }
            return super.onTouchEvent(e);
        }

        private void clamp() {
            try {
                int screenW = ctx.getResources().getDisplayMetrics().widthPixels;
                int ballW = getWidth() > 0 ? getWidth() : dp(cfg.sizeDp);
                if (lp.x < 0) lp.x = 0;
                if (lp.x > screenW - ballW) lp.x = screenW - ballW;
                if (lp.y < 0) lp.y = 0;
                updateLayout();
            } catch (Throwable t) {
                Log.i(TAG, "clamp: " + t);
            }
        }
    }
}
