package com.inject;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Debug;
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
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 悬浮式内存工具面板：游戏保持运行，面板浮在上面。
 * 输入用自带数字键盘（悬浮窗里 IME 不可靠）。
 */
final class ToolWindow {
    private static final String TAG = "BOInject";

    private static final int OK = 0xFF4ADE80;
    private static final int BAD = 0xFFFF6B6B;

    private final Context ctx;
    private final WindowManager wm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Config cfg;

    private WindowManager.LayoutParams lp;
    private boolean builtLand;
    private LinearLayout listParent;
    private LinearLayout root;
    private boolean shown;

    private int type = ToolState.type;
    private int op = ToolState.op;
    private long[] results = ToolState.results;
    private String inputText = ToolState.valueText;

    private final Set<Long> selected = new HashSet<Long>();
    private final ArrayList<Fav> favs = new ArrayList<Fav>();
    private int viewMode; // 0=搜索结果 1=收藏 2=冻结
    private TextView frozenChip;
    private TextView favChip;
    private final Map<Long, Froze> frozen = new LinkedHashMap<Long, Froze>();
    private Runnable freezeTask;
    private int freezeWrites;
    private int freezeFails;

    private TextView valueView;
    private TextView memView;
    private Runnable memTask;
    private TextView statusView;
    private ListView listView;
    private RowAdapter adapter;
    private View keypad;
    private final ArrayList<String> rows = new ArrayList<String>();
    private final ArrayList<TextView> typeViews = new ArrayList<TextView>();
    private final ArrayList<TextView> opViews = new ArrayList<TextView>();

    ToolWindow(Context ctx) {
        this.ctx = ctx;
        this.cfg = Config.read(ctx);
        this.wm = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
    }

    boolean isShown() {
        return shown;
    }

    int accent() {
        return cfg.color;
    }

    /* ---------------- 显示 / 隐藏 ---------------- */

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
        refreshAll();
        startMemLoop();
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
        stopMemLoop();
        stopFreeze();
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
                Ui.panelWidth(ctx),
                Ui.panelHeight(ctx),
                type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.START;
        p.x = Ui.panelX(ctx);
        p.y = Ui.panelY(ctx);
        return p;
    }

    private void moveBy(int dx, int dy) {
        lp.x += dx;
        lp.y += dy;
        try {
            wm.updateViewLayout(root, lp);
        } catch (Throwable t) {
            Log.i(TAG, "move: " + t);
        }
    }

    /* ---------------- 构建界面 ---------------- */

    private void build() {
        builtLand = Ui.landscape(ctx);
        Layout2 l2 = new Layout2(ctx, Ui.landscape(ctx));
        root = l2.root;
        LinearLayout content = l2.controls;
        listParent = l2.listParent;
        Bg.apply(ctx, root, dp(16), round(Ui.bg(), dp(16), 1, Ui.stroke()));
        root.setPadding(dp(10), dp(8), dp(10), dp(8));

        content.addView(head());
        content.addView(chipRow());
        content.addView(opRow());
        content.addView(inputRow());
        keypad = makeKeypad();
        keypad.setVisibility(View.GONE);
        content.addView(keypad);
        content.addView(actionRow1());
        content.addView(actionRow2());

        memView = new TextView(ctx);
        memView.setText("内存读取中…");
        memView.setTextColor(Ui.accentText());
        memView.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        memView.setTypeface(Typeface.MONOSPACE);
        memView.setPadding(dp(2), dp(2), 0, dp(2));
        content.addView(memView);

        statusView = new TextView(ctx);
        statusView.setText("就绪");
        statusView.setTextColor(Ui.dim());
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        statusView.setPadding(0, dp(4), 0, dp(4));
        content.addView(statusView);

        listView = new ListView(ctx);
        listView.setDivider(null);
        if (!Bg.available(ctx)) listView.setBackgroundColor(Ui.panel());
        adapter = new RowAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < rows.size()) {
                    toggleSelect(addrAt(position));
                }
            }
        });
        LinearLayout.LayoutParams lpl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        lpl.topMargin = dp(4);
        listParent.addView(listView,  lpl);

        loadFavs();
    }

    private View head() {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(0, 0, 0, dp(4));

        LinearLayout row1 = new LinearLayout(ctx);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);

        TextView dot = new TextView(ctx);
        dot.setText("● ");
        dot.setTextColor(cfg.color);
        dot.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 10));
        row1.addView(dot);

        FitTextView title = new FitTextView(ctx);
        title.setText("内存工具 · " + MemTool.typeName(type));
        title.setTextColor(Ui.text());
        title.setPreferSp(14);
        title.setMinSp(9);
        title.setSingleLine(true);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        row1.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView close = chip("×", false);
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OverlayHost.closeTool();
            }
        });
        row1.addView(close);
        box.addView(row1);

        WrapRow chips = new WrapRow(ctx, dp(6));
        favChip = chip("收藏 0", false);
        favChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                viewMode = viewMode == 1 ? 0 : 1;
                selected.clear();
                rebuildRows();
            }
        });
        chips.addView(favChip);

        frozenChip = chip("冻结 0", false);
        frozenChip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                viewMode = viewMode == 2 ? 0 : 2;
                selected.clear();
                rebuildRows();
            }
        });
        chips.addView(frozenChip);
        box.addView(chips);

        // 按住标题行可以拖动面板
        final View dragArea = row1;
        dragArea.setOnTouchListener(new View.OnTouchListener() {
            private float lastX, lastY;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        lastX = e.getRawX();
                        lastY = e.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = (int) (e.getRawX() - lastX);
                        int dy = (int) (e.getRawY() - lastY);
                        lastX = e.getRawX();
                        lastY = e.getRawY();
                        if (dx != 0 || dy != 0) moveBy(dx, dy);
                        return true;
                }
                return false;
            }
        });
        return box;
    }

    private View chipRow() {
        HorizontalScrollView h = new HorizontalScrollView(ctx);
        h.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 5; i++) {
            final int t = i;
            TextView c = chip(MemTool.typeName(i), false);
            c.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    type = t;
                    ToolState.type = t;
                    selected.clear();
                    refreshAll();
                }
            });
            typeViews.add(c);
            row.addView(c);
        }
        h.addView(row);
        return h;
    }

    private View opRow() {
        HorizontalScrollView h = new HorizontalScrollView(ctx);
        h.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < 8; i++) {
            final int o = i;
            TextView c = chip(MemTool.opName(i), false);
            c.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    op = o;
                    ToolState.op = o;
                    refreshAll();
                }
            });
            opViews.add(c);
            row.addView(c);
        }
        h.addView(row);
        return h;
    }

    private View inputRow() {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, dp(2));

        valueView = new TextView(ctx);
        valueView.setText(inputText.isEmpty() ? "点这里输入数值" : inputText);
        valueView.setTextColor(inputText.isEmpty() ? 0x668FA6BF : Ui.text());
        valueView.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 15));
        valueView.setTypeface(Typeface.MONOSPACE);
        valueView.setBackground(round(Ui.panel(), dp(8), 1, Ui.stroke()));
        valueView.setPadding(dp(10), dp(8), dp(10), dp(8));
        valueView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleKeypad();
            }
        });
        row.addView(valueView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView k = chip("键盘", false);
        k.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleKeypad();
            }
        });
        row.addView(k);
        return row;
    }

    private void toggleKeypad() {
        if (keypad == null) return;
        keypad.setVisibility(keypad.getVisibility() == View.VISIBLE ? View.GONE : View.VISIBLE);
    }

    private View makeKeypad() {
        WrapRow g = new WrapRow(ctx, dp(4));
        g.setPadding(0, dp(4), 0, dp(4));
        String[] keys = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "0", ".", "-", "~", "DEL", "C"};
        for (final String key : keys) {
            FitTextView b = new FitTextView(ctx);
            b.setPreferSp(13);
            b.setMinSp(8);
            b.setSingleLine(true);
            b.setText(key);
            b.setTextColor(Ui.text());
            b.setGravity(Gravity.CENTER);
            b.setBackground(round(Ui.chip(), dp(8), 0, 0));
            b.setLayoutParams(new LinearLayout.LayoutParams(dp(52), dp(34)));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    onKey(key);
                }
            });
            g.addView(b);
        }
        return g;
    }

    private TextView keypadKey(String key) {
        TextView v = new TextView(ctx);
        v.setText(key);
        v.setTextColor(Ui.text());
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 14));
        v.setGravity(Gravity.CENTER);
        v.setBackground(round(Ui.chip(), dp(8), 0, 0));
        return v;
    }

    private void onKey(String key) {
        if ("DEL".equals(key)) {
            if (inputText.length() > 0) inputText = inputText.substring(0, inputText.length() - 1);
        } else if ("C".equals(key)) {
            inputText = "";
        } else {
            if (inputText.length() > 16) return;
            inputText = inputText + key;
        }
        ToolState.valueText = inputText;
        valueView.setText(inputText.isEmpty() ? "点这里输入数值" : inputText);
        valueView.setTextColor(inputText.isEmpty() ? 0x668FA6BF : Ui.text());
    }

    private View actionRow1() {
        HorizontalScrollView h = new HorizontalScrollView(ctx);
        h.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);

        TextView search = chip("搜索", false);
        search.setBackground(round(accent(), dp(18), 0, 0));
        search.setTextColor(Color.WHITE);
        search.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startSearch(false);
            }
        });
        row.addView(search);

        TextView again = chip("再次搜索", false);
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startSearch(true);
            }
        });
        row.addView(again);

        TextView clear = chip("清空", false);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                results = new long[0];
                ToolState.results = results;
                selected.clear();
                refreshAll();
            }
        });
        row.addView(clear);

        TextView selfTest = chip("自检", false);
        selfTest.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                runSelfTest();
            }
        });
        row.addView(selfTest);

        TextView img = chip("图片", false);
        img.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OverlayHost.openImage();
            }
        });
        row.addView(img);
        h.addView(row);
        return h;
    }

    private View actionRow2() {
        HorizontalScrollView h = new HorizontalScrollView(ctx);
        h.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);

        TextView all = chip("全选", false);
        all.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selected.clear();
                for (int i = 0; i < rows.size(); i++) {
                    long a = addrAt(i);
                    if (a != 0) selected.add(a);
                }
                notifyData();
            }
        });
        row.addView(all);

        TextView none = chip("全不选", false);
        none.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                selected.clear();
                notifyData();
            }
        });
        row.addView(none);

        TextView write = chip("写入选中", false);
        write.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                writeSelected();
            }
        });
        row.addView(write);

        TextView freeze = chip("冻结选中", false);
        freeze.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                freezeSelected();
            }
        });
        row.addView(freeze);

        TextView favAdd = chip("收藏选中", false);
        favAdd.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                addFavSelected();
            }
        });
        row.addView(favAdd);

        TextView favDel = chip("取消收藏", false);
        favDel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                removeFavSelected();
            }
        });
        row.addView(favDel);

        TextView unfreeze = chip("解冻", false);
        unfreeze.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                unfreezeSelected();
            }
        });
        row.addView(unfreeze);
        h.addView(row);
        return h;
    }

    /* ---------------- 交互 ---------------- */

    private void startMemLoop() {
        if (memTask != null) return;
        memTask = new Runnable() {
            @Override
            public void run() {
                if (!shown) {
                    memTask = null;
                    return;
                }
                updateMemText();
                ui.postDelayed(this, 2000);
            }
        };
        ui.post(memTask);
    }

    private void stopMemLoop() {
        if (memTask != null) {
            ui.removeCallbacks(memTask);
            memTask = null;
        }
    }

    private void updateMemText() {
        if (memView == null) return;
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            Debug.MemoryInfo mi = null;
            if (am != null) {
                Debug.MemoryInfo[] arr = am.getProcessMemoryInfo(new int[]{android.os.Process.myPid()});
                if (arr != null && arr.length > 0) mi = arr[0];
            }
            Runtime rt = Runtime.getRuntime();
            long javaUsed = (rt.totalMemory() - rt.freeMemory()) >> 20;
            long javaMax = rt.maxMemory() >> 20;
            long sysFree = 0;
            if (am != null) {
                ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
                am.getMemoryInfo(info);
                sysFree = info.availMem >> 20;
            }
            String text;
            if (mi != null) {
                text = String.format(java.util.Locale.US,
                        "进程 %d MB｜Java %d/%d MB｜native %d MB｜系统可用 %d MB",
                        mi.getTotalPss() >> 10, javaUsed, javaMax, mi.nativePss >> 10, sysFree);
            } else {
                text = String.format(java.util.Locale.US,
                        "Java %d/%d MB｜系统可用 %d MB", javaUsed, javaMax, sysFree);
            }
            memView.setText(text);
        } catch (Throwable t) {
            memView.setText("内存读取失败: " + t);
        }
    }

    private void refreshAll() {
        for (int i = 0; i < typeViews.size(); i++) styleChip(typeViews.get(i), i == type);
        for (int i = 0; i < opViews.size(); i++) styleChip(opViews.get(i), i == op);
        rebuildRows();
    }

    /** 重新读值并重建行（较慢，只在搜索/换类型后调用） */
    private void rebuildRows() {
        rows.clear();
        if (viewMode == 2) {
            int i = 0;
            for (Map.Entry<Long, Froze> e : frozen.entrySet()) {
                if (i++ >= 400) break;
                long a = e.getKey();
                Froze f = e.getValue();
                rows.add(String.format(Locale.US, "0x%08X  %s 锁=%s 现=%s", a,
                        MemTool.typeName(f.type), MemTool.formatValue(f.type, f.val),
                        MemTool.readAsString(f.type, a)));
            }
        } else {
            int limit = viewMode == 1 ? favs.size() : Math.min(results.length, 1000);
            for (int i = 0; i < limit; i++) {
                long a = addrAt(i);
                rows.add(String.format(Locale.US, "0x%08X  %s", a, MemTool.readAsString(typeOf(a), a)));
            }
        }
        if (adapter != null) adapter.notifyDataSetChanged();
        updateChips();
    }

    private long addrAt(int i) {
        if (viewMode == 1) return favs.get(i).addr;
        if (viewMode == 2) {
            int k = 0;
            for (Long a : frozen.keySet()) {
                if (k++ == i) return a;
            }
            return 0;
        }
        return results[i];
    }

    private int typeOf(long addr) {
        Froze fr = frozen.get(addr);
        if (fr != null) return fr.type;
        for (Fav f : favs) {
            if (f.addr == addr) return f.type;
        }
        return type;
    }

    private static class Froze {
        final int type;
        final double val;

        Froze(int t, double v) {
            type = t;
            val = v;
        }
    }

    private void updateChips() {
        if (favChip != null) {
            favChip.setText((viewMode == 1 ? "✔ 收藏 " : "收藏 ") + favs.size());
            styleChip(favChip, viewMode == 1);
        }
        if (frozenChip != null) {
            frozenChip.setText((viewMode == 2 ? "✔ 冻结 " : "冻结 ") + frozen.size());
            styleChip(frozenChip, viewMode == 2);
        }
    }

    /* ---------------- 收藏 ---------------- */

    private static class Fav {
        final long addr;
        final int type;

        Fav(long a, int t) {
            addr = a;
            type = t;
        }
    }

    private void addFavSelected() {
        if (selected.isEmpty()) {
            toast("先勾选要收藏的地址");
            return;
        }
        int added = 0;
        for (Long a : selected) {
            if (a == null) continue;
            boolean exists = false;
            for (Fav f : favs) {
                if (f.addr == a) {
                    exists = true;
                    break;
                }
            }
            if (!exists) {
                favs.add(new Fav(a, type));
                added++;
            }
        }
        saveFavs();
        setStatus("已收藏 " + added + " 个（共 " + favs.size() + "）", true);
        rebuildRows();
    }

    private void removeFavSelected() {
        if (selected.isEmpty()) {
            toast("先勾选要取消的地址");
            return;
        }
        int removed = 0;
        for (int i = favs.size() - 1; i >= 0; i--) {
            if (selected.contains(favs.get(i).addr)) {
                favs.remove(i);
                removed++;
            }
        }
        saveFavs();
        setStatus("已取消收藏 " + removed + " 个（共 " + favs.size() + "）", true);
        rebuildRows();
    }

    private File favFile() {
        return new File(ctx.getCacheDir(), "bo_fav.json");
    }

    private void loadFavs() {
        try {
            File f = favFile();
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
            JSONArray arr = new JSONArray(sb.toString());
            favs.clear();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                favs.add(new Fav(o.getLong("a"), o.getInt("t")));
            }
        } catch (Throwable t) {
            Log.i(TAG, "load favs: " + t);
        }
    }

    private void saveFavs() {
        try {
            JSONArray arr = new JSONArray();
            for (Fav f : favs) {
                JSONObject o = new JSONObject();
                o.put("a", String.valueOf(f.addr));
                o.put("t", f.type);
                arr.put(o);
            }
            FileWriter w = new FileWriter(favFile());
            try {
                w.write(arr.toString());
            } finally {
                w.close();
            }
        } catch (Throwable t) {
            Log.i(TAG, "save favs: " + t);
        }
    }

    /** 仅重绘（勾选/冻结状态变化时用，不读内存） */
    private void notifyData() {
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void toggleSelect(long addr) {
        if (selected.contains(addr)) selected.remove(addr);
        else selected.add(addr);
        notifyData();
    }

    private void writeSelected() {
        if (selected.isEmpty()) {
            toast("先在右边勾选要改的地址");
            return;
        }
        double v;
        try {
            v = MemTool.parseValue(type, inputText);
        } catch (Throwable t) {
            toast("数值格式不对");
            return;
        }
        int ok = 0;
        for (Long a : selected) {
            if (a != null && MemTool.writeValue(typeOf(a), a, v)) ok++;
        }
        setStatus("写入 " + ok + "/" + selected.size(), ok > 0);
        rebuildRows();
    }

    private void freezeSelected() {
        if (selected.isEmpty()) {
            toast("先在右边勾选要冻结的地址");
            return;
        }
        int ok = 0;
        for (Long a : selected) {
            if (a == null) continue;
            int t = typeOf(a);
            int size = MemTool.sizeOf(t);
            byte[] b = new byte[size];
            if (Mem.nativeRead(a, b, 0, size) == size) {
                double v = MemTool.decode(java.nio.ByteBuffer.wrap(b)
                        .order(java.nio.ByteOrder.LITTLE_ENDIAN), 0, t);
                frozen.put(a, new Froze(t, v));
                ok++;
            }
        }
        freezeWrites = 0;
        freezeFails = 0;
        startFreezeLoop();
        setStatus("已冻结 " + ok + " 个（共 " + frozen.size() + "），每 80ms 回写一次", true);
        rebuildRows();
    }

    private void unfreezeSelected() {
        if (selected.isEmpty()) {
            toast("先勾选要解冻的地址");
            return;
        }
        for (Long a : selected) frozen.remove(a);
        if (frozen.isEmpty()) stopFreeze();
        setStatus("已解冻选中，剩余冻结 " + frozen.size(), true);
        rebuildRows();
    }

    private void startFreezeLoop() {
        if (freezeTask != null) return;
        freezeTask = new Runnable() {
            @Override
            public void run() {
                for (Map.Entry<Long, Froze> e : frozen.entrySet()) {
                    try {
                        if (MemTool.writeValue(e.getValue().type, e.getKey(), e.getValue().val)) {
                            freezeWrites++;
                        } else {
                            freezeFails++;
                        }
                    } catch (Throwable ignore) {
                        freezeFails++;
                    }
                }
                if (viewMode == 2 && (freezeWrites + freezeFails) % 20 < frozen.size() + 1) {
                    setStatus("冻结 " + frozen.size() + " 项｜回写成功 " + freezeWrites
                            + " 次｜失败 " + freezeFails + " 次", true);
                }
                ui.postDelayed(this, 80);
            }
        };
        ui.post(freezeTask);
    }

    private void stopFreeze() {
        if (freezeTask != null) {
            ui.removeCallbacks(freezeTask);
            freezeTask = null;
        }
    }

    /* ---------------- 搜索 ---------------- */

    private void startSearch(final boolean refine) {
        if (scanning) return;
        if (!Mem.available()) {
            toast("当前设备不支持内存搜索");
            return;
        }
        final double lo;
        final double hi;
        if (MemTool.needValue(op)) {
            try {
                String str = (inputText == null ? "" : inputText).trim();
                if (op == MemTool.OP_RANGE) {
                    int idx = str.indexOf('~');
                    if (idx <= 0 || idx >= str.length() - 1) throw new NumberFormatException("range");
                    lo = MemTool.parseValue(type, str.substring(0, idx));
                    hi = MemTool.parseValue(type, str.substring(idx + 1));
                } else {
                    lo = MemTool.parseValue(type, str);
                    hi = lo;
                }
            } catch (Throwable t) {
                toast(op == MemTool.OP_RANGE ? "区间请用 小~大 的形式" : "数值格式不对");
                return;
            }
        } else {
            lo = 0;
            hi = 0;
        }
        final boolean useRefine = refine || MemTool.isCompare(op);
        if (useRefine && results.length == 0) {
            toast("还没有结果，先做一次精确搜索");
            return;
        }
        scanning = true;
        setStatus(useRefine ? "筛选中…" : "搜索中…", true);
        final int fType = type;
        final int fOp = op;
        final long[] prev = results;
        final double[] prevVals = ToolState.vals;
        final int prevCount = prev.length;
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    MemTool.Progress cb = new MemTool.Progress() {
                        @Override
                        public void onProgress(String msg) {
                            setStatus(msg, true);
                        }
                    };
                    int[] stats = new int[2];
                    final long[] found;
                    final int[] finalStats;
                    final double[] valsOut;
                    if (useRefine) {
                        valsOut = new double[Math.max(prev.length, 1)];
                        found = MemTool.refine(fType, lo, hi, fOp, prev, prevVals, stats, valsOut);
                        finalStats = stats;
                    } else {
                        valsOut = new double[MemTool.LIMIT];
                        found = MemTool.search(fType, lo, hi, fOp, cb, null, MemTool.LIMIT, stats, valsOut);
                        ToolState.lastValue = lo;
                        finalStats = stats;
                    }
                    final double[] finalVals = new double[found.length];
                    System.arraycopy(valsOut, 0, finalVals, 0, Math.min(found.length, valsOut.length));
                    final long[] result = found;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            results = result;
                            ToolState.results = result;
                            ToolState.vals = finalVals;
                            selected.clear();
                            scanning = false;
                            rebuildRows();
                            if (useRefine) {
                                setStatus("筛选（" + MemTool.opName(fOp) + "）：命中 " + result.length
                                        + "（原 " + prevCount + "｜可读 " + finalStats[0]
                                        + "｜未变 " + finalStats[1] + "）", result.length > 0);
                            } else {
                                setStatus("命中 " + result.length + " 个（" + MemTool.opName(fOp)
                                        + "）｜扫描 " + (finalStats[1] >> 20) + " MB / "
                                        + finalStats[0] + " 区间", result.length > 0);
                            }
                        }
                    });
                } catch (Throwable t) {
                    final String m = "搜索失败: " + t;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            scanning = false;
                            setStatus(m, false);
                        }
                    });
                }
            }
        }).start();
    }

    private void runSelfTest() {
        if (scanning) return;
        if (!Mem.available()) {
            toast("没有 native 库");
            return;
        }
        scanning = true;
        setStatus("自检中…", true);
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    long[] holder = new long[]{0x5151DEAD2718L};
                    selfHold = holder;
                    int[] stats = new int[2];
                    final long[] found = MemTool.search(MemTool.T_QWORD, 123400000.0, 123400000.0,
                            MemTool.OP_EQ, null, null, 10, stats, null);
                    final boolean ok = found.length > 0;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            scanning = false;
                            setStatus((ok ? "自检通过：找到 " : "自检失败：") + found.length + " 个（扫描 "
                                    + (stats[1] >> 20) + " MB / " + stats[0] + " 区间）", ok);
                        }
                    });
                } catch (Throwable t) {
                    final String m = "自检异常: " + t;
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            scanning = false;
                            setStatus(m, false);
                        }
                    });
                }
            }
        }).start();
    }

    private long[] selfHold;

    private void setStatus(final String msg, boolean ok) {
        ui.post(new Runnable() {
            @Override
            public void run() {
                if (statusView == null) return;
                statusView.setText(msg);
                boolean bad = msg.contains("失败") || msg.contains("异常") || msg.contains("不对");
                boolean good = msg.contains("命中") || msg.contains("通过") || msg.contains("写入") || msg.contains("冻结");
                statusView.setTextColor(bad ? BAD : (good ? OK : Ui.dim()));
            }
        });
    }

    private void toast(String msg) {
        Log.i(TAG, "toast: " + msg);
        setStatus(msg, false);
    }

    /* ---------------- 样式 ---------------- */

    private void styleChip(TextView tv, boolean selected) {
        tv.setBackground(round(selected ? 0x333B82F6 : Ui.panel(), dp(18), 1, selected ? accent() : Ui.stroke()));
        tv.setTextColor(selected ? Ui.text() : Ui.dim());
    }

    private TextView chip(String text, boolean selected) {
        FitTextView v = new FitTextView(ctx);
        v.setText(text);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 12));
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(8), dp(5), dp(8), dp(6));
        styleChip(v, selected);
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

    private volatile boolean scanning;

    /* ---------------- 列表 ---------------- */

    private class RowAdapter extends BaseAdapter {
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
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(8), dp(8), dp(8), dp(8));

                TextView text = new TextView(ctx);
                text.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 12));
                text.setTypeface(Typeface.MONOSPACE);
                text.setTextColor(Ui.text());
                row.addView(text, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

                TextView check = new TextView(ctx);
                check.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 16));
                check.setGravity(Gravity.CENTER);
                check.setPadding(dp(6), dp(2), dp(6), dp(2));
                check.setBackground(round(Ui.chip(), dp(6), 0, 0));
                row.addView(check, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                row.setTag(new Object[]{text, check});
            }

            if (position < 0 || position >= rows.size()) return row;
            if (viewMode == 0 && position >= results.length) return row;
            if (viewMode == 1 && position >= favs.size()) return row;
            if (viewMode == 2 && position >= frozen.size()) return row;
            Object[] tags = (Object[]) row.getTag();
            TextView text = (TextView) tags[0];
            TextView check = (TextView) tags[1];
            long addr = addrAt(position);
            boolean sel = selected.contains(addr);
            boolean frz = frozen.containsKey(addr);

            text.setText((frz ? "❄ " : "") + rows.get(position));
            check.setText(sel ? "☑" : "☐");
            check.setTextColor(sel ? accent() : Ui.dim());
            row.setBackgroundColor(position % 2 == 0 ? Ui.panel() : Ui.panelAlt());
            return row;
        }
    }
}
