package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/* JADX INFO: loaded from: classes3.dex */
final class FrostedGlyphView extends View {
    private static final int SHADOW_COLOR = 1929379840;
    private static final int SOLID_COLOR = -1;
    private final Path glyphPath;
    private final Paint solid;

    interface FrameSource {
        Bitmap frame();
    }

    FrostedGlyphView(Context context) {
        super(context);
        this.solid = new Paint(1);
        this.glyphPath = new Path();
        setWillNotDraw(false);
        setLayerType(1, null);
        this.solid.setColor(-1);
        this.solid.setShadowLayer(dp(8.0f), 0.0f, dp(1.5f), SHADOW_COLOR);
    }

    void setFrameSource(FrameSource source) {
    }

    @Override // android.view.View
    protected void onDraw(Canvas canvas) {
        float width = getWidth();
        float height = getHeight();
        if (width <= 0.0f || height <= 0.0f) {
            return;
        }
        buildGlyphPath(width, height);
        canvas.drawPath(this.glyphPath, this.solid);
    }

    private void buildGlyphPath(float width, float height) {
        this.glyphPath.reset();
        float barWidth = dp(12.0f);
        float barHeight = dp(44.0f);
        float gap = dp(11.0f);
        float radius = dp(3.5f);
        float left = ((width - (barWidth * 2.0f)) - gap) / 2.0f;
        float top = (height - barHeight) / 2.0f;
        this.glyphPath.addRoundRect(left, top, left + barWidth, top + barHeight, radius, radius, Path.Direction.CW);
        this.glyphPath.addRoundRect(left + barWidth + gap, top, (2.0f * barWidth) + left + gap, top + barHeight, radius, radius, Path.Direction.CW);
    }

    private float dp(float value) {
        return getResources().getDisplayMetrics().density * value;
    }
}
