package com.o11a1.videotest;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/**
 * Flat line-drawn Bilibili splash used while the very first home feed page is
 * loading. The TV outline draws itself and the play glyph follows.
 */
final class HomeLoadingView extends FrameLayout {
    private final LineView lineView;
    private ValueAnimator drawAnimator;
    private boolean finishing = false;

    HomeLoadingView(Context context) {
        super(context);
        setBackgroundColor(NativeTheme.background(context));
        lineView = new LineView(context);
        addView(lineView, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    void start() {
        if (drawAnimator != null || finishing) return;
        drawAnimator = ValueAnimator.ofFloat(0f, 1f);
        drawAnimator.setDuration(850);
        drawAnimator.setInterpolator(new DecelerateInterpolator());
        drawAnimator.addUpdateListener(value ->
            lineView.setDrawProgress((float) value.getAnimatedValue()));
        drawAnimator.start();
    }

    void finish(Runnable completion) {
        if (finishing) return;
        finishing = true;
        animate().alpha(0f).scaleX(0.985f).scaleY(0.985f)
            .setDuration(250).withEndAction(completion).start();
    }

    void destroy() {
        if (drawAnimator != null) {
            drawAnimator.cancel();
            drawAnimator = null;
        }
    }

    private final class LineView extends View {
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint playFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint wordPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path body = new Path();
        private final Path antennae = new Path();
        private final Path play = new Path();
        private final Path segment = new Path();
        private PathMeasure bodyMeasure;
        private PathMeasure antennaMeasure;
        private PathMeasure playMeasure;
        private float draw = 0f;
        private float wordBaseline = 0f;

        LineView(Context context) {
            super(context);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dp(3f));
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setColor(NativeTheme.ACCENT);

            playFill.setStyle(Paint.Style.FILL);
            playFill.setColor(0xFF00AEEC);

            wordPaint.setAntiAlias(true);
            wordPaint.setTextAlign(Paint.Align.CENTER);
            wordPaint.setTextSize(sp(12));
            wordPaint.setTypeface(android.graphics.Typeface.create(
                "sans-serif-medium", android.graphics.Typeface.NORMAL));
            wordPaint.setColor(NativeTheme.secondary(context));
            wordPaint.setAlpha(184);
            wordPaint.setLetterSpacing(0.12f);
        }

        void setDrawProgress(float value) {
            draw = Math.max(0f, Math.min(1f, value));
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            build();
        }

        private void build() {
            float cx = getWidth() / 2f;
            float top = getHeight() / 2f - dp(60);
            RectF tv = new RectF(cx - dp(46), top + dp(18),
                cx + dp(46), top + dp(78));
            body.reset();
            body.addRoundRect(tv, dp(13), dp(13), Path.Direction.CW);
            bodyMeasure = new PathMeasure(body, false);

            antennae.reset();
            antennae.moveTo(cx - dp(8), tv.top);
            antennae.lineTo(cx - dp(25), top + 1);
            antennae.moveTo(cx + dp(8), tv.top);
            antennae.lineTo(cx + dp(25), top + 1);
            antennaMeasure = new PathMeasure(antennae, false);

            play.reset();
            play.moveTo(cx - dp(8), tv.centerY() - dp(10));
            play.lineTo(cx - dp(8), tv.centerY() + dp(10));
            play.lineTo(cx + dp(11), tv.centerY());
            play.close();
            playMeasure = new PathMeasure(play, false);

            wordBaseline = top + dp(108);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (bodyMeasure == null) build();
            float wordAlpha = Math.max(0f, Math.min(1f, (draw - 0.55f) / 0.35f));
            wordPaint.setAlpha((int) (184 * wordAlpha));

            // TV outline: draws left-to-right first.
            drawPart(canvas, bodyMeasure, draw, stroke);
            // Antennae follow a little later.
            drawPart(canvas, antennaMeasure,
                Math.max(0f, Math.min(1f, (draw - 0.22f) / 0.45f)), stroke);
            // Play glyph, in Bilibili blue; fills in as the outline draws.
            float playProgress = Math.max(0f, Math.min(1f, (draw - 0.55f) / 0.4f));
            Paint playPaint = new Paint(stroke);
            playPaint.setColor(0xFF00AEEC);
            if (playProgress > 0f) {
                playFill.setAlpha((int) (255 * playProgress));
                canvas.drawPath(play, playFill);
            }
            drawPart(canvas, playMeasure, playProgress, playPaint);

            if (wordAlpha > 0f) {
                canvas.drawText("bilibili", getWidth() / 2f, wordBaseline, wordPaint);
            }
        }

        private void drawPart(Canvas canvas, PathMeasure measure, float progress, Paint paint) {
            if (measure == null || progress <= 0f) return;
            segment.reset();
            measure.getSegment(0, measure.getLength() * progress, segment, true);
            canvas.drawPath(segment, paint);
        }

        private float dp(float value) {
            return NativeTheme.dp(getContext(), value);
        }

        private float sp(float value) {
            return value * getResources().getDisplayMetrics().scaledDensity;
        }
    }
}
