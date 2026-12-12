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
import org.jf.dexlib2.iface.instruction.ReferenceInstruction;
import org.jf.dexlib2.iface.instruction.formats.Instruction35c;
import org.jf.dexlib2.iface.reference.MethodReference;
import org.jf.dexlib2.immutable.ImmutableClassDef;
import org.jf.dexlib2.immutable.ImmutableDexFile;
import org.jf.dexlib2.immutable.ImmutableMethod;
import org.jf.dexlib2.immutable.ImmutableMethodImplementation;
import org.jf.dexlib2.immutable.instruction.ImmutableInstruction;
import org.jf.dexlib2.immutable.reference.ImmutableMethodReference;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 时间变速 dex patch：只替换 invoke-static 的方法引用，不改指令长度/寄存器/偏移，
 * try/catch 结构保持不变。
 *
 * System.currentTimeMillis() -> TimeHook.currentTimeMillis()
 * System.nanoTime()           -> TimeHook.nanoTime()
 * Thread.sleep(J)V            -> TimeHook.sleep(J)V
 */
public final class TimePatch {

    private static final String HOOK = "Lcom/inject/TimeHook;";

    private TimePatch() {
    }

    public static String debugInfo;

    public static byte[] patch(byte[] dexBytes, File tmpDir) {
        File in = null;
        File out = null;
        int[] count = new int[1];
        try {
            in = File.createTempFile("bo_tin", ".dex", tmpDir);
            out = File.createTempFile("bo_tout", ".dex", tmpDir);
            write(in, dexBytes);

            DexBackedDexFile dex = DexFileFactory.loadDexFile(in, Opcodes.getDefault());
            List<ClassDef> classes = new ArrayList<ClassDef>();
            for (ClassDef cd : dex.getClasses()) {
                List<Method> methods = new ArrayList<Method>();
                boolean changed = false;
                for (Method m : cd.getMethods()) {
                    MethodImplementation impl = m.getImplementation();
                    if (impl == null) {
                        methods.add(m);
                        continue;
                    }
                    List<ImmutableInstruction> insns = new ArrayList<ImmutableInstruction>();
                    boolean mChanged = false;
                    for (Instruction insn : impl.getInstructions()) {
                        ImmutableInstruction ni = rewrite(insn, count);
                        if (ni != null) {
                            insns.add(ni);
                            mChanged = true;
                        } else {
                            insns.add(ImmutableInstruction.of(insn));
                        }
                    }
                    if (!mChanged) {
                        methods.add(m);
                        continue;
                    }
                    java.util.List<org.jf.dexlib2.immutable.ImmutableTryBlock> tries =
                            new java.util.ArrayList<org.jf.dexlib2.immutable.ImmutableTryBlock>();
                    for (org.jf.dexlib2.iface.TryBlock<? extends org.jf.dexlib2.iface.ExceptionHandler> tb
                            : impl.getTryBlocks()) {
                        tries.add(org.jf.dexlib2.immutable.ImmutableTryBlock.of(tb));
                    }
                    java.util.List<org.jf.dexlib2.immutable.debug.ImmutableDebugItem> debugs =
                            new java.util.ArrayList<org.jf.dexlib2.immutable.debug.ImmutableDebugItem>();
                    for (org.jf.dexlib2.iface.debug.DebugItem d : impl.getDebugItems()) {
                        debugs.add(org.jf.dexlib2.immutable.debug.ImmutableDebugItem.of(d));
                    }
                    MethodImplementation newImpl = new ImmutableMethodImplementation(
                            impl.getRegisterCount(), insns, tries, debugs);
                    methods.add(new ImmutableMethod(m.getDefiningClass(), m.getName(),
                            m.getParameters(), m.getReturnType(), m.getAccessFlags(),
                            m.getAnnotations(), m.getHiddenApiRestrictions(), newImpl));
                    changed = true;
                }
                if (changed) {
                    java.util.List<org.jf.dexlib2.iface.Field> allFields =
                            new java.util.ArrayList<org.jf.dexlib2.iface.Field>();
                    for (org.jf.dexlib2.iface.Field f : cd.getFields()) allFields.add(f);
                    classes.add(new ImmutableClassDef(cd.getType(), cd.getAccessFlags(),
                            cd.getSuperclass(), cd.getInterfaces(), cd.getSourceFile(),
                            cd.getAnnotations(), allFields, methods));
                } else {
                    classes.add(cd);
                }
            }
            if (count[0] == 0) return null;

            DexFileFactory.writeDexFile(out.getPath(),
                    new ImmutableDexFile(dex.getOpcodes(), classes));
            byte[] result = read(out);
            // 普通应用可以容忍 dex 段偏移变化；老 Unity 游戏的问题在组件校验，不在这里
            debugInfo = "time hooks: " + count[0];
            return result;
        } catch (Throwable t) {
            java.io.StringWriter sw = new java.io.StringWriter();
            t.printStackTrace(new java.io.PrintWriter(sw));
            debugInfo = "time patch failed: " + sw.toString();
            return null;
        } finally {
            if (in != null) in.delete();
            if (out != null) out.delete();
        }
    }

    /** 返回替换后的指令；不需要替换就返回 null */
    private static ImmutableInstruction rewrite(Instruction insn, int[] count) {
        if (!(insn instanceof ReferenceInstruction)) return null;
        Object ref = ((ReferenceInstruction) insn).getReference();
        if (!(ref instanceof MethodReference)) return null;
        MethodReference mr = (MethodReference) ref;
        String cls = mr.getDefiningClass();
        String name = mr.getName();

        boolean isHandler = "Landroid/os/Handler;".equals(cls)
                && "postDelayed".equals(name)
                && mr.getParameterTypes().size() >= 2
                && "Ljava/lang/Runnable;".equals(mr.getParameterTypes().get(0))
                && "J".equals(mr.getParameterTypes().get(1));
        String newName = isHandler ? "postDelayed" : null;
        if (newName == null) return null;

        MethodReference nr;
        if (isHandler) {
            java.util.List<java.lang.CharSequence> pt = new java.util.ArrayList<java.lang.CharSequence>();
            pt.add("Landroid/os/Handler;");
            pt.add("Ljava/lang/Runnable;");
            pt.add("J");
            nr = new ImmutableMethodReference(HOOK, "postDelayed", pt, "Z");
        } else {
            nr = new ImmutableMethodReference(HOOK, newName, mr.getParameterTypes(), mr.getReturnType());
        }

        if (insn instanceof Instruction35c) {
            Instruction35c i = (Instruction35c) insn;
            Opcode op = insn.getOpcode();
            if (isHandler) {
                if (op != Opcode.INVOKE_VIRTUAL && op != Opcode.INVOKE_VIRTUAL_QUICK) return null;
                op = Opcode.INVOKE_STATIC;
            } else if (op == Opcode.INVOKE_STATIC) {
                // ok
            } else {
                return null;
            }
            BuilderInstruction35c b = new BuilderInstruction35c(op,
                    i.getRegisterCount(), i.getRegisterC(), i.getRegisterD(), i.getRegisterE(),
                    i.getRegisterF(), i.getRegisterG(), nr);
            count[0]++;
            return ImmutableInstruction.of(b);
        }
        return null;
    }

    /** 若各段物理偏移变化，老 dex 可能崩溃，跳过补丁 */
    private static boolean layoutChanged(byte[] a, byte[] b) {
        int[] offs = {0x38, 0x40, 0x48, 0x50, 0x58, 0x60, 0x68};
        for (int off : offs) {
            if (off + 8 > a.length || off + 8 > b.length) return true;
            long va = u4(a, off) | (u4(a, off + 4) << 32L);
            long vb = u4(b, off) | (u4(b, off + 4) << 32L);
            if (va != vb) return true;
        }
        return false;
    }

    private static long u4(byte[] d, int off) {
        return ((d[off] & 0xFFL) | ((d[off + 1] & 0xFFL) << 8)
                | ((d[off + 2] & 0xFFL) << 16) | ((d[off + 3] & 0xFFL) << 24));
    }

    private static void write(File f, byte[] data) throws Exception {
        FileOutputStream fos = new FileOutputStream(f);
        try {
            fos.write(data);
        } finally {
            fos.close();
        }
    }

    private static byte[] read(File f) throws Exception {
        int len = (int) f.length();
        byte[] b = new byte[len];
        FileInputStream in = new FileInputStream(f);
        try {
            int off = 0;
            while (off < len) {
                int n = in.read(b, off, len - off);
                if (n <= 0) break;
                off += n;
            }
        } finally {
            in.close();
        }
        return b;
    }
}
