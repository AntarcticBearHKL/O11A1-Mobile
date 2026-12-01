package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;

/** Centered frosted confirmation shown when the side-lying shortcut toggles. */
final class SideLyingToast {
    private static final long HOLD_MS = 1450;

    private static WeakReference<View> active = new WeakReference<>(null);

    private SideLyingToast() {}

    static void show(Context context, FrameLayout host, boolean enabled) {
        if (host == null) return;
        View previous = active.get();
        if (previous != null && previous.getParent() instanceof FrameLayout) {
            ((FrameLayout) previous.getParent()).removeView(previous);
        }

        int accent = enabled ? NativeTheme.navBlue(context) : Color.BLACK;
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER);
        card.setPadding(dp(context, 28), dp(context, 18),
            dp(context, 28), dp(context, 18));
        card.setMinimumWidth(dp(context, 210));
        card.setMinimumHeight(dp(context, 64));
        card.setAlpha(0f);
        card.setScaleX(0.90f);
        card.setScaleY(0.90f);
        card.setClickable(false);
        card.setFocusable(false);
        card.setElevation(dp(context, 12));
        GradientDrawable background = NativeTheme.rounded(
            NativeTheme.isDark(context) ? 0xB3000000 : 0xB3FFFFFF,
            dp(context, 18));
        background.setStroke(dp(context, 1.5f), accent);
        card.setBackground(background);

        TextView title = new TextView(context);
        title.setText("侧躺模式");
        title.setTextColor(enabled ? NativeTheme.navBlue(context)
            : NativeTheme.foreground(context));
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
        title.setTypeface(NativeTheme.titleTypeface());
        title.setGravity(Gravity.CENTER);
        title.setSingleLine(true);
        card.addView(title, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.CENTER;
        host.addView(card, params);
        host.bringChildToFront(card);
        active = new WeakReference<>(card);

        card.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(220)
            .setInterpolator(new OvershootInterpolator(1.35f))
            .start();

        card.postDelayed(() -> {
            if (active.get() != card) return;
            card.animate()
                .alpha(0f)
                .scaleX(0.96f)
                .scaleY(0.96f)
                .setDuration(200)
                .setInterpolator(new AccelerateInterpolator())
                .withEndAction(() -> {
                    if (card.getParent() instanceof FrameLayout) {
                        ((FrameLayout) card.getParent()).removeView(card);
                    }
                    if (active.get() == card) active = new WeakReference<>(null);
                })
                .start();
        }, HOLD_MS);
    }

    private static int dp(Context context, float value) {
        return NativeTheme.dp(context, value);
    }
}
