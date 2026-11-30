package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.lang.ref.WeakReference;

/** Centered glass confirmation shown when the side-lying shortcut toggles. */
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

        int accent = enabled ? NativeTheme.navBlue(context) : NativeTheme.secondary(context);
        int iconBackground = enabled ? NativeTheme.navSoft(context) : 0x14808080;

        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(context, 16), dp(context, 13),
            dp(context, 18), dp(context, 13));
        card.setMinimumWidth(dp(context, 156));
        card.setAlpha(0f);
        card.setScaleX(0.90f);
        card.setScaleY(0.90f);
        card.setClickable(false);
        card.setFocusable(false);
        card.setElevation(dp(context, 10));
        GradientDrawable background = NativeTheme.rounded(
            NativeTheme.glass(context), dp(context, 18));
        background.setStroke(dp(context, 1), NativeTheme.hairline(context));
        card.setBackground(background);

        FrameLayout iconWrap = new FrameLayout(context);
        GradientDrawable iconShape = NativeTheme.rounded(iconBackground, dp(context, 10));
        iconWrap.setBackground(iconShape);
        ImageView icon = new ImageView(context);
        icon.setImageResource(R.drawable.ic_side_lying);
        icon.setColorFilter(accent);
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(
            dp(context, 20), dp(context, 20));
        iconParams.gravity = Gravity.CENTER;
        iconWrap.addView(icon, iconParams);
        LinearLayout.LayoutParams wrapParams = new LinearLayout.LayoutParams(
            dp(context, 34), dp(context, 34));
        card.addView(iconWrap, wrapParams);

        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams labelsParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        labelsParams.leftMargin = dp(context, 11);
        card.addView(labels, labelsParams);

        TextView title = new TextView(context);
        title.setText("侧躺模式");
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(NativeTheme.titleTypeface());
        labels.addView(title);

        TextView status = new TextView(context);
        status.setText(enabled ? "已开启" : "已关闭");
        status.setTextColor(accent);
        status.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 11.5f);
        status.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
        LinearLayout.LayoutParams statusParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        statusParams.topMargin = dp(context, 2);
        labels.addView(status, statusParams);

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
