package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Flat settings progress bar: small rounded track filled by dragging. */
final class SettingsBarSlider extends View {
    interface OnValueChanged {
        void onChanged(float value);
    }

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float barHeight;
    private final float radius;
    private float value = 0f;
    private OnValueChanged listener;
    private boolean dragging = false;

    SettingsBarSlider(Context context) {
        super(context);
        barHeight = NativeTheme.dp(context, 12);
        radius = NativeTheme.dp(context, 6);
        int foreground = NativeTheme.foreground(context);
        trackPaint.setColor((foreground & 0x00FFFFFF) | 0x1A000000);
        fillPaint.setColor(NativeTheme.navBlue(context));
        setClickable(true);
        setFocusable(true);
    }

    void setValue(float newValue) {
        value = Math.max(0f, Math.min(1f, newValue));
        invalidate();
    }

    float getValue() {
        return value;
    }

    void setOnValueChangedListener(OnValueChanged newListener) {
        listener = newListener;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (getWidth() <= 0 || getHeight() <= 0) return;
        float top = (getHeight() - barHeight) / 2f;
        rect.set(0f, top, getWidth(), top + barHeight);
        canvas.drawRoundRect(rect, radius, radius, trackPaint);
        float filled = getWidth() * value;
        if (filled > 0.5f) {
            rect.set(0f, top, filled, top + barHeight);
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                update(event.getX());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    update(event.getX());
                    return true;
                }
                break;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    update(event.getX());
                    dragging = false;
                    performClick();
                    return true;
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                dragging = false;
                break;
            default:
                break;
        }
        return super.onTouchEvent(event);
    }

    @Override public boolean performClick() {
        super.performClick();
        return true;
    }

    private void update(float x) {
        if (getWidth() <= 0) return;
        float next = Math.max(0f, Math.min(1f, x / getWidth()));
        if (Math.abs(next - value) > 0.0001f) {
            value = next;
            invalidate();
            if (listener != null) listener.onChanged(value);
        }
    }
}
