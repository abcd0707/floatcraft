package com.inject;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** 搜索 / 筛选 / 读值 / 改值。纯 Java，配合 Mem 的 native 读写。 */
final class MemTool {
    static final int T_BYTE = 0;
    static final int T_DWORD = 1;
    static final int T_QWORD = 2;
    static final int T_FLOAT = 3;
    static final int T_DOUBLE = 4;

    static final int OP_EQ = 0;
    static final int OP_GT = 1;
    static final int OP_LT = 2;
    static final int OP_RANGE = 3;
    static final int OP_CHANGED = 4;
    static final int OP_UNCHANGED = 5;
    static final int OP_INC = 6;
    static final int OP_DEC = 7;

    static final int LIMIT = 300000;
    private static final int CHUNK = 1 << 20;

    interface Cancel {
        boolean cancelled();
    }

    interface Progress {
        void onProgress(String msg);
    }

    private MemTool() {
    }

    static boolean needValue(int op) {
        return op == OP_EQ || op == OP_GT || op == OP_LT || op == OP_RANGE;
    }

    static boolean isCompare(int op) {
        return op >= OP_CHANGED;
    }

    static String opName(int op) {
        switch (op) {
            case OP_EQ: return "等于";
            case OP_GT: return "大于";
            case OP_LT: return "小于";
            case OP_RANGE: return "区间";
            case OP_CHANGED: return "变化";
            case OP_UNCHANGED: return "未变";
            case OP_INC: return "增大";
            default: return "减小";
        }
    }

    static int sizeOf(int t) {
        switch (t) {
            case T_BYTE: return 1;
            case T_DWORD: return 4;
            case T_FLOAT: return 4;
            case T_DOUBLE: return 8;
            default: return 8;
        }
    }

    static String typeName(int t) {
        switch (t) {
            case T_BYTE: return "BYTE";
            case T_DWORD: return "DWORD";
            case T_QWORD: return "QWORD";
            case T_FLOAT: return "FLOAT";
            default: return "DOUBLE";
        }
    }

    static boolean isFloat(int t) {
        return t == T_FLOAT || t == T_DOUBLE;
    }

    static double parseValue(int t, String s) throws NumberFormatException {
        String v = s == null ? "" : s.trim();
        if (v.isEmpty()) throw new NumberFormatException("空");
        if (isFloat(t)) {
            double d = Double.parseDouble(v);
            return t == T_FLOAT ? (double) (float) d : d;
        }
        long l;
        if (v.startsWith("0x") || v.startsWith("0X")) {
            l = Long.parseLong(v.substring(2), 16);
        } else if (v.startsWith("-0x") || v.startsWith("-0X")) {
            l = -Long.parseLong(v.substring(3), 16);
        } else {
            l = Long.parseLong(v);
        }
        return (double) l;
    }

    static String formatValue(int t, double v) {
        if (t == T_FLOAT) return String.valueOf((float) v);
        if (t == T_DOUBLE) return String.valueOf(v);
        return String.valueOf((long) v);
    }

    static byte[] encode(int t, double v) {
        ByteBuffer bb = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN);
        switch (t) {
            case T_BYTE:
                bb.put((byte) ((long) v));
                break;
            case T_DWORD:
                bb.putInt((int) (long) v);
                break;
            case T_QWORD:
                bb.putLong((long) v);
                break;
            case T_FLOAT:
                bb.putFloat((float) v);
                break;
            default:
                bb.putDouble(v);
                break;
        }
        byte[] all = bb.array();
        int size = sizeOf(t);
        byte[] out = new byte[size];
        System.arraycopy(all, 0, out, 0, size);
        return out;
    }

    static double decode(ByteBuffer bb, int off, int t) {
        switch (t) {
            case T_BYTE: return (double) bb.get(off);
            case T_DWORD: return (double) bb.getInt(off);
            case T_QWORD: return (double) bb.getLong(off);
            case T_FLOAT: return (double) bb.getFloat(off);
            default: return bb.getDouble(off);
        }
    }

    static boolean match(double cur, double lo, double hi, int op, double prev) {
        switch (op) {
            case OP_EQ:
                return cur == lo;
            case OP_GT:
                return cur > lo;
            case OP_LT:
                return cur < lo;
            case OP_RANGE:
                return cur >= lo && cur <= hi;
            case OP_CHANGED:
                return cur != prev;
            case OP_UNCHANGED:
                return cur == prev;
            case OP_INC:
                return cur > prev;
            case OP_DEC:
                return cur < prev;
            default:
                return false;
        }
    }

    static long[] search(int type, double lo, double hi, int op,
                         Progress progress, Cancel cancel, int limit,
                         int[] stats, double[] vals) {
        int size = sizeOf(type);
        long[] out = new long[limit];
        int count = 0;
        int ranges = 0;
        byte[] buf = new byte[CHUNK];
        int scanned = 0;
        for (long[] r : Mem.ranges()) {
            ranges++;
            long pos = r[0];
            while (pos < r[1] && count < limit) {
                if (cancel != null && cancel.cancelled()) {
                    if (stats != null) {
                        stats[0] = ranges;
                        stats[1] = scanned;
                    }
                    return trim(out, count);
                }
                int len = (int) Math.min((long) CHUNK, r[1] - pos);
                len = len - (len % size);
                if (len <= 0) break;
                int n = Mem.nativeRead(pos, buf, 0, len);
                if (n != len) {
                    pos += len;
                    continue;
                }
                ByteBuffer bb = ByteBuffer.wrap(buf, 0, len).order(ByteOrder.LITTLE_ENDIAN);
                for (int off = 0; off + size <= len && count < limit; off += size) {
                    double v = decode(bb, off, type);
                    if (match(v, lo, hi, op, 0)) {
                        if (vals != null) vals[count] = v;
                        out[count++] = pos + off;
                    }
                }
                pos += len;
                scanned += len;
                if (progress != null && (scanned % (32 << 20)) < len) {
                    progress.onProgress("已扫描 " + (scanned >> 20) + " MB，命中 " + count);
                }
            }
            if (count >= limit) break;
        }
        if (stats != null) {
            stats[0] = ranges;
            stats[1] = scanned;
        }
        if (progress != null) {
            progress.onProgress("扫描完成：共 " + (scanned >> 20) + " MB / " + ranges + " 个区间，命中 " + count);
        }
        return trim(out, count);
    }

    /**
     * 在已有结果里筛。prevVals 与 addrs 按下标一一对应（上一轮该地址的值）。
     * 「变化 / 未变 / 增大 / 减小」是拿当前值和上一轮的值比。
     */
    static long[] refine(int type, double lo, double hi, int op,
                         long[] addrs, double[] prevVals,
                         int[] stats, double[] outVals) {
        int size = sizeOf(type);
        if (addrs == null || addrs.length == 0) return new long[0];
        long[] keep = new long[addrs.length];
        int count = 0;
        final int WIN = 1 << 16;
        byte[] win = new byte[WIN];
        ByteBuffer wb = ByteBuffer.wrap(win).order(ByteOrder.LITTLE_ENDIAN);
        long winStart = -1;
        int winLen = 0;
        for (int i = 0; i < addrs.length; i++) {
            long addr = addrs[i];
            if (addr <= 0) continue;
            if (winStart < 0 || addr < winStart || addr + size > winStart + winLen) {
                long start = addr & ~0xFFFL;
                int n = Mem.nativeRead(start, win, 0, WIN);
                if (n < size + (int) (addr - start)) {
                    winStart = -1;
                    continue;
                }
                winStart = start;
                winLen = n;
            }
            int off = (int) (addr - winStart);
            if (off < 0 || off + size > winLen) continue;
            double v = decode(wb, off, type);
            double prev = (prevVals != null && i < prevVals.length) ? prevVals[i] : Double.NaN;
            if (stats != null) {
                stats[0]++;
                if (prev == v) stats[1]++;
            }
            if (match(v, lo, hi, op, prev)) {
                if (outVals != null) outVals[count] = v;
                keep[count++] = addr;
            }
        }
        long[] out = new long[count];
        System.arraycopy(keep, 0, out, 0, count);
        return out;
    }

    static String readAsString(int type, long addr) {
        int size = sizeOf(type);
        byte[] buf = new byte[size];
        if (Mem.nativeRead(addr, buf, 0, size) != size) return "?";
        double v = decode(ByteBuffer.wrap(buf, 0, size).order(ByteOrder.LITTLE_ENDIAN), 0, type);
        return formatValue(type, v);
    }

    static boolean writeValue(int type, long addr, double v) {
        return Mem.write(addr, encode(type, v));
    }

    private static long[] trim(long[] a, int n) {
        if (n == a.length) return a;
        long[] out = new long[n];
        System.arraycopy(a, 0, out, 0, n);
        return out;
    }
}
