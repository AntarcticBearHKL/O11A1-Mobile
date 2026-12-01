package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

/** Settings switch: a rounded ON/OFF bar matching the progress row height. */
final class SettingsToggle extends View {
    interface OnCheckedChangeListener {
        void onCheckedChanged(SettingsToggle view, boolean checked);
    }

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final float radius;
    private final float borderWidth;
    private int accentColor;
    private int softColor;
    private boolean checked = false;
    private OnCheckedChangeListener listener;

    SettingsToggle(Context context) {
        super(context);
        radius = NativeTheme.dp(context, 6);
        borderWidth = Math.max(1, NativeTheme.dp(context, 1));
        accentColor = NativeTheme.navBlue(context);
        softColor = NativeTheme.navSoft(context);
        borderPaint.setStyle(Paint.Style.STROKE);
        borderPaint.setStrokeWidth(borderWidth);
        textPaint.setTextSize(NativeTheme.dp(context, 12.5f));
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        textPaint.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
        setFocusable(true);
        updateAppearance();
    }

    void setAccentColor(int accent, int soft) {
        accentColor = accent;
        softColor = soft;
        updateAppearance();
        invalidate();
    }

    void setOnCheckedChangeListener(OnCheckedChangeListener newListener) {
        listener = newListener;
    }

    boolean isChecked() {
        return checked;
    }

    void setChecked(boolean value) {
        if (checked == value) return;
        checked = value;
        updateAppearance();
        invalidate();
    }

    void toggle() {
        setChecked(!checked);
        if (listener != null) listener.onCheckedChanged(this, checked);
    }

    private void updateAppearance() {
        trackPaint.setColor(softColor);
        textPaint.setColor(checked ? accentColor : NativeTheme.secondary(getContext()));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (getWidth() <= 0 || getHeight() <= 0) return;
        if (checked) {
            rect.set(0f, 0f, getWidth(), getHeight());
            canvas.drawRoundRect(rect, radius, radius, trackPaint);
        }
        float half = borderWidth / 2f;
        rect.set(half, half, getWidth() - half, getHeight() - half);
        borderPaint.setColor(checked
            ? (accentColor & 0x00FFFFFF) | 0x8C000000
            : (accentColor & 0x00FFFFFF) | 0x40000000);
        canvas.drawRoundRect(rect, radius, radius, borderPaint);
        float baseline = getHeight() / 2f - (textPaint.ascent() + textPaint.descent()) / 2f;
        canvas.drawText(checked ? "ON" : "OFF",
            getWidth() / 2f, baseline, textPaint);
    }

    @Override protected void drawableStateChanged() {
        super.drawableStateChanged();
        setAlpha(isPressed() ? 0.82f : 1f);
    }

    @Override public boolean performClick() {
        super.performClick();
        toggle();
        return true;
    }
}
