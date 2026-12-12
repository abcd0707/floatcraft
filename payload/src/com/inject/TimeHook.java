package com.inject;

import android.os.SystemClock;

/**
 * Java 层时间变速：由注入时的 dex patch 把宿主对
 * System.currentTimeMillis() / nanoTime() / Thread.sleep() 的调用改到这里。
 * 用 SystemClock（不会被 patch）作为未加速的真实时钟基准，避免递归。
 */
public final class TimeHook {
    private static volatile double rate = 1.0;
    private static volatile long anchorReal = SystemClock.elapsedRealtime();
    private static volatile long anchorWall = 0L;
    private static volatile long anchorRealN = SystemClock.elapsedRealtimeNanos();
    private static volatile long anchorNano = 0L;

    private TimeHook() {
    }

    static {
        long r = SystemClock.elapsedRealtime();
        long rn = SystemClock.elapsedRealtimeNanos();
        anchorWall = Mem.nativeWallTime();
        anchorNano = SystemClock.elapsedRealtimeNanos();
        anchorReal = r;
        anchorRealN = rn;
    }

    public static long currentTimeMillis() {
        double r = rate;
        long now = SystemClock.elapsedRealtime();
        return anchorWall + (long) ((now - anchorReal) * r);
    }

    public static long nanoTime() {
        double r = rate;
        long now = SystemClock.elapsedRealtimeNanos();
        return anchorNano + (long) ((now - anchorRealN) * r);
    }

    public static void sleep(long ms) throws InterruptedException {
        if (ms <= 0) {
            Thread.sleep(0);
            return;
        }
        double r = rate;
        long real = (r > 0.01) ? (long) (ms / r) : 0;
        if (real < 0) real = 0;
        Thread.sleep(real);
    }

    /** Handler.postDelayed 变速：缩短/延长实际延迟 */
    public static boolean postDelayed(android.os.Handler h, Runnable r, long delayMillis) {
        double rate = getRate();
        long real = delayMillis;
        if (rate > 0.01 && delayMillis > 0) {
            real = (long) (delayMillis / rate);
            if (real < 0) real = 0;
        }
        android.os.Message msg = android.os.Message.obtain(h, r);
        return h.sendMessageDelayed(msg, real);
    }

    public static synchronized void setRate(double r) {
        if (r < 0.01 || r > 100 || Double.isNaN(r)) r = 1.0;
        long nowR = SystemClock.elapsedRealtime();
        long mapped = currentTimeMillis();
        long nowRN = SystemClock.elapsedRealtimeNanos();
        long mappedN = nanoTime();
        anchorReal = nowR;
        anchorWall = mapped;
        anchorRealN = nowRN;
        anchorNano = mappedN;
        rate = r;
    }

    public static double getRate() {
        return rate;
    }

    public static String info() {
        return "rate=" + String.format(java.util.Locale.US, "%.2f", rate)
                + "x  mapped=" + currentTimeMillis();
    }
}
