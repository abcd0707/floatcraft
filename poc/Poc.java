import com.reandroid.apk.ApkModule;
import com.reandroid.archive.ByteInputSource;
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlElement;
import com.reandroid.archive.writer.ApkFileWriter;
import com.reandroid.archive.writer.ZipAligner;
import com.reandroid.archive.InputSource;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/**
 * M0 PoC：复用 APKEditor(REAndroid, Apache-2.0) 的 AXML/zip 实现，
 * 零改动 dex/资源，只往清单里加权限 + provider，并塞入 payload dex 和配置。
 */
public class Poc {

    private static final int ATTR_NAME = 0x01010003;
    private static final int ATTR_EXPORTED = 0x01010010;
    private static final int ATTR_AUTHORITIES = 0x01010018;

    public static void main(String[] args) throws Exception {
        File in = new File(args[0]);
        File out = new File(args[1]);
        String provClass = args[2];
        String authority = args[3];
        String dexPath = args.length > 4 ? args[4] : null;
        String jsonPath = args.length > 5 ? args[5] : null;

        ApkModule m = ApkModule.loadApkFile(in);
        m.setLoadDefaultFramework(false);

        AndroidManifestBlock mf = m.getAndroidManifest();
        System.out.println("package = " + mf.getPackageName());

        if (mf.getUsesPermission("android.permission.SYSTEM_ALERT_WINDOW") == null) {
            mf.addUsesPermission("android.permission.SYSTEM_ALERT_WINDOW");
            System.out.println("added permission SYSTEM_ALERT_WINDOW");
        } else {
            System.out.println("permission already present");
        }

        ResXmlElement application = mf.getDocumentElement().getElement("application");
        if (application == null) throw new IllegalStateException("no <application>");

        ResXmlElement prov = application.newElement("provider");
        prov.getOrCreateAndroidAttribute("name", ATTR_NAME).setValueAsString(provClass);
        prov.getOrCreateAndroidAttribute("authorities", ATTR_AUTHORITIES).setValueAsString(authority);
        prov.getOrCreateAndroidAttribute("exported", ATTR_EXPORTED).setValueAsBoolean(false);
        System.out.println("added provider " + provClass);

        mf.refreshFull();

        if (dexPath != null) {
            byte[] dex = Files.readAllBytes(new File(dexPath).toPath());
            ByteInputSource src = new ByteInputSource(dex, nextDexName(m));
            src.setUncompressed(false);
            m.add(src);
            System.out.println("added " + src.getName() + " (" + dex.length + " bytes)");
        }
        if (jsonPath != null) {
            byte[] json = Files.readAllBytes(new File(jsonPath).toPath());
            ByteInputSource src = new ByteInputSource(json, "assets/bo_inject.json");
            m.add(src);
            System.out.println("added assets/bo_inject.json (" + json.length + " bytes)");
        }

        ApkFileWriter writer = m.createApkFileWriter(out);
        writer.setZipAligner(ZipAligner.apkAligner());
        writer.write();
        writer.close();
        System.out.println("written " + out + " size=" + out.length());
    }

    private static String nextDexName(ApkModule m) {
        int i = 2;
        while (m.containsFile("classes" + i + ".dex")) i++;
        return "classes" + i + ".dex";
    }
}
