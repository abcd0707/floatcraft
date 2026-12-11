package com.inject;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.LinearLayout;

/** 横屏时把面板分成两列（左控件 / 右列表），竖屏还是单列。 */
final class Layout2 {
    final LinearLayout root;
    final LinearLayout controls;
    final LinearLayout listParent;

    Layout2(Context ctx, boolean landscape) {
        root = new LinearLayout(ctx);
        if (landscape) {
            root.setOrientation(LinearLayout.HORIZONTAL);
            android.widget.ScrollView leftScroll = new android.widget.ScrollView(ctx);
            LinearLayout left = new LinearLayout(ctx);
            left.setOrientation(LinearLayout.VERTICAL);
            leftScroll.addView(left);
            LinearLayout right = new LinearLayout(ctx);
            right.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lpL = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1.0f);
            LinearLayout.LayoutParams lpR = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1.2f);
            root.addView(leftScroll, lpL);
            root.addView(right, lpR);
            controls = left;
            listParent = right;
        } else {
            root.setOrientation(LinearLayout.VERTICAL);
            controls = root;
            listParent = root;
        }
    }
}
