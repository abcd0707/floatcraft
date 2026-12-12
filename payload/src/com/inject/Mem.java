package com.inject;

import android.util.Log;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;

/** 进程内内存读写：native 用 process_vm_readv/writev，坏地址只返回错误不会崩。 */
final class Mem {
    private static final String TAG = "BOInject";
    private static final boolean LOADED;

    static {
        boolean ok;
        try {
            System.loadLibrary("bomem");
            ok = true;
        } catch (Throwable t) {
            Log.e(TAG, "load bomem failed", t);
            ok = false;
        }
        LOADED = ok;
    }

    private Mem() {
    }

    static boolean available() {
        return LOADED;
    }

    static native int nativeRead(long addr, byte[] dst, int off, int len);

    static native int nativeWrite(long addr, byte[] src, int off, int len);

    /** 真实墙钟（不经过 Java 层，避免被变速 hook） */
    static native long nativeWallTime();

    /** 可写内存区间（/proc/self/maps 里 rw 的段），跳过栈/显存等无意义区域。 */
    static List<long[]> ranges() {
        final List<long[]> out = new ArrayList<>();
        long total = 0;
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/self/maps"), 8192);
            String line;
            while ((line = br.readLine()) != null) {
                String[] p = line.trim().split("\\s+", 6);
                if (p.length < 5) continue;
                String perms = p[1];
                if (perms.length() < 2 || perms.charAt(0) != 'r' || perms.charAt(1) != 'w') continue;
                String path = p.length >= 6 ? p[5] : "";
                if (path.startsWith("[stack") || path.startsWith("[vvar") || path.startsWith("[vsyscall")
                        || path.startsWith("[vectors")) continue;
                if (path.startsWith("/dev/") || path.startsWith("/system/") || path.startsWith("/apex/")
                        || path.startsWith("/memfd") || path.startsWith("/vendor/")) continue;
                int dash = p[0].indexOf('-');
                if (dash <= 0) continue;
                long start = Long.parseLong(p[0].substring(0, dash), 16);
                long end = Long.parseLong(p[0].substring(dash + 1), 16);
                long len = end - start;
                if (len <= 4096) continue;
                if (len > 1024L * 1024 * 1024) continue;
                if (total + len > 1024L * 1024 * 1024) continue;
                int prio;
                if (path.isEmpty() || path.startsWith("[anon:dalvik") || path.equals("[heap]")) {
                    prio = 0;
                } else if (path.startsWith("[anon")) {
                    prio = 1;
                } else {
                    prio = 2;
                }
                out.add(new long[]{start, end, prio});
                total += len;
            }
        } catch (Throwable t) {
            Log.e(TAG, "read maps failed", t);
        } finally {
            if (br != null) {
                try {
                    br.close();
                } catch (Throwable ignore) {
                }
            }
        }
        java.util.Collections.sort(out, new java.util.Comparator<long[]>() {
            @Override
            public int compare(long[] a, long[] b) {
                if (a[2] != b[2]) return a[2] < b[2] ? -1 : 1;
                return a[0] < b[0] ? -1 : (a[0] == b[0] ? 0 : 1);
            }
        });
        return out;
    }

    /** 可读区间（含只读，扫图片要用），优先级：dalvik/匿名堆 > 文件映射 > 其它 */
    static List<long[]> readableRanges() {
        final List<long[]> out = new ArrayList<>();
        long total = 0;
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/self/maps"), 8192);
            String line;
            while ((line = br.readLine()) != null) {
                String[] p = line.trim().split("\\s+", 6);
                if (p.length < 5) continue;
                String perms = p[1];
                if (perms.length() < 2 || perms.charAt(0) != 'r') continue;
                if (perms.charAt(1) == 'x') continue;
                String path = p.length >= 6 ? p[5] : "";
                if (path.startsWith("[stack") || path.startsWith("[vvar") || path.startsWith("[vsyscall")
                        || path.startsWith("[vectors")) continue;
                if (path.startsWith("/dev/") || path.startsWith("/system/") || path.startsWith("/apex/")
                        || path.startsWith("/memfd") || path.startsWith("/vendor/")) continue;
                int dash = p[0].indexOf('-');
                if (dash <= 0) continue;
                long start = Long.parseLong(p[0].substring(0, dash), 16);
                long end = Long.parseLong(p[0].substring(dash + 1), 16);
                long len = end - start;
                if (len <= 4096) continue;
                if (len > 1024L * 1024 * 1024) continue;
                if (total + len > 1024L * 1024 * 1024) continue;
                int prio;
                if (path.isEmpty() || path.startsWith("[anon:dalvik") || path.equals("[heap]")) {
                    prio = 0;
                } else if (path.startsWith("[anon")) {
                    prio = 1;
                } else {
                    prio = 2;
                }
                out.add(new long[]{start, end, prio});
                total += len;
            }
        } catch (Throwable t) {
            Log.e(TAG, "read maps failed", t);
        } finally {
            if (br != null) {
                try {
                    br.close();
                } catch (Throwable ignore) {
                }
            }
        }
        java.util.Collections.sort(out, new java.util.Comparator<long[]>() {
            @Override
            public int compare(long[] a, long[] b) {
                if (a[2] != b[2]) return a[2] < b[2] ? -1 : 1;
                return a[0] < b[0] ? -1 : (a[0] == b[0] ? 0 : 1);
            }
        });
        return out;
    }

    static int read(long addr, byte[] dst) {
        return nativeRead(addr, dst, 0, dst.length);
    }

    static boolean write(long addr, byte[] src) {
        return nativeWrite(addr, src, 0, src.length) == src.length;
    }
}
