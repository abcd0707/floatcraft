package com.inject;

/** 统一的界面配色（跟随设置里的深色/亮色）。 */
final class Ui {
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
        return (int) (dp * c.getResources().getDisplayMetrics().density + 0.5f);
    }

    static boolean landscape(android.content.Context c) {
        android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
        return m.widthPixels > m.heightPixels;
    }

    /** 面板宽高：竖屏按比例；横屏用更宽的窗口（两列布局） */
    private static int[] panelSize(android.content.Context c) {
        android.util.DisplayMetrics m = c.getResources().getDisplayMetrics();
        int shortSide = Math.min(m.widthPixels, m.heightPixels);
        int longSide = Math.max(m.widthPixels, m.heightPixels);
        int status = statusBar(c);
        if (m.widthPixels > m.heightPixels) {
            // 横屏：两列布局，宽度取 62% 屏宽（上限 720dp），高度用可用高
            int w = (int) Math.min(m.widthPixels * 0.62f, dpPx(c, 720));
            w = Math.max(dpPx(c, 360), w);
            int h = Math.max(dpPx(c, 220), m.heightPixels - status - dpPx(c, 24));
            return new int[]{Math.min(w, m.widthPixels - dpPx(c, 16)), h};
        }

        // 竖屏基准：宽 = 短边 - 16dp，高 = 长边 - 状态栏 - 90dp（上限 620dp）
        int baseW = shortSide - dpPx(c, 16);
        int baseH = Math.min(longSide - status - dpPx(c, 90), dpPx(c, 620));
        if (baseW <= 0 || baseH <= 0) {
            return new int[]{dpPx(c, 320), dpPx(c, 480)};
        }
        float ratio = baseH / (float) baseW;

        // 当前屏幕可用高度（横屏时 m.heightPixels 就是短边）
        int availH = m.heightPixels - status - dpPx(c, 30);
        int availW = m.widthPixels - dpPx(c, 16);
        int w;
        int h;
        if (availH >= baseH) {
            w = baseW;
            h = baseH;
        } else {
            h = Math.max(dpPx(c, 200), availH);
            w = (int) (h / ratio);
        }
        if (w > availW) {
            w = availW;
            h = (int) (w * ratio);
        }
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
