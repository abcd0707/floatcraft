package com.bo.injector.core;

import org.jf.dexlib2.DexFileFactory;
import org.jf.dexlib2.Opcode;
import org.jf.dexlib2.Opcodes;
import org.jf.dexlib2.builder.instruction.BuilderInstruction35c;
import org.jf.dexlib2.dexbacked.DexBackedDexFile;
import org.jf.dexlib2.iface.ClassDef;
import org.jf.dexlib2.iface.DexFile;
import org.jf.dexlib2.iface.Method;
import org.jf.dexlib2.iface.MethodImplementation;
import org.jf.dexlib2.iface.instruction.Instruction;
import org.jf.dexlib2.iface.reference.MethodReference;
import org.jf.dexlib2.immutable.ImmutableClassDef;
import org.jf.dexlib2.immutable.ImmutableDexFile;
import org.jf.dexlib2.immutable.ImmutableMethod;
import org.jf.dexlib2.immutable.ImmutableMethodImplementation;
import org.jf.dexlib2.immutable.instruction.ImmutableInstruction;
import org.jf.dexlib2.immutable.reference.ImmutableMethodReference;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 给目标 dex 打一个静态 hook：在 okhttp3.OkHttpClient$Builder#build() 开头插入
 *   invoke-static {p0}, Lcom/inject/NetHook;->install(Ljava/lang/Object;)V
 * 只在这个方法没有 try/catch 时才会改（避免偏移重排），改不了就返回 null。
 */
public final class DexHook {

    private static final String TARGET_CLASS = "Lokhttp3/OkHttpClient$Builder;";
    private static final String TARGET_METHOD = "build";
    private static final String TARGET_RETURN = "Lokhttp3/OkHttpClient;";
    private static final String HOOK_CLASS = "Lcom/inject/NetHook;";
    private static final String HOOK_METHOD = "install";

    private DexHook() {
    }

    public static String debugInfo;

    /** 返回打过补丁的 dex 字节；不需要改/改不了返回 null */
    public static byte[] patch(byte[] dexBytes, File tmpDir) {
        File in = null;
        File out = null;
        try {
            in = File.createTempFile("bo_in", ".dex", tmpDir);
            out = File.createTempFile("bo_out", ".dex", tmpDir);
            writeFile(in, dexBytes);

            DexBackedDexFile df = DexFileFactory.loadDexFile(in, Opcodes.getDefault());
            boolean changed = false;
            List<ClassDef> classes = new ArrayList<ClassDef>();
            for (ClassDef cd : df.getClasses()) {
                if (!TARGET_CLASS.equals(cd.getType())) {
                    classes.add(cd);
                    continue;
                }
                List<Method> methods = new ArrayList<Method>();
                boolean classChanged = false;
                for (Method m : cd.getMethods()) {
                    if (isTarget(m) && m.getImplementation() != null) {
                        Method patched = tryPatch(m);
                        if (patched != null) {
                            methods.add(patched);
                            classChanged = true;
                            continue;
                        }
                    }
                    methods.add(m);
                }
                if (!classChanged) {
                    classes.add(cd);
                } else {
                    classes.add(new ImmutableClassDef(cd.getType(), cd.getAccessFlags(),
                            cd.getSuperclass(), cd.getInterfaces(), cd.getSourceFile(),
                            cd.getAnnotations(), cd.getFields(), methods));
                    changed = true;
                }
            }
            if (!changed) return null;

            DexFile outDex = new ImmutableDexFile(df.getOpcodes(), classes);
            DexFileFactory.writeDexFile(out.getPath(), outDex);
            byte[] result = readFile(out);
            debugInfo = "patched dex: " + result.length + " bytes";
            return result;
        } catch (Throwable t) {
            debugInfo = "dex patch failed: " + t;
            return null;
        } finally {
            if (in != null) in.delete();
            if (out != null) out.delete();
        }
    }

    private static boolean isTarget(Method m) {
        if (!TARGET_METHOD.equals(m.getName())) return false;
        if (!TARGET_RETURN.equals(m.getReturnType())) return false;
        return m.getParameterTypes().isEmpty();
    }

    private static Method tryPatch(Method m) {
        try {
            MethodImplementation impl = m.getImplementation();
            if (impl == null) return null;
            if (!impl.getTryBlocks().isEmpty()) return null;   // 有 try/catch 就跳过，避免偏移错乱
            int regCount = impl.getRegisterCount();
            if (regCount <= 0) return null;
            int thisReg = regCount - 1;   // 无参数实例方法，p0 就是最后一个寄存器

            MethodReference ref = new ImmutableMethodReference(HOOK_CLASS, HOOK_METHOD,
                    Collections.singletonList("Ljava/lang/Object;"), "V");
            List<ImmutableInstruction> code = new ArrayList<ImmutableInstruction>();
            code.add(ImmutableInstruction.of(new BuilderInstruction35c(Opcode.INVOKE_STATIC, 1, thisReg, 0, 0, 0, 0, ref)));
            for (Instruction ins : impl.getInstructions()) {
                code.add(ImmutableInstruction.of(ins));
            }

            ImmutableMethodImplementation newImpl = new ImmutableMethodImplementation(
                    regCount, code,
                    Collections.<org.jf.dexlib2.immutable.ImmutableTryBlock>emptyList(),
                    Collections.<org.jf.dexlib2.immutable.debug.ImmutableDebugItem>emptyList());

            return new ImmutableMethod(m.getDefiningClass(), m.getName(), m.getParameters(),
                    m.getReturnType(), m.getAccessFlags(), m.getAnnotations(),
                    m.getHiddenApiRestrictions(), newImpl);
        } catch (Throwable t) {
            debugInfo = "patch method failed: " + t;
            return null;
        }
    }

    private static void writeFile(File f, byte[] data) throws IOException {
        FileOutputStream fos = new FileOutputStream(f);
        try {
            fos.write(data);
        } finally {
            fos.close();
        }
    }

    private static byte[] readFile(File f) throws IOException {
        int len = (int) f.length();
        byte[] buf = new byte[len];
        InputStream in = new FileInputStream(f);
        try {
            int off = 0;
            while (off < len) {
                int n = in.read(buf, off, len - off);
                if (n <= 0) break;
                off += n;
            }
        } finally {
            in.close();
        }
        return buf;
    }
}
