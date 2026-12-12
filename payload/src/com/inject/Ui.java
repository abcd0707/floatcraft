package com.inject;

import android.os.Build;

/** 统一的界面配色（跟随设置里的深色/亮色）。 */
final class Ui {

    /** App 启动时锁定 density：横竖屏切换后系统可能缩放 Resources density，导致所有 dp 一起变大 */
    private static volatile float BASE_DENSITY = -1f;

    static void initDensity(android.content.Context c) {
        if (BASE_DENSITY <= 0) {
            float d = c.getResources().getDisplayMetrics().density;
            BASE_DENSITY = d > 0 ? d : 1f;
        }
    }

    static float density() {
        return BASE_DENSITY > 0 ? BASE_DENSITY : 1f;
    }
    private Ui() {
    }

    static boolean light() {
        return BoSettings.theme == 1;
    }

    static int bg() { return light() ? 0xFFF5F7FA : 0xFF131C2B; }
    static int bgAlpha() { return light() ? 0xF2FFFFFF : 0xF2111A26; }
    static int panel() { return light() ? 0xFFFFFFFF : 0xFF0E1626; }
    static int panelAlt() { return light() ? 0xFFF2F5F9 : 0xFF101A28; }
    static int chip() { return light() ? 0xFFE6EBF1 : 0xFF1B2738; }
    static int text() { return light() ? 0xFF16202B : 0xFFE8F1FF; }
    static int dim() { return light() ? 0xFF5B6B7B : 0xFF8FA6BF; }
    static int stroke() { return light() ? 0x1A000000 : 0x22FFFFFF; }
    static int strokeStrong() { return light() ? 0x33000000 : 0x33FFFFFF; }
    static int accentText() { return light() ? 0xFF1D4ED8 : 0xFF7FB7FF; }

    static int dpPx(android.content.Context c, int dp) {
        if (BASE_DENSITY <= 0) initDensity(c);
        return (int) (dp * BASE_DENSITY + 0.5f);
    }

    /** 实时屏幕尺寸：Application context 的 Resources 不随旋转更新，必须用 WindowManager */
    static android.util.DisplayMetrics realMetrics(android.content.Context c) {
        android.util.DisplayMetrics m = new android.util.DisplayMetrics();
        try {
            android.view.WindowManager wm = (android.view.WindowManager)
                    c.getSystemService(android.content.Context.WINDOW_SERVICE);
            if (wm != null) {
                if (Build.VERSION.SDK_INT >= 30) {
                    android.graphics.Rect bounds = wm.getCurrentWindowMetrics().getBounds();
                    m.widthPixels = bounds.width();
                    m.heightPixels = bounds.height();
                    m.density = c.getResources().getDisplayMetrics().density;
                    m.densityDpi = c.getResources().getDisplayMetrics().densityDpi;
                } else {
                    wm.getDefaultDisplay().getMetrics(m);
                }
                if (m.widthPixels > 0 && m.heightPixels > 0) return m;
            }
        } catch (Throwable ignore) {
        }
        return c.getResources().getDisplayMetrics();
    }

    static boolean rawLandscape(android.content.Context c) {
        try {
            android.view.WindowManager wm = (android.view.WindowManager)
                    c.getSystemService(android.content.Context.WINDOW_SERVICE);
            if (wm != null) {
                android.view.Display d = wm.getDefaultDisplay();
                int rot = d.getRotation();
                return rot == android.view.Surface.ROTATION_90
                        || rot == android.view.Surface.ROTATION_270;
            }
        } catch (Throwable ignore) {
        }
        android.util.DisplayMetrics m = realMetrics(c);
        return m.widthPixels > m.heightPixels;
    }

    static boolean landscape(android.content.Context c) {
        return OverlayHost.isLandscape();
    }

    /** 面板宽高：竖屏按比例；横屏用更宽的窗口（两列布局） */
    private static int[] panelSize(android.content.Context c) {
        // 固定 dp + 屏幕占比双保险：任何情况下都不超过屏幕 62%
        android.util.DisplayMetrics m = realMetrics(c);
        int w, h;
        if (landscape(c)) {
            w = dpPx(c, 400);
            h = dpPx(c, 340);
        } else {
            w = dpPx(c, 300);
            h = dpPx(c, 460);
        }
        int maxW = (int) (m.widthPixels * 0.62f);
        int maxH = (int) (m.heightPixels * 0.62f);
        if (w > maxW) w = maxW;
        if (h > maxH) h = maxH;
        return new int[]{Math.max(dpPx(c, 200), w), Math.max(dpPx(c, 200), h)};
    }

    static int panelWidth(android.content.Context c) {
        return panelSize(c)[0];
    }

    static int panelHeight(android.content.Context c) {
        return panelSize(c)[1];
    }

    /** 水平居中 */
    static int panelX(android.content.Context c) {
        android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
        return Math.max(0, (m.widthPixels - panelWidth(c)) / 2);
    }

    static int panelY(android.content.Context c) {
        return statusBar(c) + dpPx(c, 44);
    }

    /** 状态栏高度，避免窗口顶到刘海/状态栏下面 */
    static int statusBar(android.content.Context c) {
        try {
            android.content.res.Resources r = c.getResources();
            int id = r.getIdentifier("status_bar_height", "dimen", "android");
            if (id > 0) {
                int h = r.getDimensionPixelSize(id);
                if (h > 0) return h;
            }
        } catch (Throwable ignore) {
        }
        return (int) (24 * c.getResources().getDisplayMetrics().density);
    }
}
