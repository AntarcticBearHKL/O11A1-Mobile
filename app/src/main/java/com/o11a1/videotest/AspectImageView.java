package com.o11a1.videotest;

import android.content.Context;
import android.util.AttributeSet;
import android.widget.ImageView;

/** ImageView whose height follows a fixed height/width ratio. */
final class AspectImageView extends ImageView {
    private float ratio = 1f;

    AspectImageView(Context context) {
        super(context);
    }

    AspectImageView(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    void setAspect(float value) {
        ratio = value > 0f ? value : 1f;
        requestLayout();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        if (MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED) {
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        int height = Math.max(1, Math.round(width * ratio));
        setMeasuredDimension(width, height);
    }
}
