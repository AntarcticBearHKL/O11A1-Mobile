package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;

/**
 * Cheap in-app frosted backdrop: the page behind the bar is captured at a
 * heavily reduced resolution and scaled back up with bilinear filtering, which
 * gives the soft material look without requiring RenderEffect or a blur
 * library. It is only refreshed when the bar itself lays out, never per frame.
 */
final class FrostedBackdropView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG
        | Paint.FILTER_BITMAP_FLAG);
    private Bitmap blurred;
    private View sourceView;
    private boolean capturing = false;
    private ViewTreeObserver observer;
    private final ViewTreeObserver.OnScrollChangedListener scrollListener =
        this::scheduleCapture;
    private final Runnable captureRunnable = () -> {
        capturing = false;
        capture();
        invalidate();
    };

    FrostedBackdropView(Context context) {
        super(context);
        setWillNotDraw(false);
        setBackgroundColor(0);
    }

    void setSource(View view) {
        sourceView = view;
        scheduleCapture();
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (changed) scheduleCapture();
    }

    private void scheduleCapture() {
        capturing = true;
        removeCallbacks(captureRunnable);
        postDelayed(captureRunnable, 160);
    }

    private void capture() {
        if (!isAttachedToWindow() || !(getParent() instanceof ViewGroup)) return;
        View source = sourceView;
        if (source == null) {
            ViewGroup parent = (ViewGroup) getParent();
            for (int i = 0; i < parent.getChildCount(); i++) {
                View child = parent.getChildAt(i);
                if (child.getWidth() > 0 && child.getHeight() > 0
                    && child.getVisibility() == VISIBLE) {
                    // MainActivity's content page is the first full-size child.
                    source = child;
                    sourceView = child;
                    break;
                }
            }
        }
        if (source == null || getWidth() <= 0 || getHeight() <= 0) return;
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        if (sourceWidth <= 1 || sourceHeight <= 1) return;
        int sampleWidth = Math.max(12, sourceWidth / 12);
        int sampleHeight = Math.max(12, sourceHeight / 12);
        Bitmap sample = Bitmap.createBitmap(sampleWidth, sampleHeight,
            Bitmap.Config.ARGB_8888);
        Canvas sampleCanvas = new Canvas(sample);
        float sx = sampleWidth / (float) sourceWidth;
        float sy = sampleHeight / (float) sourceHeight;
        sampleCanvas.scale(sx, sy);
        source.draw(sampleCanvas);

        int blurWidth = Math.max(6, sampleWidth / 2);
        int blurHeight = Math.max(6, sampleHeight / 2);
        Bitmap next = Bitmap.createBitmap(blurWidth, blurHeight,
            Bitmap.Config.ARGB_8888);
        Canvas blurCanvas = new Canvas(next);
        blurCanvas.drawBitmap(sample, null,
            new RectF(0, 0, blurWidth, blurHeight), paint);
        sample.recycle();
        if (blurred != null && !blurred.isRecycled()) blurred.recycle();
        blurred = next;
    }

    @Override protected void onDraw(Canvas canvas) {
        if (blurred == null || blurred.isRecycled() || getWidth() <= 0) return;
        View source = sourceView;
        if (source == null) return;
        int[] self = new int[2];
        int[] origin = new int[2];
        getLocationInWindow(self);
        source.getLocationInWindow(origin);
        float scale = blurred.getWidth() / (float) Math.max(1, source.getWidth());
        float left = (self[0] - origin[0]) * scale;
        float top = (self[1] - origin[1]) * scale;
        Rect src = new Rect(Math.round(left), Math.round(top),
            Math.round(left + getWidth() * scale),
            Math.round(top + getHeight() * scale));
        src.left = Math.max(0, Math.min(blurred.getWidth() - 1, src.left));
        src.top = Math.max(0, Math.min(blurred.getHeight() - 1, src.top));
        src.right = Math.max(src.left + 1, Math.min(blurred.getWidth(), src.right));
        src.bottom = Math.max(src.top + 1, Math.min(blurred.getHeight(), src.bottom));
        canvas.drawBitmap(blurred, src,
            new Rect(0, 0, getWidth(), getHeight()), paint);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        observer = getViewTreeObserver();
        if (observer != null && observer.isAlive()) {
            observer.addOnScrollChangedListener(scrollListener);
        }
        scheduleCapture();
    }

    @Override protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        removeCallbacks(captureRunnable);
        if (observer != null && observer.isAlive()) {
            observer.removeOnScrollChangedListener(scrollListener);
        }
        observer = null;
        if (blurred != null) {
            blurred.recycle();
            blurred = null;
        }
    }
}
