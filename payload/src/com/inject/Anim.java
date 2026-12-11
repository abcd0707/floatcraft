package com.inject;

import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/** 悬浮窗动画：入场淡入+轻微放大，关闭时快速淡出。 */
final class Anim {
    private Anim() {
    }

    static void in(View v) {
        try {
            v.setAlpha(0f);
            v.setScaleX(0.92f);
            v.setScaleY(0.92f);
            v.setTranslationY(Ui.dpPx(v.getContext(), 10));
            v.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationY(0f)
                    .setDuration(190)
                    .setInterpolator(new DecelerateInterpolator())
                    .start();
        } catch (Throwable ignore) {
        }
    }

    static void ballIn(View v) {
        try {
            v.setAlpha(0f);
            v.setScaleX(0.6f);
            v.setScaleY(0.6f);
            v.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(240)
                    .setInterpolator(new OvershootInterpolator(1.4f))
                    .start();
        } catch (Throwable ignore) {
        }
    }

    static void press(View v, boolean down) {
        try {
            v.animate()
                    .scaleX(down ? 0.88f : 1f)
                    .scaleY(down ? 0.88f : 1f)
                    .setDuration(down ? 70 : 150)
                    .setInterpolator(down ? new DecelerateInterpolator()
                            : new OvershootInterpolator(1.2f))
                    .start();
        } catch (Throwable ignore) {
        }
    }

    static void out(final View v, final Runnable after) {
        try {
            v.animate()
                    .alpha(0f)
                    .scaleX(0.94f)
                    .scaleY(0.94f)
                    .setDuration(100)
                    .setInterpolator(new DecelerateInterpolator())
                    .withEndAction(after)
                    .start();
        } catch (Throwable t) {
            after.run();
        }
    }
}
