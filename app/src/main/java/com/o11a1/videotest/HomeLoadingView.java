package com.o11a1.videotest;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;

/**
 * Flat line-drawn Bilibili splash used while the very first home feed page is
 * loading. Mirrors HomeLoadingView.swift: the television body draws itself,
 * both antennae follow a little later, then the solid play glyph pops in.
 */
final class HomeLoadingView extends FrameLayout {
    private final LineView lineView;
    private ValueAnimator bodyAnimator;
    private ValueAnimator antennaAnimator;
    private ValueAnimator playAnimator;
    private ValueAnimator playFadeAnimator;
    private boolean finishing = false;

    HomeLoadingView(Context context) {
        super(context);
        setBackgroundColor(NativeTheme.background(context));
        lineView = new LineView(context);
        addView(lineView, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    void start() {
        if (bodyAnimator != null || finishing) return;

        bodyAnimator = ValueAnimator.ofFloat(0f, 1f);
        bodyAnimator.setDuration(780);
        bodyAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        bodyAnimator.addUpdateListener(value ->
            lineView.setBodyProgress((float) value.getAnimatedValue()));
        bodyAnimator.start();

        antennaAnimator = ValueAnimator.ofFloat(0f, 1f);
        antennaAnimator.setStartDelay(260);
        antennaAnimator.setDuration(340);
        antennaAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        antennaAnimator.addUpdateListener(value ->
            lineView.setAntennaProgress((float) value.getAnimatedValue()));
        antennaAnimator.start();

        playAnimator = ValueAnimator.ofFloat(0f, 1f);
        playAnimator.setStartDelay(560);
        playAnimator.setDuration(300);
        playAnimator.setInterpolator(new OvershootInterpolator(1.2f));
        playAnimator.addUpdateListener(value ->
            lineView.setPlayProgress((float) value.getAnimatedValue()));
        playAnimator.start();

        playFadeAnimator = ValueAnimator.ofFloat(0f, 1f);
        playFadeAnimator.setStartDelay(560);
        playFadeAnimator.setDuration(160);
        playFadeAnimator.addUpdateListener(value ->
            lineView.setPlayAlpha((float) value.getAnimatedValue()));
        playFadeAnimator.start();
    }

    void finish(Runnable completion) {
        if (finishing) return;
        finishing = true;
        animate().alpha(0f).scaleX(0.985f).scaleY(0.985f)
            .setDuration(260).withEndAction(completion).start();
    }

    void destroy() {
        for (ValueAnimator animator : new ValueAnimator[]{
            bodyAnimator, antennaAnimator, playAnimator, playFadeAnimator}) {
            if (animator != null) animator.cancel();
        }
        bodyAnimator = null;
        antennaAnimator = null;
        playAnimator = null;
        playFadeAnimator = null;
    }

    private final class LineView extends View {
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint playFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path body = new Path();
        private final Path leftAntenna = new Path();
        private final Path rightAntenna = new Path();
        private final Path play = new Path();
        private final Path segment = new Path();
        private PathMeasure bodyMeasure;
        private PathMeasure leftMeasure;
        private PathMeasure rightMeasure;
        private float bodyProgress = 0f;
        private float antennaProgress = 0f;
        private float playScale = 0.55f;
        private float playAlpha = 0f;
        private float playCenterX = 0f;
        private float playCenterY = 0f;

        LineView(Context context) {
            super(context);
            stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(dp(6f));
            stroke.setStrokeCap(Paint.Cap.ROUND);
            stroke.setStrokeJoin(Paint.Join.ROUND);
            stroke.setColor(NativeTheme.ACCENT);

            playFill.setStyle(Paint.Style.FILL);
            playFill.setColor(0xFF00AEEC);
        }

        void setBodyProgress(float value) {
            bodyProgress = Math.max(0f, Math.min(1f, value));
            invalidate();
        }

        void setAntennaProgress(float value) {
            antennaProgress = Math.max(0f, Math.min(1f, value));
            invalidate();
        }

        void setPlayProgress(float value) {
            playScale = 0.55f + 0.45f * Math.max(0f, Math.min(1f, value));
            invalidate();
        }

        void setPlayAlpha(float value) {
            playAlpha = Math.max(0f, Math.min(1f, value));
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            build();
        }

        private void build() {
            float cx = getWidth() / 2f;
            float top = getHeight() / 2f - dp(40);
            RectF tv = new RectF(cx - dp(46), top + dp(18),
                cx + dp(46), top + dp(78));
            body.reset();
            body.addRoundRect(tv, dp(13), dp(13), Path.Direction.CW);
            bodyMeasure = new PathMeasure(body, false);

            // Two independent contours: measuring one combined path only
            // covered the first antenna, which is why the right one vanished.
            leftAntenna.reset();
            leftAntenna.moveTo(cx - dp(8), tv.top);
            leftAntenna.lineTo(cx - dp(25), top + 1);
            leftMeasure = new PathMeasure(leftAntenna, false);

            rightAntenna.reset();
            rightAntenna.moveTo(cx + dp(8), tv.top);
            rightAntenna.lineTo(cx + dp(25), top + 1);
            rightMeasure = new PathMeasure(rightAntenna, false);

            play.reset();
            play.moveTo(cx - dp(8), tv.centerY() - dp(10));
            play.lineTo(cx - dp(8), tv.centerY() + dp(10));
            play.lineTo(cx + dp(11), tv.centerY());
            play.close();
            playCenterX = cx + dp(1.5f);
            playCenterY = tv.centerY();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (bodyMeasure == null) build();

            drawPart(canvas, bodyMeasure, bodyProgress, stroke);
            drawPart(canvas, leftMeasure, antennaProgress, stroke);
            drawPart(canvas, rightMeasure, antennaProgress, stroke);

            if (playAlpha > 0f) {
                playFill.setAlpha((int) (255 * playAlpha));
                canvas.save();
                canvas.translate(playCenterX, playCenterY);
                canvas.scale(playScale, playScale);
                canvas.translate(-playCenterX, -playCenterY);
                canvas.drawPath(play, playFill);
                canvas.restore();
            }
        }

        private void drawPart(Canvas canvas, PathMeasure measure,
                              float progress, Paint paint) {
            if (measure == null || progress <= 0f) return;
            segment.reset();
            measure.getSegment(0, measure.getLength() * progress, segment, true);
            canvas.drawPath(segment, paint);
        }

        private float dp(float value) {
            return NativeTheme.dp(getContext(), value);
        }
    }
}
