package com.bo.injector.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import com.reandroid.apk.ApkModule;
import com.reandroid.archive.ByteInputSource;
import com.reandroid.archive.InputSource;
import com.reandroid.archive.writer.ApkFileWriter;
import com.reandroid.archive.writer.ZipAligner;
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlAttribute;
import com.reandroid.arsc.chunk.xml.ResXmlElement;

/**
 * 注入核心：只改清单三处 + 加一个 payload dex + 一份配置，原有 dex/资源一律不动。
 * 纯 Java，JVM 和 Android 通用。
 */
public final class Injector {

    public static final String PROVIDER_CLASS = "com.inject.OverlayInit";
    public static final String MEM_LIB = "lib/arm64-v8a/libbomem.so";
    public static final String MEM_LIB32 = "lib/armeabi-v7a/libbomem.so";
    public static final String PERM_OVERLAY = "android.permission.SYSTEM_ALERT_WINDOW";
    public static final String CFG_ASSET = "assets/bo_inject.json";

    private static final int ATTR_NAME = 0x01010003;
    private static final int ATTR_EXPORTED = 0x01010010;
    private static final int ATTR_AUTHORITIES = 0x01010018;

    private static final String[] PACKER_LIBS = {
            "libjiagu", "libshell", "libDexHelper", "libmobisec", "libSecShell",
            "libnesec", "libbaiduprotect", "libkwscmm", "libmetasec", "pairipcore",
            "libexec.so", "libsecexe"
    };

    /** 最近一次注入的 hook 状态（给界面显示用） */
    public static volatile String lastHookInfo = "";

    private Injector() {
    }

    public static final class Info {
        public String pkg;
        public String label;
        public String versionName;
        public Integer versionCode;
        public int minSdk = 21;
        public int dexCount;
        public boolean hasOverlay;
        public String packer;
        public String abi;
        public long size;
        public int entryCount;

        public String toLines() {
            StringBuilder b = new StringBuilder();
            b.append(pkg == null ? "?" : pkg).append("  ·  v").append(versionName == null ? "?" : versionName);
            b.append("\nminSdk ").append(minSdk).append("  ·  ").append(dexCount).append(" 个 dex");
            b.append("\n悬浮窗权限：").append(hasOverlay ? "已声明（跳过）" : "未声明（将添加）");
            if (packer != null) b.append("\n疑似加固：").append(packer).append("（注入后可能闪退）");
            return b.toString();
        }
    }

    public static Info analyze(File apk) throws IOException {
        ApkModule m = ApkModule.loadApkFile(apk);
        try {
            AndroidManifestBlock mf = m.getAndroidManifest();
            if (mf == null) throw new IOException("清单解析失败（可能被加固/损坏）");
            Info i = new Info();
            i.pkg = mf.getPackageName();
            i.label = mf.getApplicationLabelString();
            i.versionName = mf.getVersionName();
            i.versionCode = mf.getVersionCode();
            Integer min = mf.getMinSdkVersion();
            i.minSdk = min == null ? 21 : min;
            i.dexCount = countDex(m);
            i.hasOverlay = mf.getUsesPermission(PERM_OVERLAY) != null;
            i.size = apk.length();
            List<InputSource> all = m.listInputSources();
            i.entryCount = all.size();
            i.packer = detectPacker(mf, all);
            i.abi = describeAbi(all);
            return i;
        } finally {
            try {
                m.close();
            } catch (Throwable ignore) {
            }
        }
    }

    public static void inject(File src, File outUnsigned, String authority,
                              byte[] payloadDex, byte[] cfgJson, byte[] nativeLib) throws IOException {
        inject(src, outUnsigned, authority, payloadDex, cfgJson, nativeLib, null, null);
    }

    public static void inject(File src, File outUnsigned, String authority,
                              byte[] payloadDex, byte[] cfgJson, byte[] nativeLib,
                              java.util.Map<String, byte[]> extraAssets) throws IOException {
        inject(src, outUnsigned, authority, payloadDex, cfgJson, nativeLib, null, extraAssets);
    }

    public static void inject(File src, File outUnsigned, String authority,
                              byte[] payloadDex, byte[] cfgJson, byte[] nativeLib,
                              byte[] nativeLib32, java.util.Map<String, byte[]> extraAssets)
            throws IOException {
        inject(src, outUnsigned, authority, payloadDex, cfgJson, nativeLib, nativeLib32,
                extraAssets, false);
    }

    public static void inject(File src, File outUnsigned, String authority,
                              byte[] payloadDex, byte[] cfgJson, byte[] nativeLib,
                              byte[] nativeLib32, java.util.Map<String, byte[]> extraAssets,
                              boolean hookNetwork) throws IOException {
        inject(src, outUnsigned, authority, payloadDex, cfgJson, nativeLib, nativeLib32,
                extraAssets, hookNetwork, false);
    }

    public static void inject(File src, File outUnsigned, String authority,
                              byte[] payloadDex, byte[] cfgJson, byte[] nativeLib,
                              byte[] nativeLib32, java.util.Map<String, byte[]> extraAssets,
                              boolean hookNetwork, boolean hookTime) throws IOException {
        ApkModule m = ApkModule.loadApkFile(src);
        try {
            m.setLoadDefaultFramework(false);
            AndroidManifestBlock mf = m.getAndroidManifest();
            if (mf == null) throw new IOException("清单解析失败");

            if (mf.getUsesPermission(PERM_OVERLAY) == null) {
                mf.addUsesPermission(PERM_OVERLAY);
            }
            ensurePermissions(mf);

            // 已注入过就复用同一个 provider，避免重复；否则新建
            ResXmlElement app = mf.getApplicationElement();
            if (app == null) throw new IOException("找不到 <application>");
            ResXmlElement provider = findProvider(app);
            if (provider == null) {
                provider = app.newElement("provider");
                provider.getOrCreateAndroidAttribute("name", ATTR_NAME).setValueAsString(PROVIDER_CLASS);
                provider.getOrCreateAndroidAttribute("authorities", ATTR_AUTHORITIES).setValueAsString(authority);
                provider.getOrCreateAndroidAttribute("exported", ATTR_EXPORTED).setValueAsBoolean(false);
            }
            mf.refreshFull();

            m.add(new ByteInputSource(payloadDex, nextDexName(m)));
            m.add(new ByteInputSource(cfgJson, CFG_ASSET));
            boolean has32 = m.containsFile("lib/armeabi-v7a/") || hasAnyLib(m, "lib/armeabi-v7a/");
            boolean has64 = hasAnyLib(m, "lib/arm64-v8a/");
            boolean hasX86Only = hasAnyLib(m, "lib/x86/") && !has64 && !has32;
            if (has32) {
                addSo(m, MEM_LIB32, nativeLib32);
            }
            if ((has64 || (!has32 && !hasX86Only)) && !has32OnlyLibs(m)) {
                addSo(m, MEM_LIB, nativeLib);
            }

            if (extraAssets != null) {
                for (java.util.Map.Entry<String, byte[]> e : extraAssets.entrySet()) {
                    if (e.getKey() == null || e.getValue() == null || e.getValue().length == 0) continue;
                    if (m.containsFile(e.getKey())) continue;
                    m.add(new ByteInputSource(e.getValue(), e.getKey()));
                }
            }

            if (hookNetwork) {
                patchDex(m, outUnsigned, hookNetwork, hookTime);

            } else {
                lastHookInfo = "网络监听：未开启";
            }

            ApkFileWriter writer = m.createApkFileWriter(outUnsigned);
            ZipAligner aligner = new ZipAligner();
            aligner.setDefaultAlignment(4);
            aligner.setFileAlignment(ZipAligner.PREDICATE_NATIVE_LIBS, 16384);
            writer.setZipAligner(aligner);
            writer.write();
            writer.close();
        } finally {
            try {
                m.close();
            } catch (Throwable ignore) {
            }
        }
    }

    public static String newAuthority(String pkg) {
        String r = Long.toHexString(System.nanoTime()).toUpperCase();
        return pkg + ".boovl." + r.substring(Math.max(0, r.length() - 8));
    }

    private static ResXmlElement findProvider(ResXmlElement app) {
        for (ResXmlElement e : app.listElements("provider")) {
            java.util.Iterator<ResXmlAttribute> it = e.getAttributes();
            while (it.hasNext()) {
                ResXmlAttribute a = it.next();
                if (a.getName() != null && a.getName().equals("name")
                        && PROVIDER_CLASS.equals(a.getValueAsString())) {
                    return e;
                }
            }
        }
        return null;
    }

    private static String describeAbi(List<InputSource> all) {
        boolean v7 = false, v8 = false, x86 = false, x64 = false;
        for (InputSource s : all) {
            String n = s.getName();
            if (n == null || !n.startsWith("lib/")) continue;
            if (n.startsWith("lib/armeabi-v7a/")) v7 = true;
            else if (n.startsWith("lib/arm64-v8a/")) v8 = true;
            else if (n.startsWith("lib/x86/")) x86 = true;
            else if (n.startsWith("lib/x86_64/")) x64 = true;
        }
        if (v8 || x64) return "64 位";
        if (v7 || x86) return "32 位";
        return "纯 Java（64 位）";
    }

    /** 给 okhttp3.OkHttpClient$Builder#build() 打网络监听 hook */
    /** MCP 需要网络；常驻通知需要 POST_NOTIFICATIONS（Android 13+） */
    private static void ensurePermissions(AndroidManifestBlock mf) {
        String[] perms = {
                "android.permission.INTERNET",
                "android.permission.ACCESS_NETWORK_STATE",
                "android.permission.POST_NOTIFICATIONS",
                "android.permission.WAKE_LOCK",
        };
        for (String p : perms) {
            if (mf.getUsesPermission(p) == null) {
                try {
                    mf.addUsesPermission(p);
                } catch (Throwable ignore) {
                }
            }
        }
    }

    private static void patchDex(ApkModule m, File outUnsigned, boolean hookNetwork, boolean hookTime) {
        int patched = 0;
        int tried = 0;
        StringBuilder dbg = new StringBuilder();
        File tmpDir = outUnsigned.getParentFile();
        List<InputSource> all = m.listInputSources();
        for (InputSource src : new ArrayList<InputSource>(all)) {
            String name = src.getName();
            if (name == null || !name.endsWith(".dex") || !name.startsWith("classes")) continue;
            tried++;
            try {
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                src.write(bos);
                byte[] bytes = bos.toByteArray();
                byte[] out = bytes;
                if (hookTime) {
                    byte[] t = TimePatch.patch(out, tmpDir);
                    if (t != null) {
                        out = t;
                        dbg.append(name).append(":time(").append(TimePatch.debugInfo).append(");");
                    }
                }
                if (hookNetwork) {
                    byte[] n = DexHook.patch(out, tmpDir);
                    if (n != null) {
                        out = n;
                        dbg.append(name).append(":net;");
                    }
                }
                boolean did = out != bytes;
                if (!did) {
                    dbg.append(name).append(":skip;");
                    continue;
                }
                m.removeInputSource(name);
                ByteInputSource rep = new ByteInputSource(out, name);
                m.add(rep);
                patched++;
            } catch (Throwable t) {
                dbg.append(name).append(":err(").append(t).append(");");
            }
        }
        lastHookInfo = "Hook：net=" + hookNetwork + " time=" + hookTime
                + " 改动 " + patched + "/" + tried + " dex｜" + dbg;
    }

    private static boolean hasAnyLib(ApkModule m, String dir) {
        for (InputSource s : m.listInputSources()) {
            String n = s.getName();
            if (n != null && n.startsWith(dir)) return true;
        }
        return false;
    }

    private static void addSo(ApkModule m, String path, byte[] data) {
        if (data == null || data.length == 0 || m.containsFile(path)) return;
        ByteInputSource so = new ByteInputSource(data, path);
        so.setUncompressed(true);
        m.add(so);
        m.getUncompressedFiles().addPath(path);
    }

    private static boolean has32OnlyLibs(ApkModule m) {
        boolean v7 = false, v8 = false, x86 = false, x64 = false;
        for (InputSource s : m.listInputSources()) {
            String n = s.getName();
            if (n == null || !n.startsWith("lib/")) continue;
            if (n.startsWith("lib/armeabi-v7a/")) v7 = true;
            else if (n.startsWith("lib/arm64-v8a/")) v8 = true;
            else if (n.startsWith("lib/x86/")) x86 = true;
            else if (n.startsWith("lib/x86_64/")) x64 = true;
        }
        return (v7 || x86) && !(v8 || x64);
    }

    private static String detectPacker(AndroidManifestBlock mf, List<InputSource> all) {
        String appName = mf.getApplicationClassName();
        if (appName != null) {
            String lower = appName.toLowerCase();
            if (lower.contains("stubapp") || lower.contains("jiagu") || lower.contains("shell")
                    || lower.contains("mobisec") || lower.contains("pairip")) {
                return appName;
            }
        }
        List<String> hits = new ArrayList<>();
        for (InputSource s : all) {
            String n = s.getName();
            if (n == null || !n.startsWith("lib/")) continue;
            for (String p : PACKER_LIBS) {
                if (n.contains(p)) {
                    hits.add(n);
                    break;
                }
            }
        }
        return hits.isEmpty() ? null : hits.get(0);
    }

    private static int countDex(ApkModule m) {
        int n = 1;
        while (m.containsFile("classes" + (n + 1) + ".dex")) n++;
        return m.containsFile("classes.dex") ? n : n - 1;
    }

    private static String nextDexName(ApkModule m) {
        int i = 2;
        while (m.containsFile("classes" + i + ".dex")) i++;
        return "classes" + i + ".dex";
    }
}
