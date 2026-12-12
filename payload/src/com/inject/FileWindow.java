package com.inject;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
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

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** 独立悬浮窗：查看本进程打开的文件、映射的文件、App 目录，并可预览内容。 */
final class FileWindow {
    private static final String TAG = "BOInject";

    private final Context ctx;
    private final WindowManager wm;
    private final Handler ui = new Handler(Looper.getMainLooper());

    private WindowManager.LayoutParams lp;
    private boolean builtLand;
    private LinearLayout listParent;
    private LinearLayout root;
    private TextView status;
    private ListView list;
    private ScrollView detail;
    private TextView detailText;
    private Adapter adapter;
    private final List<FileScanner.Item> rows = new ArrayList<FileScanner.Item>();
    private int mode; // 0=打开的文件 1=内存映射 2=应用目录
    private File currentDir;
    private String filter = "";
    private android.widget.EditText pathInput;
    private android.widget.EditText searchInput;
    private boolean editing;
    private android.widget.EditText editInput;
    private boolean shown;
    private FileScanner.Item current;
    private final ArrayList<TextView> modeChips = new ArrayList<TextView>();

    FileWindow(Context ctx) {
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
        title.setText("文件");
        title.setTextColor(Ui.text());
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 15));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView all = chip("全部导出");
        all.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exportAll();
            }
        });
        head.addView(all);

        TextView up = chip("上级目录");
        up.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                goUp();
            }
        });
        head.addView(up);
        TextView close = chip("×");
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                OverlayHost.closeFiles();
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

        LinearLayout tabs = new LinearLayout(ctx);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        String[] names = {"打开的文件", "内存映射", "应用目录", "目录浏览"};
        for (int i = 0; i < names.length; i++) {
            final int idx = i;
            TextView c = chip(names[i]);
            c.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mode = idx;
                    currentDir = null;
                    refresh();
                }
            });
            modeChips.add(c);
            tabs.addView(c);
        }
        WrapRow tabsWrap = new WrapRow(ctx, dp(6));
        while (tabs.getChildCount() > 0) {
            View c0 = tabs.getChildAt(0);
            tabs.removeViewAt(0);
            tabsWrap.addView(c0);
        }
        content.addView(tabsWrap);

        WrapRow nav = new WrapRow(ctx, dp(6));
        pathInput = new android.widget.EditText(ctx);
        pathInput.setHint("目录路径（回车跳转）");
        pathInput.setTextColor(Ui.text());
        pathInput.setHintTextColor(Ui.dim());
        pathInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        pathInput.setSingleLine(true);
        pathInput.setBackground(round(Ui.chip(), dp(14), 1, Ui.stroke()));
        pathInput.setPadding(dp(10), dp(6), dp(10), dp(6));
        pathInput.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                setInputFocus(hasFocus);
            }
        });
        pathInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent e) {
                jumpPath();
                return true;
            }
        });
        nav.addView(pathInput);
        searchInput = new android.widget.EditText(ctx);
        searchInput.setHint("搜索文件名");
        searchInput.setTextColor(Ui.text());
        searchInput.setTextColor(Ui.text());
        searchInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
        searchInput.setSingleLine(true);
        searchInput.setBackground(round(Ui.chip(), dp(14), 1, Ui.stroke()));
        searchInput.setPadding(dp(10), dp(6), dp(10), dp(6));
        searchInput.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                setInputFocus(hasFocus);
            }
        });
        searchInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                filter = s.toString();
                if (mode >= 2) refresh();
            }
        });
        nav.addView(searchInput);
        content.addView(nav);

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
                if (position >= 0 && position < rows.size()) open(rows.get(position));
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

        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        TextView export = chip("导出到下载");
        export.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                exportCurrent();
            }
        });
        bar.addView(export);

        TextView copyPath = chip("复制路径");
        copyPath.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                copyPath();
            }
        });
        bar.addView(copyPath);

        TextView editBtn = chip("编辑");
        editBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                toggleEdit();
            }
        });
        bar.addView(editBtn);

        TextView delBtn = chip("删除");
        delBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                deleteCurrent();
            }
        });
        bar.addView(delBtn);
        content.addView(bar);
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
        for (int i = 0; i < modeChips.size(); i++) {
            TextView c = modeChips.get(i);
            boolean sel = i == mode;
            c.setBackground(round(sel ? 0x333B82F6 : Ui.chip(), dp(16), 1, sel ? 0xFF3B82F6 : 0));
            c.setTextColor(sel ? Ui.text() : Ui.dim());
        }
        rows.clear();
        try {
            if (mode == 0) {
                rows.addAll(FileScanner.openFiles());
                status.setText("打开的文件 " + rows.size() + " 个（fd）");
            } else if (mode == 1) {
                rows.addAll(FileScanner.mappedFiles());
                status.setText("映射进内存的文件 " + rows.size() + " 个");
            } else {
                if (currentDir == null) {
                    if (mode == 2) {
                        rows.addAll(FileScanner.appDirs(ctx));
                    } else {
                        currentDir = ctx.getDataDir();
                    }
                    rows.addAll(FileScanner.listDir(currentDir == null ? ctx.getFilesDir() : currentDir, filter));
                    status.setText("目录浏览（输入路径跳转 / 搜索过滤）");
                } else {
                    rows.addAll(FileScanner.listDir(currentDir, filter));
                    status.setText(currentDir.getAbsolutePath() + (filter.isEmpty() ? "" : "  过滤:" + filter));
                }
            }
        } catch (Throwable t) {
            status.setText("读取失败: " + t);
        }
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void deleteCurrent() {
        if (current == null) {
            status.setText("请先选一个文件");
            return;
        }
        File f = new File(current.path);
        String data = ctx.getDataDir() == null ? "" : ctx.getDataDir().getAbsolutePath();
        if (!f.getAbsolutePath().startsWith(data)
                || f.getAbsolutePath().equals(data)) {
            status.setText("只能删除本应用数据目录内的文件");
            return;
        }
        boolean ok = FileScanner.deleteFile(f);
        status.setText(ok ? "已删除: " + f.getName() : "删除失败");
        if (ok) {
            current = null;
            detail.setVisibility(View.GONE);
            list.setVisibility(View.VISIBLE);
            refresh();
        }
    }

    private void toggleEdit() {
        if (current == null) {
            status.setText("请先选一个文件");
            return;
        }
        File f = new File(current.path);
        if (!f.isFile()) {
            status.setText("只能编辑文件");
            return;
        }
        String data = ctx.getDataDir() == null ? "" : ctx.getDataDir().getAbsolutePath();
        if (!f.getAbsolutePath().startsWith(data)) {
            status.setText("只能编辑本应用数据目录内的文件");
            return;
        }
        if (editing) {
            boolean ok = FileScanner.writeText(f, editInput.getText().toString());
            status.setText(ok ? "已保存: " + f.getName() : "保存失败");
            editing = false;
            editInput.setVisibility(View.GONE);
            detailText.setVisibility(View.VISIBLE);
            open(current);
        } else {
            String text = FileScanner.readText(f);
            if (text.startsWith("<")) {
                status.setText(text);
                return;
            }
            editing = true;
            if (editInput == null) {
                editInput = new android.widget.EditText(ctx);
                editInput.setTextColor(Ui.text());
                editInput.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 11));
                editInput.setGravity(android.view.Gravity.TOP);
                detail.addView(editInput, new ScrollView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            editInput.setText(text);
            editInput.setVisibility(View.VISIBLE);
            detailText.setVisibility(View.GONE);
            status.setText("编辑中，再点「编辑」保存");
        }
    }

    private void setInputFocus(boolean focus) {
        if (lp == null) return;
        try {
            lp.flags = focus
                    ? (WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
                    : (WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                            | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
            wm.updateViewLayout(root, lp);
        } catch (Throwable ignore) {
        }
    }

    private void jumpPath() {
        if (mode < 2) {
            status.setText("请先切到目录浏览");
            return;
        }
        String p = pathInput.getText().toString().trim();
        if (p.isEmpty()) {
            status.setText("请输入目录路径");
            return;
        }
        File f = new File(p);
        if (!f.exists() || !f.isDirectory()) {
            status.setText("目录不存在: " + p);
            return;
        }
        currentDir = f;
        filter = "";
        searchInput.setText("");
        refresh();
    }

    private void goUp() {
        if (detail != null && detail.getVisibility() == View.VISIBLE) {
            detail.setVisibility(View.GONE);
            list.setVisibility(View.VISIBLE);
            current = null;
            editing = false;
            setInputFocus(false);
            return;
        }
        if (editing) {
            editing = false;
            setInputFocus(false);
            refresh();
            return;
        }
        if (mode < 2) {
            status.setText("只有目录模式可以用上级目录");
            return;
        }
        if (currentDir == null) {
            return;
        }
        File parent = currentDir.getParentFile();
        String data = ctx.getDataDir() == null ? "" : ctx.getDataDir().getAbsolutePath();
        if (parent == null || !currentDir.getAbsolutePath().startsWith(data)
                || !parent.getAbsolutePath().startsWith(data)) {
            currentDir = null;
        } else {
            currentDir = parent;
        }
        refresh();
    }

    private void open(FileScanner.Item item) {
        if (mode >= 2 && item.note != null && item.note.equals("目录")) {
            File dir = new File(item.path);
            if (dir.isDirectory()) {
                currentDir = dir;
                refresh();
                return;
            }
        }
        File f = new File(item.path);
        StringBuilder sb = new StringBuilder();
        sb.append(item.path).append("\n\n");
        try {
            sb.append("大小: ").append(FileScanner.human(FileScanner.sizeOf(f)))
                    .append("    ").append(f.isDirectory() ? "目录" : "文件").append("\n\n");
        } catch (Throwable ignore) {
        }
        String preview = FileScanner.preview(f);
        if (preview != null) {
            sb.append("—— 内容预览（最多 8KB）——\n").append(preview);
        } else {
            sb.append("(无法读取内容，可能不存在或没有权限)");
        }
        current = item;
        detailText.setText(sb.toString());
        list.setVisibility(View.GONE);
        detail.setVisibility(View.VISIBLE);
        detail.scrollTo(0, 0);
    }

    /* ---------------- 文件类型图标 ---------------- */

    private static final int K_FOLDER = 0, K_FILE = 1, K_APK = 2, K_IMG = 3, K_TXT = 4,
            K_SO = 5, K_DEX = 6, K_ZIP = 7, K_AUDIO = 8, K_VIDEO = 9, K_DB = 10, K_XML = 11;

    private static int kindOf(String name, boolean dir) {
        if (dir) return K_FOLDER;
        String n = name == null ? "" : name.toLowerCase(java.util.Locale.US);
        int dot = n.lastIndexOf('.');
        String ext = dot > 0 ? n.substring(dot + 1) : "";
        switch (ext) {
            case "apk": case "apks": return K_APK;
            case "png": case "jpg": case "jpeg": case "webp": case "gif":
            case "bmp": case "heic": return K_IMG;
            case "txt": case "md": case "log": case "csv": return K_TXT;
            case "so": return K_SO;
            case "dex": case "oat": case "vdex": return K_DEX;
            case "zip": case "jar": case "7z": case "gz": case "tar": case "xz": return K_ZIP;
            case "mp3": case "wav": case "ogg": case "m4a": case "aac": case "flac": return K_AUDIO;
            case "mp4": case "mkv": case "avi": case "3gp": case "webm": return K_VIDEO;
            case "db": case "sqlite": case "sqlite3": return K_DB;
            case "xml": case "json": case "plist": case "conf": case "properties": return K_XML;
            default: return K_FILE;
        }
    }

    private int colorOf(int k) {
        switch (k) {
            case K_FOLDER: return 0xFF3F3F46;
            case K_APK: return 0xFF21965B;
            case K_IMG: return 0xFFE0574A;
            case K_TXT: return 0xFF3B82F6;
            case K_SO: return 0xFF7C5CFF;
            case K_DEX: return 0xFF5B5BD6;
            case K_ZIP: return 0xFFD9A441;
            case K_AUDIO: return 0xFF14B8A6;
            case K_VIDEO: return 0xFFEC4899;
            case K_DB: return 0xFF0EA5E9;
            case K_XML: return 0xFF64748B;
            default: return 0xFF4B5563;
        }
    }

    /** 列表左侧图标：圆角方块 + 按类型画的白字形 */
    private class RowIcon extends View {
        int kind = K_FILE;

        RowIcon(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            float r = dp(12);
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setColor(colorOf(kind));
            canvas.drawRoundRect(new RectF(0, 0, w, h), r, r, bg);

            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(0xFFFFFFFF);
            float cx = w / 2f, cy = h / 2f;
            float u = w / 44f;   // 以 44dp 为基准缩放

            switch (kind) {
                case K_FOLDER: {
                    float fw = 24 * u, fh = 16 * u;
                    float left = cx - fw / 2, top = cy - fh / 2 + 2 * u;
                    canvas.drawRoundRect(new RectF(left, top - 4 * u, left + 11 * u, top + 1 * u), 2 * u, 2 * u, p);
                    canvas.drawRoundRect(new RectF(left, top, left + fw, top + fh), 3 * u, 3 * u, p);
                    break;
                }
                case K_IMG: {
                    canvas.drawRoundRect(new RectF(cx - 11 * u, cy - 9 * u, cx + 11 * u, cy + 9 * u), 2.5f * u, 2.5f * u, p);
                    Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
                    cut.setColor(colorOf(kind));
                    canvas.drawCircle(cx - 5 * u, cy - 4 * u, 2.6f * u, cut);
                    Path tri = new Path();
                    tri.moveTo(cx + 8 * u, cy + 7 * u);
                    tri.lineTo(cx, cy - 1 * u);
                    tri.lineTo(cx - 8 * u, cy + 7 * u);
                    tri.close();
                    canvas.drawPath(tri, cut);
                    break;
                }
                case K_SO:
                case K_DEX: {
                    canvas.drawRoundRect(new RectF(cx - 7 * u, cy - 7 * u, cx + 7 * u, cy + 7 * u), 2 * u, 2 * u, p);
                    for (int i = -1; i <= 1; i++) {
                        float off = i * 4 * u;
                        canvas.drawRect(cx + off - 1 * u, cy - 11 * u, cx + off + 1 * u, cy - 7 * u, p);
                        canvas.drawRect(cx + off - 1 * u, cy + 7 * u, cx + off + 1 * u, cy + 11 * u, p);
                        canvas.drawRect(cx - 11 * u, cy + off - 1 * u, cx - 7 * u, cy + off + 1 * u, p);
                        canvas.drawRect(cx + 7 * u, cy + off - 1 * u, cx + 11 * u, cy + off + 1 * u, p);
                    }
                    break;
                }
                case K_APK: {
                    canvas.drawRoundRect(new RectF(cx - 10 * u, cy - 8 * u, cx + 10 * u, cy + 9 * u), 2.5f * u, 2.5f * u, p);
                    Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
                    cut.setColor(colorOf(kind));
                    for (int i = -1; i <= 1; i++) {
                        canvas.drawCircle(cx + i * 5 * u, cy - 2 * u, 1.8f * u, cut);
                    }
                    break;
                }
            case K_ZIP: {
                canvas.drawRoundRect(new RectF(cx - 9 * u, cy - 10 * u, cx + 9 * u, cy + 10 * u), 2.5f * u, 2.5f * u, p);
                Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
                cut.setColor(colorOf(kind));
                for (int i = 0; i < 4; i++) {
                    canvas.drawRect(cx - 1.2f * u, cy - 8 * u + i * 4 * u, cx + 1.2f * u, cy - 5 * u + i * 4 * u, cut);
                }
                break;
            }
            case K_AUDIO: {
                canvas.drawOval(new RectF(cx - 7 * u, cy + 1 * u, cx + 1 * u, cy + 8 * u), p);
                canvas.drawRect(cx - 1 * u, cy - 8 * u, cx + 1.5f * u, cy + 5 * u, p);
                Path flag = new Path();
                flag.moveTo(cx + 1.5f * u, cy - 8 * u);
                flag.lineTo(cx + 9 * u, cy - 5 * u);
                flag.lineTo(cx + 1.5f * u, cy - 1 * u);
                flag.close();
                canvas.drawPath(flag, p);
                break;
            }
            case K_VIDEO: {
                canvas.drawRoundRect(new RectF(cx - 11 * u, cy - 8 * u, cx + 11 * u, cy + 8 * u), 2.5f * u, 2.5f * u, p);
                Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
                cut.setColor(colorOf(kind));
                Path tri = new Path();
                tri.moveTo(cx - 3 * u, cy - 5 * u);
                tri.lineTo(cx + 5 * u, cy);
                tri.lineTo(cx - 3 * u, cy + 5 * u);
                tri.close();
                canvas.drawPath(tri, cut);
                break;
            }
            case K_DB: {
                canvas.drawOval(new RectF(cx - 9 * u, cy - 11 * u, cx + 9 * u, cy - 5 * u), p);
                canvas.drawRect(cx - 9 * u, cy - 8 * u, cx + 9 * u, cy + 8 * u, p);
                canvas.drawOval(new RectF(cx - 9 * u, cy + 5 * u, cx + 9 * u, cy + 11 * u), p);
                Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
                cut.setColor(colorOf(kind));
                canvas.drawOval(new RectF(cx - 5 * u, cy + 7 * u, cx + 5 * u, cy + 9.5f * u), cut);
                break;
            }
            case K_TXT: {
                canvas.drawRoundRect(new RectF(cx - 8 * u, cy - 10 * u, cx + 8 * u, cy + 10 * u), 2 * u, 2 * u, p);
                Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
                cut.setColor(colorOf(kind));
                for (int i = 0; i < 3; i++) {
                    canvas.drawRect(cx - 5 * u, cy - 5 * u + i * 4 * u, cx + 5 * u, cy - 3 * u + i * 4 * u, cut);
                }
                break;
            }
            case K_XML: {
                canvas.drawRoundRect(new RectF(cx - 8 * u, cy - 10 * u, cx + 8 * u, cy + 10 * u), 2 * u, 2 * u, p);
                Paint cut = new Paint(Paint.ANTI_ALIAS_FLAG);
                cut.setColor(colorOf(kind));
                cut.setStrokeWidth(1.6f * u);
                cut.setStyle(Paint.Style.STROKE);
                Path l = new Path();
                l.moveTo(cx - 4 * u, cy - 4 * u);
                l.lineTo(cx - 7 * u, cy);
                l.lineTo(cx - 4 * u, cy + 4 * u);
                Path rp = new Path();
                rp.moveTo(cx + 4 * u, cy - 4 * u);
                rp.lineTo(cx + 7 * u, cy);
                rp.lineTo(cx + 4 * u, cy + 4 * u);
                canvas.drawPath(l, cut);
                canvas.drawPath(rp, cut);
                break;
            }
            default: {   // 普通文件：文档 + 折角
                float fw = 15 * u, fh = 20 * u;
                float left = cx - fw / 2, top = cy - fh / 2;
                canvas.drawRoundRect(new RectF(left, top, left + fw, top + fh), 2.5f * u, 2.5f * u, p);
                Paint cut2 = new Paint(Paint.ANTI_ALIAS_FLAG);
                cut2.setColor(colorOf(kind));
                Path fold = new Path();
                fold.moveTo(left + fw - 6 * u, top);
                fold.lineTo(left + fw, top + 6 * u);
                fold.lineTo(left + fw - 6 * u, top + 6 * u);
                fold.close();
                canvas.drawPath(fold, cut2);
                break;
            }
            }
        }
    }

    private String timeOf(String path) {
        try {
            long t = new File(path).lastModified();
            if (t <= 0) return "";
            return new java.text.SimpleDateFormat("yy-MM-dd HH:mm", java.util.Locale.US).format(new java.util.Date(t));
        } catch (Throwable ignore) {
            return "";
        }
    }

    private void exportAll() {
        if (rows.isEmpty()) {
            status.setText("列表是空的");
            return;
        }
        status.setText("批量导出中…");
        final ArrayList<FileScanner.Item> snapshot = new ArrayList<FileScanner.Item>(rows);
        new Thread(new Runnable() {
            @Override
            public void run() {
                int ok = 0;
                int skipped = 0;
                long total = 0;
                int handled = 0;
                for (FileScanner.Item it : snapshot) {
                    if (handled >= 30) break;
                    File f = new File(it.path);
                    if (!f.isFile()) continue;
                    if (it.size > 32L * 1024 * 1024 || total > 150L * 1024 * 1024) {
                        skipped++;
                        continue;
                    }
                    handled++;
                    String where = FileSaver.save(ctx, it.path, f.getName());
                    if (where != null) {
                        ok++;
                        total += it.size;
                    } else {
                        skipped++;
                    }
                    final String msg = "批量导出 " + ok + " 个（跳过 " + skipped + "）…";
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            status.setText(msg);
                        }
                    });
                }
                final String done = "批量导出完成：成功 " + ok + " 个，跳过 " + skipped + " 个";
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        status.setText(done);
                    }
                });
            }
        }).start();
    }

    private void exportCurrent() {
        final FileScanner.Item item = current;
        if (item == null) {
            status.setText("先选一个文件");
            return;
        }
        final File f = new File(item.path);
        if (!f.isFile()) {
            status.setText("只能导出文件，不能导出目录");
            return;
        }
        status.setText("导出中… " + f.getName());
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String where = FileSaver.save(ctx, item.path, f.getName());
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        status.setText(where != null
                                ? "已导出到 " + where
                                : "导出失败（没权限读取或文件已不存在）");
                    }
                });
            }
        }).start();
    }

    private void copyPath() {
        if (current == null) {
            status.setText("先选一个文件");
            return;
        }
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    ctx.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("path", current.path));
                status.setText("路径已复制");
            }
        } catch (Throwable t) {
            status.setText("复制失败: " + t);
        }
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
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(6), dp(9), dp(6), dp(9));

                RowIcon icon = new RowIcon(ctx);
                row.addView(icon, new LinearLayout.LayoutParams(dp(44), dp(44)));

                LinearLayout texts = new LinearLayout(ctx);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.setPadding(dp(14), 0, 0, 0);
                TextView title = new TextView(ctx);
                title.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 16));
                title.setTextColor(Ui.text());
                title.setSingleLine(true);
                title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
                texts.addView(title);
                TextView sub = new TextView(ctx);
                sub.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(ctx, 12));
                sub.setTextColor(Ui.dim());
                sub.setSingleLine(true);
                texts.addView(sub);
                row.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                row.setTag(new Object[]{title, sub, icon});
            }
            if (position < 0 || position >= rows.size()) return row;
            Object[] tags = (Object[]) row.getTag();
            FileScanner.Item it = rows.get(position);
            TextView title = (TextView) tags[0];
            TextView sub = (TextView) tags[1];
            RowIcon icon = (RowIcon) tags[2];

            File f = new File(it.path);
            String name = f.getName();
            boolean isDir = it.note != null && it.note.equals("目录");
            if (name == null || name.isEmpty()) name = it.path;
            icon.kind = kindOf(name, isDir);
            icon.invalidate();
            title.setText(name);

            String time = timeOf(it.path);
            StringBuilder sb = new StringBuilder();
            if (!time.isEmpty()) sb.append(time);
            if (it.note != null && !it.note.equals("目录") && !it.note.equals("文件")) {
                if (sb.length() > 0) sb.append("  ·  ");
                sb.append(it.note);
            } else {
                if (sb.length() > 0) sb.append("  ·  ");
                sb.append(FileScanner.human(it.size));
            }
            sub.setText(sb.length() == 0 ? it.path : sb.toString());
            row.setBackgroundColor(Ui.panel());
            return row;
        }
    }
}
