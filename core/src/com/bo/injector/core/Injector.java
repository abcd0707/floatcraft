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
import com.reandroid.arsc.chunk.xml.ResXmlElement;

/**
 * 注入核心：只改清单三处 + 加一个 payload dex + 一份配置，原有 dex/资源一律不动。
 * 纯 Java，JVM 和 Android 通用。
 */
public final class Injector {

    public static final String PROVIDER_CLASS = "com.inject.OverlayInit";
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
            return i;
        } finally {
            try {
                m.close();
            } catch (Throwable ignore) {
            }
        }
    }

    public static void inject(File src, File outUnsigned, String authority,
                              byte[] payloadDex, byte[] cfgJson) throws IOException {
        ApkModule m = ApkModule.loadApkFile(src);
        try {
            m.setLoadDefaultFramework(false);
            AndroidManifestBlock mf = m.getAndroidManifest();
            if (mf == null) throw new IOException("清单解析失败");

            if (mf.getUsesPermission(PERM_OVERLAY) == null) {
                mf.addUsesPermission(PERM_OVERLAY);
            }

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

            ApkFileWriter writer = m.createApkFileWriter(outUnsigned);
            writer.setZipAligner(ZipAligner.apkAligner());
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
            ResXmlElement nameAttr = e.searchAttribute("name");
            if (nameAttr != null && PROVIDER_CLASS.equals(nameAttr.getValueAsString())) {
                return e;
            }
        }
        return null;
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
