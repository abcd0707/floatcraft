import com.bo.injector.core.Injector;
import com.bo.injector.core.Signer;

import java.io.File;
import java.io.FileInputStream;
import java.nio.file.Files;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;

/** JVM 侧端到端验证：analyze -> inject -> sign -> verify（与 App 内逻辑同一份代码） */
public class Harness {
    public static void main(String[] args) throws Exception {
        File src = new File(args[0]);
        File unsigned = new File(args[1]);
        File signed = new File(args[2]);
        File dex = new File(args[3]);
        File json = new File(args[4]);

        Injector.Info info = Injector.analyze(src);
        System.out.println("--- info ---");
        System.out.println(info.toLines());
        System.out.println("entries=" + info.entryCount + " size=" + info.size);

        byte[] so = Files.readAllBytes(new File("app/src/main/assets/libbomem.so").toPath());
        byte[] so32 = Files.readAllBytes(new File("app/src/main/assets/libbomem-v7.so").toPath());
        boolean hookArg = args.length > 5 && args[5].equals("hook");
        boolean hookTimeArg = args.length > 6 && args[6].equals("time");
        java.util.Map<String, byte[]> extras = new java.util.LinkedHashMap<String, byte[]>();
        
        
        extras.put("assets/bo_icon_mem.png", Files.readAllBytes(new File("app/src/main/assets/icon_mem.png").toPath()));
        extras.put("assets/bo_icon_img.png", Files.readAllBytes(new File("app/src/main/assets/icon_img.png").toPath()));
        extras.put("assets/bo_icon_net.png", Files.readAllBytes(new File("app/src/main/assets/icon_net.png").toPath()));
        extras.put("assets/bo_icon_file.png", Files.readAllBytes(new File("app/src/main/assets/icon_file.png").toPath()));
        extras.put("assets/bo_icon_speed.png", Files.readAllBytes(new File("app/src/main/assets/icon_speed.png").toPath()));
        extras.put("assets/bo_ball.png", Files.readAllBytes(new File("app/src/main/assets/ball_blue.png").toPath()));
        if (args.length > 5 && args[5].equals("bg")) {
            extras.put("assets/bo_bg.png", Files.readAllBytes(new File("app/src/main/assets/bg_sample.png").toPath()));
        }
        Injector.inject(src, unsigned, Injector.newAuthority(info.pkg),
                Files.readAllBytes(dex.toPath()),
                Files.readAllBytes(json.toPath()), so, so32, extras, hookArg, hookTimeArg);


        PrivateKey key = KeyFactory.getInstance("RSA")
                .generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(new File("app/assets/signer.pk8").toPath())));
        X509Certificate cert = (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new FileInputStream("app/assets/signer.crt.der"));

        System.out.println("hook=" + Injector.lastHookInfo);
        Signer.sign(unsigned, signed, key, cert, info.minSdk);
        System.out.println("OK " + signed.getAbsolutePath() + " size=" + signed.length());
    }
}
