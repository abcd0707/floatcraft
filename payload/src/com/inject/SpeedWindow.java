package com.inject;

import android.content.Context;
import android.graphics.PixelFormat;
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
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/** 独立的时间变速面板：设置倍率，并用受变速影响的时间显示实时计数。 */
final class SpeedWindow {
    private static final String TAG = "BOInject";

    private final Context ctx;
    private final WindowManager wm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private WindowManager.LayoutParams lp;
    private boolean builtLand;
    private LinearLayout root;
    private boolean shown;
    private TextView status;
    private TextView counter;
    private TextView bigRate;
    private final java.util.ArrayList<TextView> rateChips = new java.util.ArrayList<TextView>();
    private long start;
    private Runnable tick;
    private static boolean sAppliedInitial;

    SpeedWindow(Context ctx) {
        this.ctx = ctx;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    boolean isShown() {
        return shown;
    }

    /** 旋转后重建内容（两列/单列布局在 build 时决定） */
    void rebuild() {
        if (!shown) return;
        try {
            wm.removeView(root);
        } catch (Throwable ignore) {
        }
        shown = false;
        root = null;
        build();
        show();
    }


    void show() {
        if (shown) return;
        if (root != null && builtLand != Ui.landscape(ctx)) {
            try { wm.removeView(root); } catch (Throwable ignore) { }
            root = null;
        }
        if (!OverlayHost.canDraw(ctx)) return;
        if (root == null) build();
        if (!sAppliedInitial) {
            sAppliedInitial = true;
            BoSettings.load(ctx);
            Config cfg = Config.read(ctx);
            if (cfg.time && cfg.speed > 0 && Math.abs(cfg.speed - 1.0) > 0.001) {
                TimeHook.setRate(cfg.speed);
                BoSettings.speed = cfg.speed;
                BoSettings.save(ctx);
            } else {
                TimeHook.setRate(BoSettings.speed);
            }
        }
        lp = params();
        wm.addView(root, lp);
        shown = true;
        Anim.in(root);
        start = android.os.SystemClock.elapsedRealtime();
        tick = new Runnable() {
            @Override
            public void run() {
                if (!shown) return;
                long real = android.os.SystemClock.elapsedRealtime() - start;
                long mapped = (long) (real * TimeHook.getRate());
                counter.setText("计数：" + (mapped / 300) + "   （映射时间 +" + mapped + "ms）");
                ui.postDelayed(this, 100);
            }
        };
        ui.post(tick);
        refresh();
    }

    String dumpInfo() {
        if (lp == null) return getClass().getSimpleName() + ":not shown";
        return getClass().getSimpleName() + ":" + lp.width + "x" + lp.height
                + " @" + lp.x + "," + lp.y;
    }

    void relayout() {
        if (!shown || root == null || lp == null) return;
        try {
            WindowManager.LayoutParams np = params();
            lp.width = np.width;
            lp.height = np.height;
            lp.x = np.x;
            lp.y = np.y;
            wm.updateViewLayout(root, lp);
        } catch (Throwable ignore) {
        }
    }

    void hide() {
        if (!shown) return;
        shown = false;
        if (tick != null) ui.removeCallbacks(tick);
        final View v = root;
        Anim.out(v, new Runnable() {
            @Override
            public void run() {
                try {
                    wm.removeView(v);
                } catch (Throwable t) {
                    Log.i(TAG, "remove: " + t);
                }
            }
        });
    }

    private WindowManager.LayoutParams params() {
        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                Ui.panelWidth(ctx), Ui.panelHeight(ctx), type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        p.x = Ui.panelX(ctx);
        p.y = Ui.panelY(ctx);
        return p;
    }

    private void build() {
        builtLand = Ui.landscape(ctx);
        root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        Bg.apply(ctx, root, dp(16), round(Ui.bgAlpha(), dp(16), 1, Ui.stroke()));
        root.setPadding(dp(14), dp(10), dp(14), dp(10));

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(ctx);
        title.setText("时间变速（测试）");
        title.setTextColor(Ui.text());
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 16));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView close = chip("×");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OverlayHost.closeSpeed();
            }
        });
        head.addView(close);
        root.addView(head);

        head.setOnTouchListener(new View.OnTouchListener() {
            private float lx, ly;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        lx = e.getRawX();
                        ly = e.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int) (e.getRawX() - lx);
                        int dy = (int) (e.getRawY() - ly);
                        lx = e.getRawX();
                        ly = e.getRawY();
                        if (dx != 0 || dy != 0) {
                            lp.x += dx;
                            lp.y += dy;
                            try {
                                wm.updateViewLayout(root, lp);
                            } catch (Throwable ignore) {
                            }
                        }
                        return true;
                }
                return false;
            }
        });

        bigRate = new TextView(ctx);
        bigRate.setTextColor(Ui.accentText());
        bigRate.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 34));
        bigRate.setTypeface(Typeface.DEFAULT_BOLD);
        bigRate.setGravity(Gravity.CENTER);
        bigRate.setPadding(0, dp(14), 0, dp(6));
        root.addView(bigRate);

        counter = new TextView(ctx);
        counter.setTextColor(Ui.text());
        counter.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 14));
        counter.setTypeface(Typeface.MONOSPACE);
        counter.setGravity(Gravity.CENTER);
        counter.setPadding(0, dp(2), 0, dp(12));
        root.addView(counter);

        WrapRow row = new WrapRow(ctx, dp(8));
        final double[] rates = {0.25, 0.5, 1.0, 2.0, 4.0, 8.0};
        for (final double r : rates) {
            TextView c = chip(r + "x");
            c.setTag(r);
            c.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    TimeHook.setRate(r);
                    BoSettings.speed = r;
                    BoSettings.save(ctx);
                    start = android.os.SystemClock.elapsedRealtime();
                    refresh();
                    if (status != null) status.setText("已设为 " + r + "x");
                }
            });
            rateChips.add(c);
            row.addView(c);
        }
        root.addView(row);

        android.widget.SeekBar seek = new android.widget.SeekBar(ctx);
        seek.setMax(1000);
        final android.widget.SeekBar seekBar = seek;
        final double[] fromProgress = new double[1];
        seek.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(android.widget.SeekBar sb, int p, boolean fromUser) {
                if (!fromUser) return;
                double r = rateFromProgress(p);
                TimeHook.setRate(r);
                BoSettings.speed = r;
                if (status != null) {
                    status.setText(String.format(java.util.Locale.US, "无极调节 %.2fx", r));
                }
                bigRate.setText(String.format(java.util.Locale.US, "%.2fx", r));
            }

            @Override
            public void onStartTrackingTouch(android.widget.SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(android.widget.SeekBar sb) {
                BoSettings.save(ctx);
                start = android.os.SystemClock.elapsedRealtime();
                refresh();
            }
        });
        root.addView(seek, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        seek.post(new Runnable() {
            @Override
            public void run() {
                seekBar.setProgress(progressFromRate(TimeHook.getRate()));
            }
        });

        status = new TextView(ctx);
        status.setTextColor(Ui.dim());
        status.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        status.setPadding(0, dp(10), 0, 0);
        root.addView(status);
    }

    private static double rateFromProgress(int p) {
        return 0.25 * Math.pow(32.0, p / 1000.0);
    }

    private static int progressFromRate(double r) {
        if (r <= 0.25) return 0;
        if (r >= 8.0) return 1000;
        return (int) (1000.0 * Math.log(r / 0.25) / Math.log(32.0));
    }

    private void refresh() {
        double r = TimeHook.getRate();
        bigRate.setText(String.format(java.util.Locale.US, "%.2fx", r));
        for (TextView c : rateChips) {
            Object tag = c.getTag();
            boolean sel = tag instanceof Double && Math.abs((Double) tag - r) < 0.01;
            c.setBackground(round(sel ? 0x333B82F6 : Ui.chip(), dp(18), 1, sel ? 0xFF3B82F6 : Ui.stroke()));
            c.setTextColor(sel ? Ui.text() : Ui.dim());
        }
        if (status != null) {
            status.setText(Config.read(ctx).time
                    ? "已挂钩 Java 时间函数：上面的计数会随倍率变化"
                    : "未挂钩：注入时勾选「时间变速」才生效");
        }
    }

    private TextView chip(String text) {
        FitTextView v = new FitTextView(ctx);
        v.setPreferSp(12);
        v.setMinSp(8);
        v.setSingleLine(true);
        v.setText(text);
        v.setTextColor(Ui.text());
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(10), dp(8), dp(10), dp(8));
        v.setBackground(round(Ui.chip(), dp(18), 1, Ui.stroke()));
        return v;
    }

    private GradientDrawable round(int color, int radius, int stroke, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        if (stroke > 0) d.setStroke(stroke, strokeColor);
        return d;
    }

    private int dp(int v) {
        return Ui.dpPx(ctx, v);
    }
}
