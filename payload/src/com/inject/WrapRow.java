package com.inject;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;

/** 简单的自动换行容器：一行放不下就把下一个 child 放到下一行。 */
final class WrapRow extends ViewGroup {
    private final int gapPx;

    WrapRow(Context c, int gapPx) {
        super(c);
        this.gapPx = gapPx;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int widthLimit = MeasureSpec.getSize(widthMeasureSpec);
        if (widthLimit <= 0) widthLimit = getSuggestedMinimumWidth();
        if (widthLimit <= 0) widthLimit = 10000;
        int x = 0, y = 0, lineH = 0, maxW = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            measureChild(child, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int w = child.getMeasuredWidth();
            int h = child.getMeasuredHeight();
            if (x > 0 && x + w > widthLimit) {
                x = 0;
                y += lineH + gapPx;
                lineH = 0;
            }
            x += w + gapPx;
            lineH = Math.max(lineH, h);
            maxW = Math.max(maxW, x);
        }
        setMeasuredDimension(widthLimit > 0 ? widthLimit : maxW,
                Math.max(lineH, y + lineH));
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int widthLimit = r - l;
        int x = 0, y = 0, lineH = 0;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child.getVisibility() == GONE) continue;
            int w = child.getMeasuredWidth();
            int h = child.getMeasuredHeight();
            if (x > 0 && x + w > widthLimit) {
                x = 0;
                y += lineH + gapPx;
                lineH = 0;
            }
            child.layout(x, y, x + w, y + h);
            x += w + gapPx;
            lineH = Math.max(lineH, h);
        }
    }
}
