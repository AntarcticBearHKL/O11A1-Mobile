package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.MotionEvent;
import android.view.View;

/** Settings progress row: title and value sit inside a soft-blue bar. */
final class SettingsBarSlider extends View {
    interface OnValueChanged {
        void onChanged(float value);
    }

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint valuePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float radius;
    private final float inset;
    private final float borderWidth;
    private float value = 0f;
    private String title = "";
    private String valueText = "";
    private OnValueChanged listener;
    private boolean dragging = false;

    SettingsBarSlider(Context context) {
        super(context);
        radius = NativeTheme.dp(context, 6);
        inset = NativeTheme.dp(context, 8);
        borderWidth = Math.max(1, NativeTheme.dp(context, 1));
        trackPaint.setColor(NativeTheme.navSoft(context));
        fillPaint.setColor(NativeTheme.navBlue(context));
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(borderWidth);
        titlePaint.setTextSize(NativeTheme.dp(context, 13.5f));
        titlePaint.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        titlePaint.setColor(NativeTheme.secondary(context));
        valuePaint.setTextSize(NativeTheme.dp(context, 12));
        valuePaint.setTypeface(NativeTheme.numberTypeface());
        valuePaint.setColor(NativeTheme.secondary(context));
        valuePaint.setTextAlign(Paint.Align.RIGHT);
        setClickable(true);
        setFocusable(true);
    }

    void configure(String title, String valueText, float value) {
        this.title = title == null ? "" : title;
        this.valueText = valueText == null ? "" : valueText;
        setValue(value);
    }

    void setValue(float newValue) {
        value = Math.max(0f, Math.min(1f, newValue));
        invalidate();
    }

    void setValueText(String text) {
        valueText = text == null ? "" : text;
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
        rect.set(0f, 0f, getWidth(), getHeight());
        canvas.drawRoundRect(rect, radius, radius, trackPaint);
        float filled = getWidth() * value;
        if (filled > 0.5f) {
            rect.set(0f, 0f, filled, getHeight());
            canvas.drawRoundRect(rect, radius, radius, fillPaint);
        }

        float half = borderWidth / 2f;
        rect.set(half, half, getWidth() - half, getHeight() - half);
        borderPaint.setColor(
            (NativeTheme.navBlue(getContext()) & 0x00FFFFFF) | 0x66000000);
        canvas.drawRoundRect(rect, radius, radius, borderPaint);

        float centerY = getHeight() / 2f;
        float titleBaseline = centerY -
            (titlePaint.ascent() + titlePaint.descent()) / 2f;
        float valueBaseline = centerY -
            (valuePaint.ascent() + valuePaint.descent()) / 2f;
        float valueX = getWidth() - inset;

        titlePaint.setColor(NativeTheme.secondary(getContext()));
        valuePaint.setColor(NativeTheme.secondary(getContext()));
        canvas.drawText(title, inset, titleBaseline, titlePaint);
        canvas.drawText(valueText, valueX, valueBaseline, valuePaint);

        if (filled > 0.5f) {
            canvas.save();
            canvas.clipRect(0f, 0f, filled, getHeight());
            titlePaint.setColor(Color.WHITE);
            valuePaint.setColor(Color.WHITE);
            canvas.drawText(title, inset, titleBaseline, titlePaint);
            canvas.drawText(valueText, valueX, valueBaseline, valuePaint);
            canvas.restore();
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
