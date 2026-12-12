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

/** 设置面板：球大小 / 透明度 / 位置记忆 / 主题 / 菜单排序。 */
final class SettingsWindow {
    private static final String TAG = "BOInject";
    private static final String[] MENU_NAMES = {"内存工具", "图片查看器", "文件", "网络监听"};

    private final Context ctx;
    private final WindowManager wm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private WindowManager.LayoutParams lp;
    private boolean builtLand;
    private android.view.View root;
    private boolean shown;
    private TextView status;
    private LinearLayout orderBox;

    SettingsWindow(Context ctx) {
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
        android.widget.ScrollView sv = new android.widget.ScrollView(ctx);
        Bg.apply(ctx, sv, dp(16), round(Ui.bgAlpha(), dp(16), 1, Ui.stroke()));
        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(14), dp(10), dp(14), dp(10));
        root = sv;

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(ctx);
        title.setText("设置");
        title.setTextColor(Ui.text());
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 16));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView close = chip("×");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OverlayHost.closeSettings();
            }
        });
        head.addView(close);
        content.addView(head);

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

        content.addView(label("悬浮球大小"));
        LinearLayout sizeRow = new LinearLayout(ctx);
        for (final int s : new int[]{40, 48, 56, 64, 72}) {
            TextView c = chip(s + "dp");
            c.setTag("size:" + s);
            c.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    BoSettings.sizeDp = s;
                    apply();
                }
            });
            sizeRow.addView(c);
        }
        content.addView(scroll(sizeRow));

        content.addView(label("透明度"));
        LinearLayout alphaRow = new LinearLayout(ctx);
        for (final int a : new int[]{40, 60, 80, 100}) {
            TextView c = chip(a + "%");
            c.setTag("alpha:" + a);
            c.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    BoSettings.alpha = a;
                    apply();
                }
            });
            alphaRow.addView(c);
        }
        content.addView(scroll(alphaRow));

        content.addView(label("位置记忆"));
        LinearLayout posRow = new LinearLayout(ctx);
        TextView on = chip("记住位置");
        on.setTag("pos:1");
        on.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                BoSettings.rememberPos = true;
                apply();
            }
        });
        posRow.addView(on);
        TextView off = chip("每次复位");
        off.setTag("pos:0");
        off.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                BoSettings.rememberPos = false;
                BoSettings.posX = -1;
                BoSettings.posY = -1;
                apply();
            }
        });
        posRow.addView(off);
        content.addView(scroll(posRow));

        content.addView(label("主题"));
        LinearLayout themeRow = new LinearLayout(ctx);
        TextView dark = chip("深色");
        dark.setTag("theme:0");
        dark.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                BoSettings.theme = 0;
                apply();
            }
        });
        themeRow.addView(dark);
        TextView light = chip("亮色");
        light.setTag("theme:1");
        light.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                BoSettings.theme = 1;
                apply();
            }
        });
        themeRow.addView(light);
        content.addView(scroll(themeRow));

        content.addView(label("菜单顺序（↑↓ 调整）"));
        orderBox = new LinearLayout(ctx);
        orderBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(orderBox);

        LinearLayout foot = new LinearLayout(ctx);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setPadding(0, dp(8), 0, 0);
        TextView reset = chip("恢复默认");
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                BoSettings.sizeDp = 56;
                BoSettings.alpha = 100;
                BoSettings.rememberPos = true;
                BoSettings.theme = 0;
                BoSettings.order = new int[]{0, 1, 2, 3};
                BoSettings.posX = -1;
                BoSettings.posY = -1;
                apply();
            }
        });
        foot.addView(reset);
        content.addView(scroll(foot));

        content.addView(label("MCP 地址"));
        TextView mcp = new TextView(ctx);
        mcp.setText(McpServer.url(ctx));
        mcp.setTextColor(Ui.accentText());
        mcp.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        mcp.setPadding(dp(2), dp(2), 0, dp(6));
        mcp.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                android.widget.Toast.makeText(ctx, McpServer.url(ctx),
                        android.widget.Toast.LENGTH_LONG).show();
            }
        });
        content.addView(mcp);

        content.addView(label("关于"));
        TextView author = new TextView(ctx);
        author.setText("作者：相望x60");
        author.setTextColor(Ui.text());
        author.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 12));
        author.setPadding(dp(2), 0, 0, dp(2));
        content.addView(author);

        TextView link = new TextView(ctx);
        link.setText("B站：https://b23.tv/Jn3QjjC");
        link.setTextColor(Ui.accentText());
        link.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 12));
        link.setPadding(dp(2), dp(2), 0, dp(2));
        link.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    android.content.Intent i = new android.content.Intent(
                            android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse("https://b23.tv/Jn3QjjC"));
                    i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                    ctx.startActivity(i);
                } catch (Throwable t) {
                    if (status != null) status.setText("打开链接失败: " + t);
                }
            }
        });
        content.addView(link);

        status = new TextView(ctx);
        status.setTextColor(Ui.dim());
        status.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        status.setPadding(0, dp(6), 0, 0);
        content.addView(status);
            sv.addView(content);
    }
    private void apply() {
        BoSettings.save(ctx);
        refresh();
        OverlayHost.applySettings();
        if (status != null) status.setText("已保存并应用");
    }

    private void refresh() {
        styleGroup(root, "size", BoSettings.sizeDp);
        styleGroup(root, "alpha", BoSettings.alpha);
        styleGroup(root, "pos", BoSettings.rememberPos ? 1 : 0);
        styleGroup(root, "theme", BoSettings.theme);
        rebuildOrder();
    }

    private void rebuildOrder() {
        if (orderBox == null) return;
        orderBox.removeAllViews();
        for (int i = 0; i < BoSettings.order.length; i++) {
            final int pos = i;
            final int idx = BoSettings.order[i];
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            TextView name = new TextView(ctx);
            name.setText((i + 1) + ". " + MENU_NAMES[Math.max(0, Math.min(MENU_NAMES.length - 1, idx))]);
            name.setTextColor(Ui.text());
            name.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 13));
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView up = chip("↑");
            up.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    swap(pos, pos - 1);
                }
            });
            row.addView(up);
            TextView down = chip("↓");
            down.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    swap(pos, pos + 1);
                }
            });
            row.addView(down);
            orderBox.addView(row);
        }
    }

    private void swap(int a, int b) {
        if (a < 0 || b < 0 || a >= BoSettings.order.length || b >= BoSettings.order.length) return;
        int t = BoSettings.order[a];
        BoSettings.order[a] = BoSettings.order[b];
        BoSettings.order[b] = t;
        BoSettings.save(ctx);
        rebuildOrder();
        OverlayHost.applySettings();
    }

    private void styleGroup(View root, String prefix, int value) {
        style((ViewGroup) root, prefix, value);
    }

    private void styleGroupD(View root, String prefix, double value) {
        styleD((ViewGroup) root, prefix, value);
    }

    private void styleD(ViewGroup g, String prefix, double value) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c instanceof ViewGroup) {
                styleD((ViewGroup) c, prefix, value);
                continue;
            }
            if (!(c instanceof TextView)) continue;
            TextView tv = (TextView) c;
            Object tag = tv.getTag();
            if (!(tag instanceof String)) continue;
            String t = (String) tag;
            if (!t.startsWith(prefix + ":")) continue;
            boolean sel = t.equals(prefix + ":" + value);
            tv.setBackground(round(sel ? 0x333B82F6 : Ui.chip(), dp(16), 1, sel ? 0xFF3B82F6 : Ui.stroke()));
            tv.setTextColor(sel ? Ui.text() : Ui.dim());
        }
    }

    private void style(ViewGroup g, String prefix, int value) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c instanceof ViewGroup) {
                style((ViewGroup) c, prefix, value);
                continue;
            }
            if (!(c instanceof TextView)) continue;
            TextView tv = (TextView) c;
            Object tag = tv.getTag();
            if (!(tag instanceof String)) continue;
            String t = (String) tag;
            if (!t.startsWith(prefix + ":")) continue;
            boolean sel = t.equals(prefix + ":" + value);
            tv.setBackground(round(sel ? 0x333B82F6 : Ui.chip(), dp(16), 1, sel ? 0xFF3B82F6 : Ui.stroke()));
            tv.setTextColor(sel ? Ui.text() : Ui.dim());
        }
    }

    private android.view.View scroll(android.view.View content) {
        if (content instanceof android.view.ViewGroup) {
            WrapRow wrap = new WrapRow(ctx, dp(6));
            android.view.ViewGroup g = (android.view.ViewGroup) content;
            while (g.getChildCount() > 0) {
                android.view.View c = g.getChildAt(0);
                g.removeViewAt(0);
                wrap.addView(c);
            }
            return wrap;
        }
        return content;
    }

    private TextView label(String text) {
        TextView v = new TextView(ctx);
        v.setText(text);
        v.setTextColor(Ui.dim());
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        v.setPadding(dp(2), dp(10), 0, dp(4));
        return v;
    }

    private TextView chip(String text) {
        FitTextView v = new FitTextView(ctx);
        v.setText(text);
        v.setTextColor(Ui.text());
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 12));
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(9), dp(6), dp(9), dp(6));
        v.setBackground(round(Ui.chip(), dp(16), 1, Ui.stroke()));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.rightMargin = dp(6);
        v.setLayoutParams(p);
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
