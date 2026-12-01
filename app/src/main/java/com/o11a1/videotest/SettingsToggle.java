package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;

/** Settings switch: a rounded ON/OFF bar matching the progress row height. */
final class SettingsToggle extends View {
    interface OnCheckedChangeListener {
        void onCheckedChanged(SettingsToggle view, boolean checked);
    }

    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int accentColor;
    private boolean checked = false;
    private OnCheckedChangeListener listener;

    SettingsToggle(Context context) {
        super(context);
        accentColor = NativeTheme.navBlue(context);
        textPaint.setTextSize(NativeTheme.dp(context, 12.5f));
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        textPaint.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
        setFocusable(true);
        updateAppearance();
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
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        if (listener != null) listener.onCheckedChanged(this, checked);
    }

    private void updateAppearance() {
        textPaint.setColor(checked ? accentColor : NativeTheme.secondary(getContext()));
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (getWidth() <= 0 || getHeight() <= 0) return;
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
