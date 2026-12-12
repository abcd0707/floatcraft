package com.inject;

import android.content.Context;
import android.text.TextPaint;
import android.util.TypedValue;
import android.widget.TextView;

/** 单行按钮：放不下就自动缩小字号（最小 7sp），不换行、不裁字。 */
final class FitTextView extends TextView {
    private float minSp = 7f;
    private float preferSp = 12f;

    FitTextView(Context c) {
        super(c);
    }

    void setPreferSp(float sp) {
        preferSp = sp;
        setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(getContext(), (int) sp));
    }

    void setMinSp(float sp) {
        minSp = sp;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int mode = MeasureSpec.getMode(widthMeasureSpec);
        int avail = MeasureSpec.getSize(widthMeasureSpec);
        TextPaint paint = getPaint();
        float size = preferSp;
        if (mode != MeasureSpec.UNSPECIFIED && avail > 0 && getText() != null) {
            int padding = getCompoundPaddingLeft() + getCompoundPaddingRight();
            float limit = Math.max(1, avail - padding);
            while (size > minSp && paint.measureText(getText().toString()) > limit) {
                size -= 0.5f;
                setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dpPx(getContext(), (int) size));
                paint = getPaint();
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
    }
}
