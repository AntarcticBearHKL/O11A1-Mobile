package com.o11a1.videotest;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PathMeasure;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;

/**
 * Flat line-drawn Bilibili splash used while the very first home feed page is
 * loading. The TV outline draws itself, then the solid play glyph pops in as
 * one piece.
 */
final class HomeLoadingView extends FrameLayout {
    private final LineView lineView;
    private ValueAnimator drawAnimator;
    private ValueAnimator playAnimator;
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

        playAnimator = ValueAnimator.ofFloat(0f, 1f);
        playAnimator.setStartDelay(560);
        playAnimator.setDuration(340);
        playAnimator.setInterpolator(new OvershootInterpolator(1.6f));
        playAnimator.addUpdateListener(value ->
            lineView.setPlayProgress((float) value.getAnimatedValue()));
        playAnimator.start();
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
        if (playAnimator != null) {
            playAnimator.cancel();
            playAnimator = null;
        }
    }

    private final class LineView extends View {
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint playFill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path body = new Path();
        private final Path antennae = new Path();
        private final Path play = new Path();
        private final Path segment = new Path();
        private PathMeasure bodyMeasure;
        private PathMeasure antennaMeasure;
        private float draw = 0f;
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

        void setDrawProgress(float value) {
            draw = Math.max(0f, Math.min(1f, value));
            invalidate();
        }

        void setPlayProgress(float value) {
            playScale = 0.55f + 0.45f * value;
            playAlpha = Math.max(0f, Math.min(1f, value * 3f));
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
            playCenterX = cx + dp(1.5f);
            playCenterY = tv.centerY();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (bodyMeasure == null) build();

            // TV outline: draws left-to-right first.
            drawPart(canvas, bodyMeasure, draw, stroke);
            // Antennae follow a little later.
            drawPart(canvas, antennaMeasure,
                Math.max(0f, Math.min(1f, (draw - 0.22f) / 0.45f)), stroke);

            // Solid play glyph pops in as one piece, no outline drawing.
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

        private void drawPart(Canvas canvas, PathMeasure measure, float progress, Paint paint) {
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
