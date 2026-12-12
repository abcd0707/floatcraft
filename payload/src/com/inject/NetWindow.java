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
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** 独立悬浮窗：显示当前应用的网络请求列表，点进去看请求与响应详情。 */
final class NetWindow {
    private static final String TAG = "BOInject";

    private final Context ctx;
    private final WindowManager wm;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private WindowManager.LayoutParams lp;
    private boolean builtLand;
    private LinearLayout listParent;
    private LinearLayout root;
    private ListView list;
    private TextView status;
    private ScrollView detail;
    private TextView detailText;
    private Adapter adapter;
    private final List<NetHook.Rec> rows = new ArrayList<NetHook.Rec>();
    private boolean shown;

    NetWindow(Context ctx) {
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
        Layout2 l2 = new Layout2(ctx, Ui.landscape(ctx));
        root = l2.root;
        LinearLayout content = l2.controls;
        listParent = l2.listParent;
        Bg.apply(ctx, root, dp(16), round(Ui.bgAlpha(), dp(16), 1, Ui.stroke()));
        root.setPadding(dp(10), dp(8), dp(10), dp(8));

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = new TextView(ctx);
        title.setText("网络请求");
        title.setTextColor(Ui.text());
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 15));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView clear = chip("清空");
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                NetHook.clear();
                refresh();
            }
        });
        head.addView(clear);

        TextView close = chip("×");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OverlayHost.closeNet();
            }
        });
        head.addView(close);
        android.widget.HorizontalScrollView headScroll = new android.widget.HorizontalScrollView(ctx);
        headScroll.setHorizontalScrollBarEnabled(false);
        headScroll.addView(head);
        content.addView(headScroll);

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

        status = new TextView(ctx);
        status.setTextColor(Ui.accentText());
        status.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        status.setPadding(dp(2), dp(2), 0, dp(4));
        content.addView(status);

        list = new ListView(ctx);
        list.setDivider(null);
        if (!Bg.available(ctx)) list.setBackgroundColor(Ui.panel());
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < rows.size()) showDetail(rows.get(position));
            }
        });
        listParent.addView(list,  new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        detail = new ScrollView(ctx);
        detail.setVisibility(View.GONE);
        detailText = new TextView(ctx);
        detailText.setTextColor(Ui.text());
        detailText.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        detailText.setTypeface(Typeface.MONOSPACE);
        detailText.setPadding(dp(6), dp(6), dp(6), dp(6));
        detail.addView(detailText);
        listParent.addView(detail,  new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        TextView back = chip("返回列表");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                detail.setVisibility(View.GONE);
                list.setVisibility(View.VISIBLE);
            }
        });
        content.addView(back);
    }

    private TextView chip(String text) {
        FitTextView v = new FitTextView(ctx);
        v.setText(text);
        v.setTextColor(Ui.text());
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 12));
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(10), dp(6), dp(10), dp(6));
        v.setBackground(round(Ui.chip(), dp(16), 0, 0));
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

    private void refresh() {
        rows.clear();
        rows.addAll(NetHook.snapshot());
        if (adapter != null) adapter.notifyDataSetChanged();
        if (status != null) {
            status.setText(rows.isEmpty()
                    ? "暂无请求（该应用可能没用 OkHttp，或客户端在 hook 之前就建好了）"
                    : "共 " + rows.size() + " 条，点一条看详情");
        }
    }

    private void showDetail(NetHook.Rec r) {
        StringBuilder sb = new StringBuilder();
        sb.append("时间  ").append(new SimpleDateFormat("HH:mm:ss", Locale.US).format(new Date(r.time)))
                .append("   耗时 ").append(r.ms).append(" ms\n\n");
        sb.append("【请求】\n").append(r.method).append(' ').append(r.url).append("\n\n");
        if (!r.reqHeaders.isEmpty()) sb.append(r.reqHeaders).append("\n\n");
        if (!r.reqBody.isEmpty()) {
            sb.append("请求体：\n").append(r.reqBody).append("\n\n");
        }
        sb.append("【响应】 ").append(r.code).append("\n\n");
        if (!r.respHeaders.isEmpty()) sb.append(r.respHeaders).append("\n\n");
        if (!r.respBody.isEmpty()) {
            sb.append("响应体：\n").append(r.respBody);
        }
        detailText.setText(sb.toString());
        list.setVisibility(View.GONE);
        detail.setVisibility(View.VISIBLE);
        detail.scrollTo(0, 0);
    }

    private class Adapter extends BaseAdapter {
        @Override
        public int getCount() {
            return rows.size();
        }

        @Override
        public Object getItem(int position) {
            return rows.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            LinearLayout row;
            if (convertView instanceof LinearLayout) {
                row = (LinearLayout) convertView;
            } else {
                row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(dp(8), dp(7), dp(8), dp(7));
                TextView title = new TextView(ctx);
                title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 12));
                title.setTextColor(Ui.text());
                title.setTypeface(Typeface.MONOSPACE);
                row.addView(title);
                TextView sub = new TextView(ctx);
                sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 10));
                sub.setTextColor(Ui.dim());
                row.addView(sub);
                row.setTag(new Object[]{title, sub});
            }
            if (position < 0 || position >= rows.size()) return row;
            Object[] tags = (Object[]) row.getTag();
            NetHook.Rec r = rows.get(position);
            TextView title = (TextView) tags[0];
            TextView sub = (TextView) tags[1];
            String url = r.url == null ? "?" : r.url;
            if (url.length() > 68) url = url.substring(0, 68) + "…";
            title.setText(r.method + " " + r.code + "  " + url);
            int len = r.respBody == null ? 0 : r.respBody.length();
            sub.setText(r.ms + " ms · 响应 " + (len >= 65536 ? "≥65536" : String.valueOf(len)) + " 字");
            row.setBackgroundColor(position % 2 == 0 ? Ui.panel() : Ui.panelAlt());
            return row;
        }
    }
}
