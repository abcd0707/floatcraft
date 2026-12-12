package com.inject;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

/** SharedPreferences 编辑器：文件 chip + ListView 键值 + 底部编辑栏 */
final class PrefsWindow {
    private static final String TAG = "BOInject";

    private final Context ctx;
    private final WindowManager wm;
    private WindowManager.LayoutParams lp;
    private LinearLayout root;
    private boolean shown;
    private boolean builtLand;
    private TextView status;
    private LinearLayout fileBox;
    private ListView list;
    private ArrayAdapter<String> adapter;
    private final java.util.ArrayList<String> rows = new java.util.ArrayList<String>();
    private final java.util.ArrayList<String> keyOrder = new java.util.ArrayList<String>();
    private String currentFile;
    private android.widget.EditText editValue;
    private String editingKey;

    PrefsWindow(Context ctx) {
        this.ctx = ctx;
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    boolean isShown() { return shown; }

    String debugInfo() {
        return "PrefsWindow: shown=" + shown + " file=" + currentFile + " rows=" + rows.size();
    }

    void show() {
        if (shown) return;
        if (!OverlayHost.canDraw(ctx)) return;
        if (root == null || builtLand != Ui.landscape(ctx)) {
            root = null;
            build();
        }
        lp = params();
        wm.addView(root, lp);
        shown = true;
        Anim.in(root);
        loadFiles();
    }

    void hide() {
        if (!shown) return;
        shown = false;
        final View v = root;
        Anim.out(v, new Runnable() {
            @Override public void run() {
                try { wm.removeView(v); } catch (Throwable t) { Log.i(TAG, "remove: " + t); }
            }
        });
    }

    void rebuild() {
        if (!shown) return;
        try { wm.removeView(root); } catch (Throwable ignore) {}
        shown = false;
        root = null;
        show();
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
        root.setPadding(dp(10), dp(8), dp(10), dp(8));

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(ctx);
        title.setText("配置 (SharedPreferences)");
        title.setTextColor(Ui.text());
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 14));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView close = chip("×");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { OverlayHost.closePrefs(); }
        });
        head.addView(close);
        root.addView(head);
        head.setOnTouchListener(drag());

        HorizontalScrollView filesScroll = new HorizontalScrollView(ctx);
        fileBox = new LinearLayout(ctx);
        fileBox.setOrientation(LinearLayout.HORIZONTAL);
        filesScroll.addView(fileBox);
        root.addView(filesScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        status = new TextView(ctx);
        status.setTextColor(Ui.accentText());
        status.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        status.setPadding(dp(2), dp(4), 0, dp(4));
        root.addView(status);

        list = new ListView(ctx);
        list.setDivider(null);
        if (!Bg.available(ctx)) list.setBackgroundColor(Ui.panel());
        adapter = new ArrayAdapter<String>(ctx, android.R.layout.simple_list_item_1, rows) {
            @Override public View getView(int pos, View cv, ViewGroup parent) {
                TextView v = (TextView) super.getView(pos, cv, parent);
                v.setTextColor(Ui.text());
                v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
                return v;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                if (pos >= 0 && pos < keyOrder.size()) {
                    editingKey = keyOrder.get(pos);
                    SharedPreferences sp = ctx.getSharedPreferences(currentFile, Context.MODE_PRIVATE);
                    editValue.setText(String.valueOf(sp.getAll().get(editingKey)));
                    status.setText("编辑: " + editingKey);
                    setFocus(true);
                }
            }
        });
        root.addView(list, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        editValue = new android.widget.EditText(ctx);
        editValue.setHint("键值");
        editValue.setTextColor(Ui.text());
        editValue.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        editValue.setSingleLine(true);
        editValue.setBackground(round(Ui.chip(), dp(12), 1, Ui.stroke()));
        editValue.setPadding(dp(8), dp(5), dp(8), dp(5));
        editValue.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean f) { setFocus(f); }
        });
        bar.addView(editValue, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView save = chip("存");
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveValue(); }
        });
        bar.addView(save);
        TextView del = chip("删");
        del.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { deleteValue(); }
        });
        bar.addView(del);
        root.addView(bar);
    }

    private View.OnTouchListener drag() {
        return new View.OnTouchListener() {
            private float lx, ly;
            @Override public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN: lx = e.getRawX(); ly = e.getRawY(); return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int) (e.getRawX() - lx), dy = (int) (e.getRawY() - ly);
                        lx = e.getRawX(); ly = e.getRawY();
                        if (dx != 0 || dy != 0) {
                            lp.x += dx; lp.y += dy;
                            try { wm.updateViewLayout(root, lp); } catch (Throwable ignore) {}
                        }
                        return true;
                }
                return false;
            }
        };
    }

    private void setFocus(boolean focus) {
        if (lp == null) return;
        try {
            lp.flags = focus ? WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                    : (WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            wm.updateViewLayout(root, lp);
        } catch (Throwable ignore) {}
    }

    private void loadFiles() {
        if (fileBox == null) return;
        fileBox.removeAllViews();
        java.io.File d = new java.io.File(ctx.getApplicationInfo().dataDir, "shared_prefs");
        String[] fs = d.list();
        if (fs == null || fs.length == 0) {
            status.setText("(没有 shared_prefs 文件)");
            return;
        }
        java.util.Arrays.sort(fs);
        for (final String f : fs) {
            final String name = f.endsWith(".xml") ? f.substring(0, f.length() - 4) : f;
            TextView c = chip(name);
            c.setBackground(round(name.equals(currentFile) ? 0x333B82F6 : Ui.chip(), dp(14), 1,
                    name.equals(currentFile) ? 0xFF3B82F6 : Ui.stroke()));
            c.setTextColor(name.equals(currentFile) ? Ui.text() : Ui.dim());
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { currentFile = name; loadKeys(); loadFiles(); }
            });
            fileBox.addView(c);
        }
        if (currentFile == null) currentFile = strip(fs[0]);
        loadKeys();
    }

    private static String strip(String s) {
        return s.endsWith(".xml") ? s.substring(0, s.length() - 4) : s;
    }

    private void loadKeys() {
        rows.clear();
        keyOrder.clear();
        if (currentFile == null) return;
        try {
            SharedPreferences sp = ctx.getSharedPreferences(currentFile, Context.MODE_PRIVATE);
            java.util.Map<String, ?> all = sp.getAll();
            java.util.List<String> keys = new java.util.ArrayList<String>(all.keySet());
            java.util.Collections.sort(keys);
            for (String k : keys) {
                keyOrder.add(k);
                rows.add(k + " = " + all.get(k));
            }
            status.setText(currentFile + "  (" + rows.size() + " 项)");
        } catch (Throwable t) {
            status.setText("读取失败: " + t);
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void saveValue() {
        if (currentFile == null || editingKey == null) {
            status.setText("请先点一个键");
            return;
        }
        SharedPreferences sp = ctx.getSharedPreferences(currentFile, Context.MODE_PRIVATE);
        SharedPreferences.Editor ed = sp.edit();
        Object old = sp.getAll().get(editingKey);
        String text = editValue.getText().toString();
        try {
            if (old instanceof Boolean) ed.putBoolean(editingKey, Boolean.parseBoolean(text));
            else if (old instanceof Integer) ed.putInt(editingKey, Integer.parseInt(text.trim()));
            else if (old instanceof Long) ed.putLong(editingKey, Long.parseLong(text.trim()));
            else if (old instanceof Float) ed.putFloat(editingKey, Float.parseFloat(text.trim()));
            else ed.putString(editingKey, text);
            ed.commit();
            status.setText("已保存 " + editingKey);
            loadKeys();
        } catch (Throwable t) {
            status.setText("保存失败: " + t);
        }
    }

    private void deleteValue() {
        if (currentFile == null || editingKey == null) {
            status.setText("请先点一个键");
            return;
        }
        ctx.getSharedPreferences(currentFile, Context.MODE_PRIVATE).edit()
                .remove(editingKey).commit();
        status.setText("已删除 " + editingKey);
        editingKey = null;
        editValue.setText("");
        loadKeys();
    }

    private TextView chip(String text) {
        FitTextView v = new FitTextView(ctx);
        v.setText(text);
        v.setTextColor(Ui.text());
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(8), dp(5), dp(8), dp(5));
        v.setBackground(round(Ui.chip(), dp(12), 1, Ui.stroke()));
        return v;
    }

    private GradientDrawable round(int color, int radius, int stroke, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        if (stroke > 0) d.setStroke(stroke, strokeColor);
        return d;
    }

    private int dp(int v) { return Ui.dpPx(ctx, v); }
}
