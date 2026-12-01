package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** The iOS 36-cell block progress: blue cells for played media. */
final class GridProgressView extends View {
    interface OnScrub {
        void onScrub(double ratio, boolean finished);
    }

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private double progress = 0;
    private float lastX = 0;
    private float startY = 0;
    private OnScrub onScrub;

    GridProgressView(Context context) {
        super(context);
        setBackgroundColor(0);
    }

    void setOnScrub(OnScrub value) {
        onScrub = value;
    }

    void setProgress(long positionMs, long durationMs) {
        progress = durationMs > 0
            ? Math.max(0, Math.min(1, positionMs / (double) durationMs))
            : 0;
        invalidate();
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec),
            NativeTheme.dp(getContext(), 18));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (getWidth() <= 1) return;
        boolean light = !NativeTheme.isDark(getContext());
        int blocks = 36;
        float gap = NativeTheme.dp(getContext(), 3);
        float cellWidth = (getWidth() - gap * (blocks - 1)) / blocks;
        if (cellWidth <= 0) return;
        float cellHeight = Math.min(NativeTheme.dp(getContext(), 18), getHeight());
        float y = (getHeight() - cellHeight) / 2f;
        float fraction = (float) Math.max(0, Math.min(1, progress));
        int filled = (int) Math.ceil(fraction * blocks - 1e-6);
        int played = light ? 0xFF2F7CF6 : 0xFF54A7FF;
        int empty = light ? 0x1F000000 : 0x24FFFFFF;
        for (int index = 0; index < blocks; index++) {
            float left = index * (cellWidth + gap);
            rect.set(left, y, left + cellWidth, y + cellHeight);
            paint.setColor(index < filled ? played : empty);
            canvas.drawRoundRect(rect, NativeTheme.dp(getContext(), 2),
                NativeTheme.dp(getContext(), 2), paint);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = event.getX();
                startY = event.getY();
                progress = Math.max(0, Math.min(1,
                    event.getX() / Math.max(1f, getWidth())));
                invalidate();
                if (onScrub != null) onScrub.onScrub(progress, false);
                return true;
            case MotionEvent.ACTION_MOVE:
                float x = event.getX();
                float dx = x - lastX;
                lastX = x;
                float liftDp = (startY - event.getY())
                    / getResources().getDisplayMetrics().density;
                float damping = (float) Math.pow(0.5,
                    Math.max(0, liftDp - 6) / 80.0);
                progress = Math.max(0, Math.min(1,
                    progress + (dx / Math.max(1f, getWidth())) * damping));
                invalidate();
                if (onScrub != null) onScrub.onScrub(progress, false);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (onScrub != null) onScrub.onScrub(progress, true);
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }
}
