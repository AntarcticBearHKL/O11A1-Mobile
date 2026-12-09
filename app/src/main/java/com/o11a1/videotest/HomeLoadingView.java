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

/* JADX INFO: loaded from: classes3.dex */
final class HomeLoadingView extends FrameLayout {
    private ValueAnimator antennaAnimator;
    private ValueAnimator bodyAnimator;
    private boolean finishing;
    private final LineView lineView;
    private ValueAnimator playAnimator;
    private ValueAnimator playFadeAnimator;

    HomeLoadingView(Context context) {
        super(context);
        this.finishing = false;
        setBackgroundColor(NativeTheme.background(context));
        this.lineView = new LineView(context);
        addView(this.lineView, new FrameLayout.LayoutParams(-1, -1));
    }

    void start() {
        if (this.bodyAnimator != null || this.finishing) {
            return;
        }
        this.bodyAnimator = ValueAnimator.ofFloat(0.0f, 1.0f);
        this.bodyAnimator.setDuration(780L);
        this.bodyAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        this.bodyAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
        final HomeLoadingView f$0 = HomeLoadingView.this; // from class: com.o11a1.videotest.HomeLoadingView$$ExternalSyntheticLambda0
            @Override // android.animation.ValueAnimator.AnimatorUpdateListener
            public final void onAnimationUpdate(ValueAnimator valueAnimator) {
                this.f$0.lambda$start$0(valueAnimator);
            }
        });
        this.bodyAnimator.start();
        this.antennaAnimator = ValueAnimator.ofFloat(0.0f, 1.0f);
        this.antennaAnimator.setStartDelay(260L);
        this.antennaAnimator.setDuration(340L);
        this.antennaAnimator.setInterpolator(new AccelerateDecelerateInterpolator());
        this.antennaAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
        final HomeLoadingView f$0 = HomeLoadingView.this; // from class: com.o11a1.videotest.HomeLoadingView$$ExternalSyntheticLambda1
            @Override // android.animation.ValueAnimator.AnimatorUpdateListener
            public final void onAnimationUpdate(ValueAnimator valueAnimator) {
                this.f$0.lambda$start$1(valueAnimator);
            }
        });
        this.antennaAnimator.start();
        this.playAnimator = ValueAnimator.ofFloat(0.0f, 1.0f);
        this.playAnimator.setStartDelay(560L);
        this.playAnimator.setDuration(300L);
        this.playAnimator.setInterpolator(new OvershootInterpolator(1.2f));
        this.playAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
        final HomeLoadingView f$0 = HomeLoadingView.this; // from class: com.o11a1.videotest.HomeLoadingView$$ExternalSyntheticLambda2
            @Override // android.animation.ValueAnimator.AnimatorUpdateListener
            public final void onAnimationUpdate(ValueAnimator valueAnimator) {
                this.f$0.lambda$start$2(valueAnimator);
            }
        });
        this.playAnimator.start();
        this.playFadeAnimator = ValueAnimator.ofFloat(0.0f, 1.0f);
        this.playFadeAnimator.setStartDelay(560L);
        this.playFadeAnimator.setDuration(160L);
        this.playFadeAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
        final HomeLoadingView f$0 = HomeLoadingView.this; // from class: com.o11a1.videotest.HomeLoadingView$$ExternalSyntheticLambda3
            @Override // android.animation.ValueAnimator.AnimatorUpdateListener
            public final void onAnimationUpdate(ValueAnimator valueAnimator) {
                this.f$0.lambda$start$3(valueAnimator);
            }
        });
        this.playFadeAnimator.start();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$start$0(ValueAnimator value) {
        this.lineView.setBodyProgress(((Float) value.getAnimatedValue()).floatValue());
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$start$1(ValueAnimator value) {
        this.lineView.setAntennaProgress(((Float) value.getAnimatedValue()).floatValue());
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$start$2(ValueAnimator value) {
        this.lineView.setPlayProgress(((Float) value.getAnimatedValue()).floatValue());
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$start$3(ValueAnimator value) {
        this.lineView.setPlayAlpha(((Float) value.getAnimatedValue()).floatValue());
    }

    void finish(Runnable completion) {
        if (this.finishing) {
            return;
        }
        this.finishing = true;
        animate().alpha(0.0f).scaleX(0.985f).scaleY(0.985f).setDuration(260L).withEndAction(completion).start();
    }

    void destroy() {
        ValueAnimator[] valueAnimatorArr = {this.bodyAnimator, this.antennaAnimator, this.playAnimator, this.playFadeAnimator};
        for (int i = 0; i < 4; i++) {
            ValueAnimator animator = valueAnimatorArr[i];
            if (animator != null) {
                animator.cancel();
            }
        }
        this.bodyAnimator = null;
        this.antennaAnimator = null;
        this.playAnimator = null;
        this.playFadeAnimator = null;
    }

    private final class LineView extends View {
        private float antennaProgress;
        private final Path body;
        private PathMeasure bodyMeasure;
        private float bodyProgress;
        private final Path leftAntenna;
        private PathMeasure leftMeasure;
        private final Path play;
        private float playAlpha;
        private float playCenterX;
        private float playCenterY;
        private final Paint playFill;
        private float playScale;
        private final Path rightAntenna;
        private PathMeasure rightMeasure;
        private final Path segment;
        private final Paint stroke;

        LineView(Context context) {
            super(context);
            this.stroke = new Paint(1);
            this.playFill = new Paint(1);
            this.body = new Path();
            this.leftAntenna = new Path();
            this.rightAntenna = new Path();
            this.play = new Path();
            this.segment = new Path();
            this.bodyProgress = 0.0f;
            this.antennaProgress = 0.0f;
            this.playScale = 0.55f;
            this.playAlpha = 0.0f;
            this.playCenterX = 0.0f;
            this.playCenterY = 0.0f;
            this.stroke.setStyle(Paint.Style.STROKE);
            this.stroke.setStrokeWidth(dp(6.0f));
            this.stroke.setStrokeCap(Paint.Cap.ROUND);
            this.stroke.setStrokeJoin(Paint.Join.ROUND);
            this.stroke.setColor(-41867);
            this.playFill.setStyle(Paint.Style.FILL);
            this.playFill.setColor(-16732436);
        }

        void setBodyProgress(float value) {
            this.bodyProgress = Math.max(0.0f, Math.min(1.0f, value));
            invalidate();
        }

        void setAntennaProgress(float value) {
            this.antennaProgress = Math.max(0.0f, Math.min(1.0f, value));
            invalidate();
        }

        void setPlayProgress(float value) {
            this.playScale = (Math.max(0.0f, Math.min(1.0f, value)) * 0.45f) + 0.55f;
            invalidate();
        }

        void setPlayAlpha(float value) {
            this.playAlpha = Math.max(0.0f, Math.min(1.0f, value));
            invalidate();
        }

        @Override // android.view.View
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            build();
        }

        private void build() {
            float cx = getWidth() / 2.0f;
            float top = (getHeight() / 2.0f) - dp(40.0f);
            RectF tv = new RectF(cx - dp(46.0f), dp(18.0f) + top, dp(46.0f) + cx, dp(78.0f) + top);
            this.body.reset();
            this.body.addRoundRect(tv, dp(13.0f), dp(13.0f), Path.Direction.CW);
            this.bodyMeasure = new PathMeasure(this.body, false);
            this.leftAntenna.reset();
            this.leftAntenna.moveTo(cx - dp(8.0f), tv.top);
            this.leftAntenna.lineTo(cx - dp(25.0f), top + 1.0f);
            this.leftMeasure = new PathMeasure(this.leftAntenna, false);
            this.rightAntenna.reset();
            this.rightAntenna.moveTo(dp(8.0f) + cx, tv.top);
            this.rightAntenna.lineTo(dp(25.0f) + cx, 1.0f + top);
            this.rightMeasure = new PathMeasure(this.rightAntenna, false);
            this.play.reset();
            this.play.moveTo(cx - dp(8.0f), tv.centerY() - dp(10.0f));
            this.play.lineTo(cx - dp(8.0f), tv.centerY() + dp(10.0f));
            this.play.lineTo(dp(11.0f) + cx, tv.centerY());
            this.play.close();
            this.playCenterX = dp(1.5f) + cx;
            this.playCenterY = tv.centerY();
        }

        @Override // android.view.View
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (this.bodyMeasure == null) {
                build();
            }
            drawPart(canvas, this.bodyMeasure, this.bodyProgress, this.stroke);
            drawPart(canvas, this.leftMeasure, this.antennaProgress, this.stroke);
            drawPart(canvas, this.rightMeasure, this.antennaProgress, this.stroke);
            if (this.playAlpha > 0.0f) {
                this.playFill.setAlpha((int) (this.playAlpha * 255.0f));
                canvas.save();
                canvas.translate(this.playCenterX, this.playCenterY);
                canvas.scale(this.playScale, this.playScale);
                canvas.translate(-this.playCenterX, -this.playCenterY);
                canvas.drawPath(this.play, this.playFill);
                canvas.restore();
            }
        }

        private void drawPart(Canvas canvas, PathMeasure measure, float progress, Paint paint) {
            if (measure == null || progress <= 0.0f) {
                return;
            }
            this.segment.reset();
            measure.getSegment(0.0f, measure.getLength() * progress, this.segment, true);
            canvas.drawPath(this.segment, paint);
        }

        private float dp(float value) {
            return NativeTheme.dp(getContext(), value);
        }
    }
}
