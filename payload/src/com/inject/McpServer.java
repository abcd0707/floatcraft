package com.inject;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.io.File;
import android.os.Debug;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.net.NetworkInterface;
import java.util.Enumeration;

/**
 * 内置 MCP Server（Streamable HTTP / JSON-RPC 2.0）。
 * 绑定 0.0.0.0，无 token —— 同网段可直连，仅供授权调试使用。
 */
public final class McpServer {
    private static final String TAG = "BOInject";
    private static final int PORT = 8899;

    private static ServerSocket server;
    private static Thread acceptThread;
    private static Context app;


    private static long[] lastAddrs = new long[0];
    private static double[] lastVals = new double[0];
    private static final Map<Long, double[]> frozen = new LinkedHashMap<Long, double[]>();
    private static Handler ui;
    private static Runnable freezeTask;
    private static final java.util.List<String> crashes =
            java.util.Collections.synchronizedList(new java.util.ArrayList<String>());

    private McpServer() {
    }

    public static void start(Context ctx) {
        app = ctx.getApplicationContext() != null ? ctx.getApplicationContext() : ctx;
        ui = new Handler(Looper.getMainLooper());
        if (acceptThread != null) return;
        installCrashHandler();
        requestNotificationPermission();
        showNotification();
        acceptThread = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    server = new ServerSocket();
                    server.setReuseAddress(true);
                    server.bind(new InetSocketAddress("0.0.0.0", PORT));
                    Log.i(TAG, "MCP listening on 0.0.0.0:" + PORT);
                    while (!server.isClosed()) {
                        Socket s = server.accept();
                        new Thread(new Serve(s)).start();
                    }
                } catch (Throwable t) {
                    Log.e(TAG, "MCP server failed", t);
                }
            }
        }, "bo-mcp");
        acceptThread.setDaemon(true);
        acceptThread.start();
    }

    /** Android 13+ 需要运行时申请通知权限（有 Activity 时再弹） */
    private static void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33) return;
        try {
            if (app.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) return;
        } catch (Throwable ignore) {
        }
        ui.postDelayed(new Runnable() {
            int tries;

            @Override
            public void run() {
                try {
                    if (app.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                            == android.content.pm.PackageManager.PERMISSION_GRANTED) return;
                    android.app.Activity a = OverlayHost.currentActivity();
                    if (a != null) {
                        a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 8899);
                        return;
                    }
                    if (tries++ < 30) ui.postDelayed(this, 500);
                } catch (Throwable ignore) {
                }
            }
        }, 500);
    }

    private static void showNotification() {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager)
                    app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            String channel = "bo_mcp";
            if (Build.VERSION.SDK_INT >= 26) {
                android.app.NotificationChannel ch = new android.app.NotificationChannel(
                        channel, "浮窗工坊 MCP", android.app.NotificationManager.IMPORTANCE_LOW);
                nm.createNotificationChannel(ch);
            }
            android.app.Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                b = new android.app.Notification.Builder(app, channel);
            } else {
                b = new android.app.Notification.Builder(app);
            }
            b.setSmallIcon(android.R.drawable.stat_notify_more)
                    .setContentTitle("浮窗工坊 MCP 运行中")
                    .setContentText("地址 " + url(app))
                    .setOngoing(true)
                    .setCategory(android.app.Notification.CATEGORY_SERVICE);
            nm.notify(8899, b.build());
        } catch (Throwable t) {
            Log.i(TAG, "notify failed: " + t);
        }
    }

    /** 返回 MCP 的局域网地址 */
    public static String url(Context ctx) {
        return "http://" + localIp() + ":" + PORT + "/mcp";
    }

    private static String localIp() {
        try {
            Enumeration<NetworkInterface> ifs = NetworkInterface.getNetworkInterfaces();
            while (ifs != null && ifs.hasMoreElements()) {
                NetworkInterface nif = ifs.nextElement();
                if (!nif.isUp() || nif.isLoopback() || nif.isVirtual()) continue;
                Enumeration<java.net.InetAddress> addrs = nif.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    java.net.InetAddress a = addrs.nextElement();
                    if (a instanceof java.net.Inet4Address && !a.isLoopbackAddress()) {
                        return a.getHostAddress();
                    }
                }
            }
        } catch (Throwable ignore) {
        }
        return "127.0.0.1";
    }

    private static final class Serve implements Runnable {
        private final Socket socket;

        Serve(Socket s) {
            socket = s;
        }

        @Override
        public void run() {
            try {
                socket.setSoTimeout(15000);
                BufferedReader in = new BufferedReader(
                        new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                String requestLine = in.readLine();
                if (requestLine == null) {
                    return;
                }
                int len = 0;
                String line;
                while ((line = in.readLine()) != null && !line.isEmpty()) {
                    if (line.toLowerCase(Locale.US).startsWith("content-length:")) {
                        try {
                            len = Integer.parseInt(line.substring(15).trim());
                        } catch (Throwable ignore) {
                        }
                    }
                }
                String body = "";
                if (len > 0) {
                    char[] buf = new char[len];
                    int off = 0;
                    while (off < len) {
                        int n = in.read(buf, off, len - off);
                        if (n <= 0) break;
                        off += n;
                    }
                    body = new String(buf, 0, off);
                }
                String resp;
                if (requestLine.startsWith("GET")) {
                    resp = "{\"jsonrpc\":\"2.0\",\"error\":{\"code\":-32000,"
                            + "\"message\":\"use POST /mcp\"}}";
                } else {
                    resp = dispatch(body);
                }
                byte[] outBytes = resp.getBytes(StandardCharsets.UTF_8);
                OutputStream out = socket.getOutputStream();
                out.write(("HTTP/1.1 200 OK\r\n"
                        + "Content-Type: application/json; charset=utf-8\r\n"
                        + "Content-Length: " + outBytes.length + "\r\n"
                        + "Connection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                out.write(outBytes);
                out.flush();
            } catch (Throwable t) {
                Log.i(TAG, "mcp serve: " + t);
            } finally {
                try {
                    socket.close();
                } catch (Throwable ignore) {
                }
            }
        }
    }

    private static String dispatch(String body) {
        String id = "null";
        try {
            JSONObject req = new JSONObject(body);
            id = req.opt("id") == null ? "null" : String.valueOf(req.opt("id"));
            String method = req.optString("method", "");
            JSONObject params = req.optJSONObject("params");
            if (method.equals("initialize")) {
                JSONObject result = new JSONObject();
                result.put("protocolVersion", "2024-11-05");
                result.put("capabilities", new JSONObject().put("tools", new JSONObject()));
                result.put("serverInfo", new JSONObject()
                        .put("name", "floatcraft").put("version", appVersion()));
                return rpcResult(id, result);
            }
            if (method.startsWith("notifications/")) {
                return rpcResult(id, new JSONObject().put("ok", true));
            }
            if (method.equals("tools/list")) {
                return rpcResult(id, new JSONObject().put("tools", toolList()));
            }
            if (method.equals("tools/call")) {
                String name = params == null ? "" : params.optString("name", "");
                JSONObject args = params == null ? null : params.optJSONObject("arguments");
                String text = call(name, args);
                return rpcResult(id, new JSONObject().put("content",
                        new JSONArray().put(new JSONObject().put("type", "text").put("text", text))));
            }
            return rpcError(id, -32601, "unknown method: " + method);
        } catch (Throwable t) {
            return rpcError(id, -32700, String.valueOf(t));
        }
    }

    private static String appVersion() {
        try {
            android.content.pm.PackageInfo pi = app.getPackageManager()
                    .getPackageInfo(app.getPackageName(), 0);
            String v = pi.versionName;
            return v == null ? "?" : v;
        } catch (Throwable t) {
            return "?";
        }
    }

    private static String rpcResult(String id, Object result) {
        try {
            JSONObject o = new JSONObject();
            o.put("jsonrpc", "2.0");
            o.put("id", "null".equals(id) ? JSONObject.NULL : id);
            o.put("result", result);
            return o.toString();
        } catch (Throwable t) {
            return "{\"jsonrpc\":\"2.0\",\"error\":{\"code\":-32603}}";
        }
    }

    private static String rpcError(String id, int code, String msg) {
        try {
            JSONObject o = new JSONObject();
            o.put("jsonrpc", "2.0");
            o.put("id", "null".equals(id) ? JSONObject.NULL : id);
            o.put("error", new JSONObject().put("code", code).put("message", msg));
            return o.toString();
        } catch (Throwable t) {
            return "{\"jsonrpc\":\"2.0\",\"error\":{\"code\":-32603}}";
        }
    }

    private static JSONArray toolList() {
        JSONArray a = new JSONArray();
        try {

        String[][] defs = {
                {"ping", "返回 pong 与进程信息"},
                {"app_info", "包名 / pid / SDK / ABI / 方向"},
                {"memory_search", "搜索内存：type=BYTE|DWORD|QWORD|FLOAT|DOUBLE, value, op=eq|gt|lt|range|changed|unchanged|inc|dec, tolerance=容差(eq模糊), refine=true在结果中筛"},
                {"memory_read", "读取地址：addr=0x..., type"},
                {"memory_write", "写入地址：addr=0x..., type, value"},
                {"freeze_add", "冻结：addr=0x..., type, value(可选)"},
                {"freeze_remove", "解冻：addr=0x..."},
                {"freeze_list", "列出冻结项"},
                {"net_requests", "网络请求记录：limit"},
                {"list_images", "内存中的图片（重新扫描）"},
                {"image_debug", "图片扫描候选明细（地址/签名/读取长度/解码结果）"},
                {"image_bytes", "导出内存图片候选的原始字节（hex）：addr"},
                {"list_files", "文件：path(可选，默认应用目录)"},
                {"read_file", "预览文件：path"},
                {"list_dir", "列目录：path(可选), filter(可选)"},
                {"read_text", "读文本：path"},
                {"write_text", "写文本(限App数据目录)：path, text"},
                {"delete_file", "删除文件/目录(限App数据目录)：path"},
                {"overlay_show", "显示悬浮球"},
                {"overlay_hide", "隐藏悬浮球"},
                {"http_request", "进程内发HTTP：url, method(GET/POST/PUT/DELETE), headers(JSON对象), body"},
                {"ui_tree", "当前界面 View 层级：class / id / text / bounds"},
                {"clipboard_get", "读剪贴板（需 App 在前台）"},
                {"clipboard_set", "写剪贴板：text"},
                {"app_state", "内存占用 / 线程数 / 当前 Activity / 网络"},
                {"prefs_list", "列出 shared_prefs 文件"},
                {"prefs_get", "读 SharedPreferences：name, key"},
                {"prefs_set", "写 SharedPreferences：name, key, value, type(string/int/long/float/bool)"},
                {"prefs_remove", "删 SharedPreferences 键：name, key"},
                {"shell", "执行命令：cmd（宿主进程权限，不是 root）"},
                {"string_search", "内存搜索字符串：text, limit"},
                {"crash_log", "已捕获的未处理异常堆栈"},
                {"net_clear", "清空网络请求记录"},
                {"window_info", "当前悬浮窗的实际宽高/位置/屏幕尺寸/方向/SP状态"},
                {"speed_set", "设置时间倍率：rate（0.25~8）"},
                {"speed_get", "查看当前时间倍率"},
        };
        for (String[] d : defs) {
            JSONObject t = new JSONObject();
            t.put("name", d[0]);
            t.put("description", d[1]);
            JSONObject schema = new JSONObject();
            schema.put("type", "object");
            schema.put("properties", new JSONObject());
            t.put("inputSchema", schema);
            a.put(t);
        }
        } catch (Throwable ignore) {
        }
        return a;
    }

    private static String call(String name, JSONObject args) {
        try {
            if (name.equals("ping")) {
                return "pong pid=" + android.os.Process.myPid()
                        + " pkg=" + app.getPackageName();
            }
            if (name.equals("app_info")) {
                int o = app.getResources().getConfiguration().orientation;
                return "pkg=" + app.getPackageName()
                        + " pid=" + android.os.Process.myPid()
                        + " sdk=" + Build.VERSION.SDK_INT
                        + " abi=" + Build.SUPPORTED_ABIS[0]
                        + " orientation=" + (o == 2 ? "landscape" : "portrait");
            }
            if (name.equals("memory_search")) {
                return memorySearch(args);
            }
            if (name.equals("memory_read")) {
                long addr = parseAddr(str(args, "addr"));
                int t = type(str(args, "type"));
                return MemTool.readAsString(t, addr);
            }
            if (name.equals("memory_write")) {
                long addr = parseAddr(str(args, "addr"));
                int t = type(str(args, "type"));
                double v = MemTool.parseValue(t, str(args, "value"));
                return "ok=" + MemTool.writeValue(t, addr, v);
            }
            if (name.equals("freeze_add")) {
                long addr = parseAddr(str(args, "addr"));
                int t = type(str(args, "type"));
                String sv = str(args, "value");
                double v;
                if (sv.isEmpty()) {
                    byte[] b = new byte[MemTool.sizeOf(t)];
                    if (Mem.nativeRead(addr, b, 0, b.length) != b.length) {
                        return "read failed";
                    }
                    v = MemTool.decode(java.nio.ByteBuffer.wrap(b)
                            .order(java.nio.ByteOrder.LITTLE_ENDIAN), 0, t);
                } else {
                    v = MemTool.parseValue(t, sv);
                }
                frozen.put(addr, new double[]{t, v});
                startFreeze();
                return "frozen " + hex(addr) + " = " + MemTool.formatValue(t, v);
            }
            if (name.equals("freeze_remove")) {
                frozen.remove(parseAddr(str(args, "addr")));
                if (frozen.isEmpty()) stopFreeze();
                return "ok";
            }
            if (name.equals("freeze_list")) {
                StringBuilder sb = new StringBuilder();
                for (Map.Entry<Long, double[]> e : frozen.entrySet()) {
                    double[] v = e.getValue();
                    sb.append(hex(e.getKey())).append(" t=").append((int) v[0])
                            .append(" v=").append(MemTool.formatValue((int) v[0], v[1])).append('\n');
                }
                return sb.length() == 0 ? "(none)" : sb.toString();
            }
            if (name.equals("net_requests")) {
                int limit = args == null ? 20 : args.optInt("limit", 20);
                List<NetHook.Rec> rs = NetHook.snapshot();
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < Math.min(limit, rs.size()); i++) {
                    NetHook.Rec r = rs.get(i);
                    sb.append(r.method).append(' ').append(r.code).append(' ')
                            .append(r.url).append(" (").append(r.ms).append("ms)\n");
                }
                return sb.length() == 0 ? "(none)" : sb.toString();
            }
            if (name.equals("list_images")) {
                List<ImageScanner.Shot> shots = ImageScanner.scan(null).shots;
                StringBuilder sb = new StringBuilder();
                for (ImageScanner.Shot s : shots) {
                    sb.append(hex(s.addr)).append(' ').append(s.w).append('x').append(s.h)
                            .append(" len=").append(s.encLen).append('\n');
                }
                return sb.length() == 0 ? "(none)" : sb.toString();
            }
            if (name.equals("image_bytes")) {
                long addr = parseAddr(str(args, "addr"));
                int len = args == null ? 96 : Math.min(512, Math.max(16, args.optInt("len", 96)));
                byte[] buf = new byte[len];
                int n = Mem.nativeRead(addr, buf, 0, len);
                if (n <= 0) return "read failed";
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < n; i++) {
                    sb.append(String.format(java.util.Locale.US, "%02x", buf[i] & 0xFF));
                }
                return sb.toString();
            }
            if (name.equals("image_debug")) {
                ImageScanner.scan(null);
                StringBuilder sb = new StringBuilder();
                for (String line : ImageScanner.DEBUG) {
                    sb.append(line).append('\n');
                }
                return sb.length() == 0 ? "(none)" : sb.toString();
            }
            if (name.equals("list_files")) {
                String path = str(args, "path");
                List<FileScanner.Item> items;
                if (path.isEmpty()) {
                    items = new ArrayList<FileScanner.Item>();
                    items.addAll(FileScanner.openFiles());
                    items.addAll(FileScanner.mappedFiles());
                } else {
                    items = FileScanner.listDir(new java.io.File(path));
                }
                StringBuilder sb = new StringBuilder();
                for (FileScanner.Item it : items) {
                    sb.append(it.path).append("  ").append(FileScanner.human(it.size))
                            .append("  ").append(it.note).append('\n');
                }
                return sb.length() == 0 ? "(none)" : sb.toString();
            }
            if (name.equals("read_file")) {
                String p = FileScanner.preview(new java.io.File(str(args, "path")));
                return p == null ? "(unreadable)" : p;
            }
            if (name.equals("overlay_show")) {
                OverlayHost.openMenu();
                return "ok";
            }
            if (name.equals("overlay_hide")) {
                OverlayHost.closeMenu();
                return "ok";
            }
            if (name.equals("http_request")) {
                return httpRequest(args);
            }
            if (name.equals("ui_tree")) {
                return uiTree();
            }
            if (name.equals("clipboard_get")) {
                return clipboardGet();
            }
            if (name.equals("clipboard_set")) {
                return clipboardSet(str(args, "text"));
            }
            if (name.equals("app_state")) {
                return appState();
            }
            if (name.equals("prefs_list")) {
                return prefsList();
            }
            if (name.equals("prefs_get")) {
                return prefsGet(str(args, "name"), str(args, "key"));
            }
            if (name.equals("prefs_set")) {
                String n = str(args, "name"), k = str(args, "key"), v = str(args, "value");
                String ty = str(args, "type");
                if (n.isEmpty() || k.isEmpty()) return "need name/key";
                n = n.endsWith(".xml") ? n.substring(0, n.length() - 4) : n;
                android.content.SharedPreferences sp = app.getSharedPreferences(n, Context.MODE_PRIVATE);
                android.content.SharedPreferences.Editor ed = sp.edit();
                try {
                    if ("int".equals(ty)) ed.putInt(k, Integer.parseInt(v.trim()));
                    else if ("long".equals(ty)) ed.putLong(k, Long.parseLong(v.trim()));
                    else if ("float".equals(ty)) ed.putFloat(k, Float.parseFloat(v.trim()));
                    else if ("bool".equals(ty) || "boolean".equals(ty)) ed.putBoolean(k, Boolean.parseBoolean(v.trim()));
                    else ed.putString(k, v);
                } catch (Throwable e) {
                    return "bad value: " + e;
                }
                ed.commit();
                return "ok " + k + "=" + v;
            }
            if (name.equals("prefs_remove")) {
                String n = str(args, "name"), k = str(args, "key");
                if (n.isEmpty() || k.isEmpty()) return "need name/key";
                n = n.endsWith(".xml") ? n.substring(0, n.length() - 4) : n;
                app.getSharedPreferences(n, Context.MODE_PRIVATE).edit().remove(k).commit();
                return "ok removed " + k;
            }
            if (name.equals("shell")) {
                return shell(str(args, "cmd"));
            }
            if (name.equals("string_search")) {
                return stringSearch(str(args, "text"),
                        args == null ? 50 : args.optInt("limit", 50));
            }
            if (name.equals("crash_log")) {
                synchronized (crashes) {
                    return crashes.isEmpty() ? "(none)" : String.join("\n---\n", crashes);
                }
            }
            if (name.equals("window_info")) {
                StringBuilder sb = new StringBuilder();
                android.util.DisplayMetrics m = Ui.realMetrics(app);
                sb.append("screen=").append(m.widthPixels).append('x').append(m.heightPixels)
                        .append(" density=").append(m.density)
                        .append(" base=").append(Ui.density())
                        .append(" land=").append(Ui.landscape(app))
                        .append(" cached=").append(OverlayHost.isLandscape())
                        .append(" actLand=").append(OverlayHost.currentActivity() != null
                                && OverlayHost.currentActivity().getResources().getConfiguration().orientation
                                == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
                        .append('\n');
                sb.append(OverlayHost.dumpWindows());
                return sb.toString();
            }
            if (name.equals("list_dir")) {
                String p = str(args, "path");
                java.io.File dir = p.isEmpty() ? app.getDataDir()
                        : new java.io.File(p);
                String flt = str(args, "filter");
                java.util.List<FileScanner.Item> items = FileScanner.listDir(dir, flt);
                StringBuilder sb = new StringBuilder("path=").append(dir.getAbsolutePath())
                        .append(" count=").append(items.size()).append('\n');
                for (FileScanner.Item i : items) {
                    sb.append(i.note).append('\t').append(FileScanner.human(i.size))
                            .append('\t').append(i.path).append('\n');
                }
                return sb.toString();
            }
            if (name.equals("read_text")) {
                String p = str(args, "path");
                if (p.isEmpty()) return "need path";
                return FileScanner.readText(new java.io.File(p));
            }
            if (name.equals("write_text")) {
                String p = str(args, "path");
                String text = str(args, "text");
                if (p.isEmpty()) return "need path";
                java.io.File f = new java.io.File(p);
                String data = app.getDataDir() == null ? "" : app.getDataDir().getAbsolutePath();
                if (!f.getAbsolutePath().startsWith(data)) return "denied: only app data dir";
                return FileScanner.writeText(f, text) ? "ok" : "failed";
            }
            if (name.equals("delete_file")) {
                String p = str(args, "path");
                if (p.isEmpty()) return "need path";
                java.io.File f = new java.io.File(p);
                String data = app.getDataDir() == null ? "" : app.getDataDir().getAbsolutePath();
                if (!f.getAbsolutePath().startsWith(data)
                        || f.getAbsolutePath().equals(data)) return "denied: only app data dir";
                return FileScanner.deleteFile(f) ? "ok" : "failed";
            }
            if (name.equals("speed_set")) {
                double r = args == null ? 1.0 : args.optDouble("rate", 1.0);
                BoSettings.speed = r;
                TimeHook.setRate(r);
                BoSettings.save(app);
                return "ok rate=" + String.format(java.util.Locale.US, "%.2f", r) + "x";
            }
            if (name.equals("speed_get")) {
                return String.format(java.util.Locale.US, "%.2f", TimeHook.getRate())
                        + "x hooked=" + Config.read(app).time + " " + TimeHook.info();
            }
            if (name.equals("net_clear")) {
                NetHook.clear();
                return "ok";
            }
            return "unknown tool: " + name;
        } catch (Throwable t) {
            return "error: " + t;
        }
    }

    /* ---------------- 新增工具实现 ---------------- */

    private static void installCrashHandler() {
        try {
            final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
                @Override
                public void uncaughtException(Thread t, Throwable e) {
                    java.io.StringWriter sw = new java.io.StringWriter();
                    java.io.PrintWriter pw = new java.io.PrintWriter(sw);
                    pw.println("thread=" + t.getName());
                    e.printStackTrace(pw);
                    pw.flush();
                    synchronized (crashes) {
                        crashes.add(sw.toString());
                        while (crashes.size() > 20) crashes.remove(0);
                    }
                    if (prev != null) prev.uncaughtException(t, e);
                }
            });
        } catch (Throwable ignore) {
        }
    }

    private static String httpRequest(JSONObject args) {
        java.net.HttpURLConnection c = null;
        try {
            String url = str(args, "url");
            String method = str(args, "method");
            if (method.isEmpty()) method = "GET";
            c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(12000);
            c.setReadTimeout(15000);
            c.setInstanceFollowRedirects(true);
            String hs = str(args, "headers");
            if (!hs.isEmpty()) {
                JSONObject h = new JSONObject(hs);
                java.util.Iterator<String> it = h.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    c.setRequestProperty(k, String.valueOf(h.opt(k)));
                }
            }
            String body = str(args, "body");
            if (!body.isEmpty()) {
                c.setDoOutput(true);
                java.io.OutputStream os = c.getOutputStream();
                os.write(body.getBytes(StandardCharsets.UTF_8));
                os.close();
            }
            int code = c.getResponseCode();
            StringBuilder sb = new StringBuilder("HTTP " + code + "\n");
            java.util.Map<String, java.util.List<String>> headers = c.getHeaderFields();
            if (headers != null) {
                for (java.util.Map.Entry<String, java.util.List<String>> e : headers.entrySet()) {
                    sb.append(e.getKey()).append(": ")
                            .append(e.getValue() == null ? "" : String.join(", ", e.getValue()))
                            .append('\n');
                }
            }
            sb.append("\n");
            java.io.InputStream is = code < 400 ? c.getInputStream() : c.getErrorStream();
            if (is != null) {
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                int total = 0;
                while ((n = is.read(buf)) > 0 && total < 32768) {
                    bos.write(buf, 0, n);
                    total += n;
                }
                is.close();
                sb.append(new String(bos.toByteArray(), StandardCharsets.UTF_8));
            }
            return sb.toString();
        } catch (Throwable t) {
            return "HTTP error: " + t;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String uiTree() {
        try {
            android.app.Activity a = OverlayHost.currentActivity();
            if (a == null) return "(no activity)";
            StringBuilder sb = new StringBuilder();
            dumpView(a.getWindow().getDecorView(), sb, 0);
            return sb.toString();
        } catch (Throwable t) {
            return "error: " + t;
        }
    }

    private static void dumpView(android.view.View v, StringBuilder sb, int depth) {
        if (v == null || depth > 60) return;
        try {
            StringBuilder line = new StringBuilder();
            for (int i = 0; i < depth; i++) line.append("  ");
            line.append(v.getClass().getSimpleName());
            int id = v.getId();
            if (id != android.view.View.NO_ID) {
                try {
                    line.append(" #").append(v.getResources().getResourceEntryName(id));
                } catch (Throwable ignore) {
                    line.append(" #").append(hex(id));
                }
            }
            if (v instanceof android.widget.TextView) {
                CharSequence t = ((android.widget.TextView) v).getText();
                if (t != null && t.length() > 0) {
                    String str = t.toString();
                    line.append(" text=").append(str.length() > 80 ? str.substring(0, 80) + "…" : str);
                }
            }
            int[] loc = new int[2];
            v.getLocationOnScreen(loc);
            line.append(" [").append(loc[0]).append(',').append(loc[1])
                    .append(' ').append(v.getWidth()).append('x').append(v.getHeight()).append(']');
            sb.append(line).append('\n');
            if (v instanceof android.view.ViewGroup) {
                android.view.ViewGroup g = (android.view.ViewGroup) v;
                for (int i = 0; i < g.getChildCount(); i++) {
                    dumpView(g.getChildAt(i), sb, depth + 1);
                }
            }
        } catch (Throwable ignore) {
        }
    }

    private static String clipboardGet() {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    app.getSystemService(Context.CLIPBOARD_SERVICE);
            android.content.ClipData cd = cm == null ? null : cm.getPrimaryClip();
            if (cd == null || cd.getItemCount() == 0) return "(empty)";
            return String.valueOf(cd.getItemAt(0).getText());
        } catch (Throwable t) {
            return "error: " + t;
        }
    }

    private static String clipboardSet(String text) {
        try {
            android.content.ClipboardManager cm = (android.content.ClipboardManager)
                    app.getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null) return "no clipboard";
            cm.setPrimaryClip(android.content.ClipData.newPlainText("bo", text));
            return "ok";
        } catch (Throwable t) {
            return "error: " + t;
        }
    }

    private static String appState() {
        try {
            Runtime rt = Runtime.getRuntime();
            Debug.MemoryInfo[] mis = null;
            android.app.ActivityManager am = (android.app.ActivityManager)
                    app.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                mis = am.getProcessMemoryInfo(new int[]{android.os.Process.myPid()});
            }
            android.app.Activity a = OverlayHost.currentActivity();
            return "pss=" + (mis != null && mis.length > 0 ? (mis[0].getTotalPss() >> 10) + "MB" : "?")
                    + " java=" + ((rt.totalMemory() - rt.freeMemory()) >> 20) + "/"
                    + (rt.maxMemory() >> 20) + "MB"
                    + " threads=" + Thread.activeCount()
                    + " activity=" + (a == null ? "?" : a.getClass().getSimpleName())
                    + " netTools=" + NetHook.count();
        } catch (Throwable t) {
            return "error: " + t;
        }
    }

    private static String prefsList() {
        try {
            File d = new File(app.getApplicationInfo().dataDir, "shared_prefs");
            String[] fs = d.list();
            if (fs == null || fs.length == 0) return "(none)";
            StringBuilder sb = new StringBuilder();
            for (String f : fs) sb.append(f).append('\n');
            return sb.toString();
        } catch (Throwable t) {
            return "error: " + t;
        }
    }

    private static String prefsGet(String name, String key) {
        try {
            if (name.isEmpty()) return "need name";
            String n = name.endsWith(".xml") ? name.substring(0, name.length() - 4) : name;
            android.content.SharedPreferences sp = app.getSharedPreferences(n, Context.MODE_PRIVATE);
            if (key.isEmpty()) {
                java.util.Map<String, ?> all = sp.getAll();
                StringBuilder sb = new StringBuilder();
                for (java.util.Map.Entry<String, ?> e : all.entrySet()) {
                    sb.append(e.getKey()).append(" = ").append(e.getValue()).append('\n');
                }
                return sb.length() == 0 ? "(empty)" : sb.toString();
            }
            return String.valueOf(sp.getAll().get(key));
        } catch (Throwable t) {
            return "error: " + t;
        }
    }

    private static String shell(String cmd) {
        try {
            if (cmd.isEmpty()) return "need cmd";
            Process p = Runtime.getRuntime().exec(new String[]{"/system/bin/sh", "-c", cmd});
            java.io.InputStream is = p.getInputStream();
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
            is.close();
            p.waitFor();
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            return "error: " + t;
        }
    }

    private static String stringSearch(String text, int limit) {
        try {
            if (text.isEmpty()) return "need text";
            byte[] needle = text.getBytes(StandardCharsets.UTF_8);
            long[] out = new long[Math.max(1, Math.min(limit, 200))];
            int count = 0;
            byte[] buf = new byte[1 << 20];
            outer:
            for (long[] r : Mem.readableRanges()) {
                long pos = r[0];
                while (pos < r[1] && count < out.length) {
                    int len = (int) Math.min((long) buf.length, r[1] - pos);
                    int n = Mem.nativeRead(pos, buf, 0, len);
                    if (n < needle.length) {
                        pos += len;
                        continue;
                    }
                    int from = 0;
                    int idx;
                    while ((idx = indexOf(buf, from, n, needle)) >= 0) {
                        out[count++] = pos + idx;
                        if (count >= out.length) break outer;
                        from = idx + needle.length;
                    }
                    pos += len;
                }
            }
            StringBuilder sb = new StringBuilder("hits=" + count + "\n");
            for (int i = 0; i < count; i++) sb.append(hex(out[i])).append('\n');
            return sb.toString();
        } catch (Throwable t) {
            return "error: " + t;
        }
    }

    private static int indexOf(byte[] h, int from, int hLen, byte[] needle) {
        outer:
        for (int i = from; i + needle.length <= hLen; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (h[i + j] != needle[j]) continue outer;
            }
            return i;
        }
        return -1;
    }

    private static String memorySearch(JSONObject args) {
        int t = type(str(args, "type"));
        String opS = str(args, "op");
        int op = "gt".equals(opS) ? MemTool.OP_GT
                : "lt".equals(opS) ? MemTool.OP_LT
                : "range".equals(opS) ? MemTool.OP_RANGE
                : "changed".equals(opS) ? MemTool.OP_CHANGED
                : "unchanged".equals(opS) ? MemTool.OP_UNCHANGED
                : "inc".equals(opS) ? MemTool.OP_INC
                : "dec".equals(opS) ? MemTool.OP_DEC
                : MemTool.OP_EQ;
        boolean refine = args != null && args.optBoolean("refine", false);
        double lo = 0, hi = 0;
        if (MemTool.needValue(op)) {
            String v = str(args, "value");
            if (op == MemTool.OP_RANGE) {
                int i = v.indexOf('~');
                lo = MemTool.parseValue(t, v.substring(0, i));
                hi = MemTool.parseValue(t, v.substring(i + 1));
            } else {
                lo = hi = MemTool.parseValue(t, v);
            }
        }
        // 近似匹配：tolerance>0 时把 eq 变成 [v-tol, v+tol] 区间
        double tol = args == null ? 0 : args.optDouble("tolerance", 0);
        if (tol > 0 && (op == MemTool.OP_EQ || op == MemTool.OP_RANGE)) {
            if (op == MemTool.OP_EQ) {
                hi = lo + tol;
                lo = lo - tol;
                op = MemTool.OP_RANGE;
            } else {
                lo -= tol;
                hi += tol;
            }
        }
        final long[] found;
        final double[] vals;
        if (refine && lastAddrs.length > 0) {
            vals = new double[lastAddrs.length];
            found = MemTool.refine(t, lo, hi, op, lastAddrs, lastVals, null, vals);
        } else {
            vals = new double[MemTool.LIMIT];
            found = MemTool.search(t, lo, hi, op, null, null, MemTool.LIMIT, null, vals);
        }
        double[] tv = new double[found.length];
        System.arraycopy(vals, 0, tv, 0, Math.min(found.length, vals.length));
        lastAddrs = found;
        lastVals = tv;
        StringBuilder sb = new StringBuilder("hits=" + found.length + "\n");
        int n = Math.min(found.length, 40);
        for (int i = 0; i < n; i++) {
            sb.append(hex(found[i])).append(" = ")
                    .append(MemTool.readAsString(t, found[i])).append('\n');
        }
        return sb.toString();
    }

    private static void startFreeze() {
        if (freezeTask != null) return;
        freezeTask = new Runnable() {
            @Override
            public void run() {
                for (Map.Entry<Long, double[]> e : frozen.entrySet()) {
                    try {
                        double[] v = e.getValue();
                        MemTool.writeValue((int) v[0], e.getKey(), v[1]);
                    } catch (Throwable ignore) {
                    }
                }
                ui.postDelayed(this, 200);
            }
        };
        ui.post(freezeTask);
    }

    private static void stopFreeze() {
        if (freezeTask != null) {
            ui.removeCallbacks(freezeTask);
            freezeTask = null;
        }
    }

    private static int type(String s) {
        if ("BYTE".equalsIgnoreCase(s)) return MemTool.T_BYTE;
        if ("DWORD".equalsIgnoreCase(s)) return MemTool.T_DWORD;
        if ("QWORD".equalsIgnoreCase(s)) return MemTool.T_QWORD;
        if ("FLOAT".equalsIgnoreCase(s)) return MemTool.T_FLOAT;
        return MemTool.T_DOUBLE;
    }

    private static long parseAddr(String s) {
        try {
            if (s.startsWith("0x") || s.startsWith("0X")) {
                return Long.parseLong(s.substring(2), 16);
            }
            return Long.parseLong(s);
        } catch (Throwable t) {
            return 0;
        }
    }

    private static String str(JSONObject a, String k) {
        return a == null ? "" : a.optString(k, "");
    }

    private static String hex(long v) {
        return String.format(Locale.US, "0x%08X", v);
    }
}
