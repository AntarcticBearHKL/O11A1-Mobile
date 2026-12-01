package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/**
 * Android port of the iOS precision ruler: half-second notches at a fixed
 * 12dp per second, a timestamp every fifth second, and a red needle at the
 * exact centre. The strip slides under the needle instead of filling.
 */
final class ProgressWheelView extends View {
    interface OnScrub {
        void onScrub(double ratio, boolean finished);
    }

    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint labelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bandPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint needlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private double progress = 0;
    private double durationSeconds = 0;
    private float spacingScale = 1f;
    private float lastX = 0;
    private OnScrub onScrub;

    ProgressWheelView(Context context) {
        super(context);
        setBackgroundColor(Color.TRANSPARENT);
        tickPaint.setStyle(Paint.Style.FILL);
        labelPaint.setTypeface(NativeTheme.numberTypeface());
        bandPaint.setStyle(Paint.Style.FILL);
        needlePaint.setStyle(Paint.Style.FILL);
    }

    void setOnScrub(OnScrub value) {
        onScrub = value;
    }

    void setProgress(long positionMs, long durationMs) {
        durationSeconds = Math.max(0, durationMs / 1000.0);
        progress = durationMs > 0
            ? Math.max(0, Math.min(1, positionMs / (double) durationMs)) : 0;
        invalidate();
    }

    @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY
            ? MeasureSpec.getSize(heightMeasureSpec)
            : NativeTheme.dp(getContext(), 48);
        setMeasuredDimension(width, height);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (getWidth() <= 1) return;
        Context context = getContext();
        boolean light = !NativeTheme.isDark(context);
        double total = Math.max(0, durationSeconds);
        double centerTime = Math.max(0, Math.min(total, progress * total));

        int accent = light ? 0xFF005FB8 : 0xFF3EA6FF;
        int dim = light ? 0xFF5F5F68 : 0xC69A9AA2;
        int faint = light ? 0xFF787882 : 0x8C9A9AA2;
        int aim = light ? 0xFFC6403A : 0xFFFF7066;

        float centerX = getWidth() / 2f;
        float bandWidth = NativeTheme.dp(context, 48);
        rect.set(centerX - bandWidth / 2f, NativeTheme.dp(context, 2),
            centerX + bandWidth / 2f, getHeight() - NativeTheme.dp(context, 4));
        bandPaint.setColor((accent & 0x00FFFFFF) | 0x29000000);
        canvas.drawRoundRect(rect, NativeTheme.dp(context, 7),
            NativeTheme.dp(context, 7), bandPaint);

        float labelTop = NativeTheme.dp(context, 2);
        float labelBottom = NativeTheme.dp(context, 17);
        float tickTop = NativeTheme.dp(context, 20);
        float tickBottom = getHeight() - NativeTheme.dp(context, 8);
        float tickHeight = Math.max(1, tickBottom - tickTop);
        float pxPerSecond = NativeTheme.dp(context, 12) * spacingScale;
        double halfSpan = (getWidth() / 2.0) / Math.max(1, pxPerSecond);
        double start = centerTime - halfSpan;
        double end = centerTime + halfSpan;
        int first = (int) Math.ceil(start / 0.5);
        int last = (int) Math.floor(end / 0.5);
        float fade = Math.min(NativeTheme.dp(context, 22), getWidth() * 0.075f);
        labelPaint.setTextSize(NativeTheme.dp(context, 8.5f));

        for (int index = first; index <= last; index++) {
            double seconds = index * 0.5;
            float x = (float) (centerX + (seconds - centerTime) * pxPerSecond);
            if (x < -NativeTheme.dp(context, 30)
                || x > getWidth() + NativeTheme.dp(context, 30)) continue;
            boolean major = index % 10 == 0;
            boolean second = index % 2 == 0;
            boolean inRange = seconds >= 0 && seconds <= total;
            boolean atAim = Math.abs(x - centerX) < 1;
            float edge = Math.min(1f, Math.min(x / Math.max(1, fade),
                (getWidth() - x) / Math.max(1, fade)));
            int alpha = (int) (255 * Math.max(0f, Math.min(1f, edge)));

            if (!atAim) {
                float height;
                float width;
                int color;
                if (!inRange) {
                    height = tickHeight;
                    width = 1;
                    color = faint;
                } else if (major) {
                    height = tickHeight;
                    width = NativeTheme.dp(context, 1.6f);
                    color = accent;
                } else if (second) {
                    height = tickHeight * 2f / 3f;
                    width = 1;
                    color = dim;
                } else {
                    height = tickHeight / 3f;
                    width = 1;
                    color = faint;
                }
                tickPaint.setColor(color);
                tickPaint.setAlpha(alpha);
                rect.set(x - width / 2f, tickBottom - height,
                    x + width / 2f, tickBottom);
                canvas.drawRoundRect(rect, NativeTheme.dp(context, 0.5f),
                    NativeTheme.dp(context, 0.5f), tickPaint);
            }

            if (inRange && major
                && x >= NativeTheme.dp(context, 30)
                && x <= getWidth() - NativeTheme.dp(context, 30)) {
                String text = timeText(seconds);
                labelPaint.setColor(dim);
                labelPaint.setAlpha(alpha);
                float width = labelPaint.measureText(text);
                canvas.drawText(text, x - width / 2f,
                    labelTop + NativeTheme.dp(context, 1) + labelPaint.getTextSize(),
                    labelPaint);
            }
        }

        needlePaint.setColor(aim);
        rect.set(centerX - NativeTheme.dp(context, 1), labelBottom,
            centerX + NativeTheme.dp(context, 1), getHeight() - NativeTheme.dp(context, 2));
        canvas.drawRoundRect(rect, NativeTheme.dp(context, 1),
            NativeTheme.dp(context, 1), needlePaint);
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = event.getX();
                return true;
            case MotionEvent.ACTION_MOVE:
                float x = event.getX();
                float delta = x - lastX;
                lastX = x;
                if (durationSeconds > 0) {
                    double pxPerSecond = NativeTheme.dp(getContext(), 12) * spacingScale;
                    progress = Math.max(0, Math.min(1,
                        progress - delta / (durationSeconds * pxPerSecond)));
                } else {
                    progress = Math.max(0, Math.min(1, x / Math.max(1, getWidth())));
                }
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

    private static String timeText(double seconds) {
        int total = (int) Math.round(Math.max(0, seconds));
        if (total >= 3600) {
            return String.format(java.util.Locale.CHINA, "%d:%02d:%02d",
                total / 3600, (total % 3600) / 60, total % 60);
        }
        return String.format(java.util.Locale.CHINA, "%02d:%02d",
            total / 60, total % 60);
    }
}
