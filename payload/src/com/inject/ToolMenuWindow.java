package com.inject;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;

/** 点悬浮球弹出的工具列表（内存工具 / 图片查看器）。 */
final class ToolMenuWindow {
    private static final String TAG = "BOInject";

    private final Context ctx;
    private final WindowManager wm;
    private WindowManager.LayoutParams lp;
    private boolean builtLand;
    private FrameLayout root;
    private boolean shown;

    ToolMenuWindow(Context ctx) {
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
        lp = newParams();
        wm.addView(root, lp);
        shown = true;
        Anim.in(root);
    }

    String dumpInfo() {
        if (lp == null) return getClass().getSimpleName() + ":not shown";
        return getClass().getSimpleName() + ":" + lp.width + "x" + lp.height
                + " @" + lp.x + "," + lp.y;
    }

    void relayout() {
        if (!shown || root == null || lp == null) return;
        try {
            WindowManager.LayoutParams np = newParams();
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
        try {
            wm.removeView(root);
        } catch (Throwable t) {
            Log.i(TAG, "remove: " + t);
        }
        shown = false;
    }

    private WindowManager.LayoutParams newParams() {
        int type = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        return p;
    }

    private void build() {
        builtLand = Ui.landscape(ctx);
        root = new FrameLayout(ctx);
        root.setBackgroundColor(Ui.light() ? 0x33000000 : 0x66000000);
        root.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OverlayHost.closeMenu();
            }
        });

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        Bg.apply(ctx, card, dp(18), round(Ui.bgAlpha(), dp(18), 1, Ui.strokeStrong()));
        card.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // 吞掉点击，避免穿透到背景导致关闭
            }
        });

        TextView title = new TextView(ctx);
        title.setText("工具");
        title.setTextColor(Ui.dim());
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 12));
        title.setPadding(dp(4), 0, 0, dp(8));
        card.addView(title);

        boolean land = Ui.landscape(ctx);
        android.view.ViewGroup items = land
                ? new android.widget.GridLayout(ctx)
                : card;
        if (land) {
            ((android.widget.GridLayout) items).setColumnCount(2);
            card.addView(items);
        }
        for (int idx : BoSettings.order) {
            View v = entryFor(idx);
            if (v != null) items.addView(v);
        }

        View settings = entry("bo_icon_net.png", "设置", "球大小 / 透明度 / 位置 / 主题", 0xFF64748B, 'S',
                new Runnable() {
                    @Override
                    public void run() {
                        OverlayHost.closeMenu();
                        OverlayHost.openSettings();
                    }
                });
        items.addView(settings);

        FrameLayout.LayoutParams cardLp = new FrameLayout.LayoutParams(
                land ? dp(460) : dp(290), FrameLayout.LayoutParams.WRAP_CONTENT);
        cardLp.gravity = Gravity.CENTER;
        root.addView(card, cardLp);
    }

    private View entryFor(int idx) {
        switch (idx) {
            case 0:
                return entry("bo_icon_mem.png", "内存工具", "搜索 / 修改 / 冻结进程内存", 0xFF3B82F6, 'M',
                        new Runnable() {
                            @Override
                            public void run() {
                                OverlayHost.closeMenu();
                                OverlayHost.openTool();
                            }
                        });
            case 1:
                return entry("bo_icon_img.png", "图片查看器", "内存 + 界面上的图片", 0xFFF59E0B, 'I',
                        new Runnable() {
                            @Override
                            public void run() {
                                OverlayHost.closeMenu();
                                OverlayHost.openImage();
                            }
                        });
            case 2:
                return entry("bo_icon_file.png", "文件", "打开的文件 / 内存映射 / 应用目录", 0xFF94A3B8, 'F',
                        new Runnable() {
                            @Override
                            public void run() {
                                OverlayHost.closeMenu();
                                OverlayHost.openFiles();
                            }
                        });
            case 4:
                if (!Config.read(ctx).time) return null;
                return entry("bo_icon_speed.png", "变速（测试）", "时间倍率 0.25x ~ 8x", 0xFF06B6D4, 'T',
                        new Runnable() {
                            @Override
                            public void run() {
                                OverlayHost.closeMenu();
                                OverlayHost.openSpeed();
                            }
                        });
            case 5:
                return entry("bo_icon_file.png", "配置(SP)", "查看/修改/删除 SharedPreferences", 0xFF8B5CF6, 'P',
                        new Runnable() {
                            @Override public void run() {
                                OverlayHost.closeMenu();
                                OverlayHost.openPrefs();
                            }
                        });
            case 3:
                if (!Config.read(ctx).net) return null;
                return entry("bo_icon_net.png", "网络监听", "查看请求网址、请求体与响应", 0xFF10B981, 'N',
                        new Runnable() {
                            @Override
                            public void run() {
                                OverlayHost.closeMenu();
                                OverlayHost.openNet();
                            }
                        });
            default:
                return null;
        }
    }

    private View entry(String asset, String name, String desc, int tint, char fallback,
                       final Runnable action) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), dp(10), dp(6), dp(10));
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                action.run();
            }
        });

        FrameLayout iconBox = new FrameLayout(ctx);
        Bitmap bmp = loadAsset(asset);
        if (bmp != null) {
            ImageView iv = new ImageView(ctx);
            iv.setImageBitmap(bmp);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iconBox.addView(iv, new FrameLayout.LayoutParams(dp(40), dp(40)));
        } else {
            TextView fb = new TextView(ctx);
            fb.setText(String.valueOf(fallback));
            fb.setTextColor(Color.WHITE);
            fb.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 18));
            fb.setTypeface(Typeface.DEFAULT_BOLD);
            fb.setGravity(Gravity.CENTER);
            fb.setBackground(round(tint, dp(10), 0, 0));
            iconBox.addView(fb, new FrameLayout.LayoutParams(dp(40), dp(40)));
        }
        row.addView(iconBox, new LinearLayout.LayoutParams(dp(40), dp(40)));

        LinearLayout texts = new LinearLayout(ctx);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(dp(12), 0, 0, 0);
        TextView t = new TextView(ctx);
        t.setText(name);
        t.setTextColor(Ui.text());
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 15));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        texts.addView(t);
        TextView d = new TextView(ctx);
        d.setText(desc);
        d.setTextColor(Ui.dim());
        d.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        texts.addView(d);
        row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView arrow = new TextView(ctx);
        arrow.setText("›");
        arrow.setTextColor(Ui.dim());
        arrow.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 20));
        row.addView(arrow);
        return row;
    }

    private Bitmap loadAsset(String name) {
        InputStream in = null;
        try {
            in = ctx.getAssets().open(name);
            return BitmapFactory.decodeStream(in);
        } catch (Throwable t) {
            Log.i(TAG, "icon " + name + ": " + t);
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
