package com.inject;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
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
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** 独立的「内存图片」悬浮窗：扫本进程内存里的编码图片并显示缩略图。 */
final class ImageWindow {
    private static final String TAG = "BOInject";

    private final Context ctx;
    private final WindowManager wm;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private WindowManager.LayoutParams lp;
    private boolean builtLand;
    private LinearLayout listParent;
    private LinearLayout root;
    private GridView grid;
    private TextView status;
    private FrameLayout previewBox;
    private ImageView previewImage;
    private LinearLayout listBox;
    private final ArrayList<ImageScanner.Shot> shots = new ArrayList<ImageScanner.Shot>();
    private final java.util.HashSet<Long> keys = new java.util.HashSet<Long>();
    private ShotAdapter adapter;
    private boolean shown;
    private volatile boolean scanning;
    private ImageScanner.Shot previewShot;

    ImageWindow(Context ctx) {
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
        if (shots.isEmpty()) startScan();
        else refresh();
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

    /* ---------------- 界面 ---------------- */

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
        title.setText("内存图片");
        title.setTextColor(Ui.text());
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 15));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView again = chip("刷新");
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startScan();
            }
        });
        head.addView(again);

        TextView saveAll = chip("全存");
        saveAll.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                saveAll();
            }
        });
        head.addView(saveAll);

        TextView diag = chip("诊断");
        diag.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showDiag();
            }
        });
        head.addView(diag);

        TextView close = chip("×");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OverlayHost.closeImage();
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
        status.setText("准备扫描…");
        status.setTextColor(Ui.dim());
        status.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        status.setPadding(dp(2), dp(2), 0, dp(4));
        content.addView(status);

        listBox = new LinearLayout(ctx);
        listBox.setOrientation(LinearLayout.VERTICAL);

        grid = new GridView(ctx);
        grid.setNumColumns(3);
        grid.setHorizontalSpacing(dp(6));
        grid.setVerticalSpacing(dp(6));
        grid.setStretchMode(GridView.STRETCH_COLUMN_WIDTH);
        if (!Bg.available(ctx)) grid.setBackgroundColor(Ui.panel());
        grid.setPadding(dp(4), dp(4), dp(4), dp(4));
        adapter = new ShotAdapter();
        grid.setAdapter(adapter);
        grid.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < shots.size()) showPreview(shots.get(position));
            }
        });
        listBox.addView(grid, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        listParent.addView(listBox,  new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        previewBox = new FrameLayout(ctx);
        previewBox.setVisibility(View.GONE);
        previewImage = new ImageView(ctx);
        previewImage.setScaleType(ImageView.ScaleType.FIT_CENTER);
        previewBox.addView(previewImage, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout previewBar = new LinearLayout(ctx);
        previewBar.setOrientation(LinearLayout.HORIZONTAL);
        FrameLayout.LayoutParams barLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barLp.gravity = Gravity.BOTTOM | Gravity.START;
        barLp.setMargins(dp(8), 0, 0, dp(8));

        TextView back = chip("返回列表");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                previewBox.setVisibility(View.GONE);
                listBox.setVisibility(View.VISIBLE);
            }
        });
        previewBar.addView(back);

        TextView save = chip("保存这张");
        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                savePreview();
            }
        });
        previewBar.addView(save);
        previewBox.addView(previewBar, barLp);
        listParent.addView(previewBox,  new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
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

    private void showPreview(ImageScanner.Shot s) {
        previewShot = s;
        previewImage.setImageBitmap(s.bmp);
        listBox.setVisibility(View.GONE);
        previewBox.setVisibility(View.VISIBLE);
        status.setText(s.w + "×" + s.h + " @ 0x" + Long.toHexString(s.addr).toUpperCase());
    }

    private void showDiag() {
        StringBuilder sb = new StringBuilder();
        sb.append("候选 ").append(ImageScanner.DEBUG.size()).append(" 条：\n");
        int n = Math.min(ImageScanner.DEBUG.size(), 80);
        for (int i = 0; i < n; i++) sb.append(ImageScanner.DEBUG.get(i)).append('\n');
        android.widget.TextView tv = new android.widget.TextView(ctx);
        tv.setText(sb.toString());
        tv.setTextColor(Ui.text());
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        tv.setTypeface(android.graphics.Typeface.MONOSPACE);
        tv.setPadding(dp(6), dp(6), dp(6), dp(6));
        tv.setBackgroundColor(Ui.panel());
        android.widget.ScrollView sv = new android.widget.ScrollView(ctx);
        sv.addView(tv);
        listBox.removeAllViews();
        listBox.addView(sv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        TextView back = chip("返回列表");
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listBox.removeAllViews();
                listBox.addView(grid, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
                status.setText("共 " + shots.size() + " 张");
            }
        });
        listBox.addView(back);
        status.setText("诊断：候选 " + ImageScanner.DEBUG.size() + " 条");
    }

    private void refresh() {
        adapter.notifyDataSetChanged();
        status.setText("共 " + shots.size() + " 张（内存里的编码图片）");
    }

    /* ---------------- 保存 ---------------- */

    private byte[] readEncoded(ImageScanner.Shot s) {
        if (s.encLen <= 0) {
            try {
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                s.bmp.compress(Bitmap.CompressFormat.PNG, 100, bos);
                return bos.toByteArray();
            } catch (Throwable t) {
                return null;
            }
        }
        int len = s.encLen;
        if (len > (16 << 20)) len = 16 << 20;
        byte[] buf = new byte[len];
        int n = Mem.nativeRead(s.addr, buf, 0, len);
        if (n <= 0) return null;
        if (n < len) {
            byte[] cut = new byte[n];
            System.arraycopy(buf, 0, cut, 0, n);
            return cut;
        }
        return buf;
    }

    private void savePreview() {
        final ImageScanner.Shot s = previewShot;
        if (s == null) {
            status.setText("先点一张图再保存");
            return;
        }
        status.setText("保存中…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                final byte[] data = readEncoded(s);
                final String where = data == null ? null : ImageSaver.save(ctx, data,
                        "bo_" + System.currentTimeMillis() + s.ext, s.mime);
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        status.setText(where != null ? "已保存到 " + where
                                : "保存失败（地址可能已失效，试试刷新后重扫）");
                    }
                });
            }
        }).start();
    }

    private void saveAll() {
        if (shots.isEmpty()) {
            status.setText("还没有图片");
            return;
        }
        status.setText("保存中…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                int ok = 0;
                int total = Math.min(shots.size(), 60);
                for (int i = 0; i < total; i++) {
                    ImageScanner.Shot s = shots.get(i);
                    byte[] data = readEncoded(s);
                    if (data == null) continue;
                    if (ImageSaver.save(ctx, data, "bo_" + System.currentTimeMillis() + "_" + i + s.ext, s.mime) != null) {
                        ok++;
                    }
                }
                final String msg = "已保存 " + ok + "/" + total + " 张到 相册/BOInject";
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        status.setText(msg);
                    }
                });
            }
        }).start();
    }

    /* ---------------- 扫描 ---------------- */

    private void startScan() {
        if (scanning) return;
        if (!Mem.available()) {
            status.setText("native 库不可用（仅 arm64 支持）");
            return;
        }
        scanning = true;
        shots.clear();
        keys.clear();
        int fromView = 0;
        try {
            java.util.List<ImageScanner.Shot> v = ImageScanner.fromViews(OverlayHost.currentActivity());
            for (ImageScanner.Shot sh : v) {
                long k = ImageScanner.keyOf(sh.bmp, sh.w, sh.h);
                if (keys.contains(k)) continue;
                keys.add(k);
                shots.add(sh);
                fromView++;
            }
        } catch (Throwable t) {
            Log.i(TAG, "views: " + t);
        }
        adapter.notifyDataSetChanged();
        status.setText("界面 " + fromView + " 张，扫描内存中…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                ImageScanner.Result found = null;
                try {
                    found = ImageScanner.scan(new ImageScanner.Progress() {
                        @Override
                        public void onProgress(String msg) {
                            final String m = msg;
                            ui.post(new Runnable() {
                                @Override
                                public void run() {
                                    status.setText(m);
                                }
                            });
                        }
                    });
                } catch (Throwable t) {
                    Log.e(TAG, "scan failed", t);
                }
                final ImageScanner.Result result = found;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        scanning = false;
                        if (result == null) {
                            status.setText("扫描失败");
                            return;
                        }
                        int added = 0;
                        for (ImageScanner.Shot sh : result.shots) {
                            long k = ImageScanner.keyOf(sh.bmp, sh.w, sh.h);
                            if (keys.contains(k)) continue;
                            keys.add(k);
                            shots.add(sh);
                            added++;
                        }
                        adapter.notifyDataSetChanged();
                        status.setText("共 " + shots.size() + " 张（界面 + 内存新增 " + added
                                + "）｜候选 " + result.candidates + "｜扫描 " + (result.scanned >> 20)
                                + " MB（点缩略图可放大）");
                    }
                });
            }
        }).start();
    }

    /* ---------------- 适配器 ---------------- */

    private class ShotAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return shots.size();
        }

        @Override
        public Object getItem(int position) {
            return shots.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            ImageView iv;
            if (convertView instanceof ImageView) {
                iv = (ImageView) convertView;
            } else {
                iv = new ImageView(ctx);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setBackgroundColor(Ui.chip());
                iv.setLayoutParams(new GridView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(96)));
            }
            if (position >= 0 && position < shots.size()) {
                iv.setImageBitmap(shots.get(position).bmp);
            }
            return iv;
        }
    }
}
