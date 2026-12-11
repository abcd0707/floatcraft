package com.inject;

import android.util.Log;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/**
 * 网络监听：给 OkHttp 的 Builder 动态挂一个 Interceptor（用 Proxy，不依赖编译期 okhttp）。
 * 由注入时打的 dex patch 在 OkHttpClient.Builder#build() 里回调 install()。
 */
public final class NetHook {
    public static final int MAX = 200;
    private static final List<Rec> RECS = new ArrayList<Rec>();
    private static volatile boolean sInstalled;

    static class Rec {
        long time;
        String method;
        String url;
        String reqHeaders;
        String reqBody;
        int code;
        String respHeaders;
        String respBody;
        long ms;
    }

    private NetHook() {
    }

    /** 被注入的 build() 调用：给这个 Builder 挂上拦截器 */
    public static void install(Object builder) {
        if (builder == null || sInstalled) return;
        try {
            Class<?> iface = Class.forName("okhttp3.Interceptor");
            Object proxy = Proxy.newProxyInstance(iface.getClassLoader(),
                    new Class<?>[]{iface}, new Handler());
            builder.getClass().getMethod("addInterceptor", iface).invoke(builder, proxy);
            sInstalled = true;
            Log.i("BOInject", "net hook installed");
        } catch (Throwable t) {
            Log.i("BOInject", "net hook install failed: " + t);
        }
    }

    static List<Rec> snapshot() {
        synchronized (RECS) {
            return new ArrayList<Rec>(RECS);
        }
    }

    static void clear() {
        synchronized (RECS) {
            RECS.clear();
        }
    }

    static int count() {
        synchronized (RECS) {
            return RECS.size();
        }
    }

    private static final class Handler implements InvocationHandler {
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if ("intercept".equals(name) && args != null && args.length == 1) {
                Object chain = args[0];
                Object request = call(chain, "request");
                long t0 = System.currentTimeMillis();
                Object response = callStrict(chain, "proceed", request);
                try {
                    add(request, response, System.currentTimeMillis() - t0);
                } catch (Throwable ignore) {
                }
                return response;
            }
            if ("toString".equals(name)) return "BOInjectNet";
            if ("hashCode".equals(name)) return System.identityHashCode(proxy);
            if ("equals".equals(name)) return proxy == (args == null ? null : args[0]);
            return null;
        }
    }

    private static Object call(Object target, String name, Object... args) {
        try {
            return callStrict(target, name, args);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object callStrict(Object target, String name, Object... args) throws Throwable {
        if (target == null) return null;
        for (Method m : target.getClass().getMethods()) {
            if (!m.getName().equals(name)) continue;
            if (m.getParameterTypes().length != args.length) continue;
            m.setAccessible(true);
            try {
                return m.invoke(target, args);
            } catch (java.lang.reflect.InvocationTargetException ite) {
                throw ite.getCause() == null ? ite : ite.getCause();
            }
        }
        return null;
    }

    private static void add(Object request, Object response, long ms) {
        Rec r = new Rec();
        r.time = System.currentTimeMillis();
        r.ms = ms;
        r.url = str(call(request, "url"));
        r.method = str(call(request, "method"));
        r.reqHeaders = fix(str(call(request, "headers")));
        r.reqBody = bodyText(call(request, "body"));
        r.code = (int) num(call(response, "code"));
        r.respHeaders = fix(str(call(response, "headers")));
        r.respBody = peek(response);
        synchronized (RECS) {
            RECS.add(0, r);
            while (RECS.size() > MAX) RECS.remove(RECS.size() - 1);
        }
    }

    private static String bodyText(Object body) {
        if (body == null) return "";
        try {
            String cls = body.getClass().getName();
            long len = (long) num(call(body, "contentLength"));
            if (cls.contains("FormBody")) {
                StringBuilder sb = new StringBuilder();
                int n = (int) num(call(body, "size"));
                for (int i = 0; i < n && i < 50; i++) {
                    Object nm = call(body, "name", i);
                    Object vl = call(body, "value", i);
                    if (sb.length() > 0) sb.append('&');
                    sb.append(nm).append('=').append(vl);
                }
                return sb.toString();
            }
            if (len >= 0 && len <= 4096) {
                // 尝试序列化只读副本（可能消费流式 body，失败就放弃）
                Object buf = Class.forName("okio.Buffer").newInstance();
                call(body, "writeTo", buf);
                String s = str(call(buf, "readUtf8"));
                if (s != null) return s.length() > 4096 ? s.substring(0, 4096) + "…" : s;
            }
            return len >= 0 ? "<" + len + " bytes>" : "<stream>";
        } catch (Throwable t) {
            return "<body?>";
        }

    }

    private static String peek(Object response) {
        try {
            Object body = call(response, "peekBody", 65536L);
            if (body == null) return "";
            String s = str(call(body, "string"));
            if (s == null) return "";
            return s.length() > 65536 ? s.substring(0, 65536) + "…" : s;
        } catch (Throwable t) {
            return "<response body unavailable>";
        }
    }

    private static String fix(String headers) {
        return headers == null ? "" : headers;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static long num(Object o) {
        try {
            return o instanceof Number ? ((Number) o).longValue() : Long.parseLong(String.valueOf(o));
        } catch (Throwable t) {
            return -1;
        }
    }
}
