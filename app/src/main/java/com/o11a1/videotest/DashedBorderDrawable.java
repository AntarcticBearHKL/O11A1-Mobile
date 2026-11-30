package com.o11a1.videotest;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Transparent rounded rectangle border drawn with a dashed line. */
final class DashedBorderDrawable extends Drawable {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float radius;

    DashedBorderDrawable(int color, float radius, float strokeWidth,
                         float dash, float gap) {
        this.radius = radius;
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(color);
        paint.setStrokeWidth(Math.max(1f, strokeWidth));
        paint.setPathEffect(new DashPathEffect(
            new float[]{Math.max(1f, dash), Math.max(1f, gap)}, 0));
    }

    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        float inset = paint.getStrokeWidth() / 2f;
        rect.set(bounds.left + inset, bounds.top + inset,
            bounds.right - inset, bounds.bottom - inset);
        canvas.drawRoundRect(rect, radius, radius, paint);
    }

    @Override public void setAlpha(int alpha) {
        paint.setAlpha(alpha);
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter filter) {
        paint.setColorFilter(filter);
        invalidateSelf();
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
