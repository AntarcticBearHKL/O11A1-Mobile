package com.o11a1.videotest;

import android.content.Context;
import android.view.Gravity;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;

/** Coin action icon mirrored from the iOS coin state badge. */
final class CoinStateView extends FrameLayout {
    private final ImageView backCoin;
    private final ImageView frontCoin;
    private int coins = 0;
    private final int side;

    CoinStateView(Context context) {
        super(context);
        setClipChildren(false);
        setClipToPadding(false);
        side = NativeTheme.dp(context, 18);
        backCoin = new ImageView(context);
        frontCoin = new ImageView(context);
        for (ImageView coin : new ImageView[]{backCoin, frontCoin}) {
            coin.setImageResource(R.drawable.ic_coin);
            coin.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LayoutParams params = new LayoutParams(side, side);
            params.gravity = Gravity.CENTER;
            addView(coin, params);
        }
        backCoin.setAlpha(0f);
        backCoin.setVisibility(INVISIBLE);
        frontCoin.setScaleX(1.2f);
        frontCoin.setScaleY(1.2f);
        updateTint(false);
    }

    void setCoins(int value, boolean animated) {
        int next = Math.max(0, Math.min(2, value));
        if (next == coins) return;
        int previous = coins;
        coins = next;
        float frontScale = next >= 2 ? 1f : 1.2f;
        float frontX = next >= 2 ? NativeTheme.dp(getContext(), 2.5f) : 0f;
        float frontY = next >= 2 ? NativeTheme.dp(getContext(), 2.5f) : 0f;
        float backX = -NativeTheme.dp(getContext(), 3.5f);
        float backY = -NativeTheme.dp(getContext(), 3.5f);

        if (!animated) {
            backCoin.animate().cancel();
            frontCoin.animate().cancel();
            backCoin.setVisibility(next >= 2 ? VISIBLE : INVISIBLE);
            backCoin.setAlpha(next >= 2 ? 1f : 0f);
            backCoin.setTranslationX(backX);
            backCoin.setTranslationY(backY);
            backCoin.setScaleX(1f);
            backCoin.setScaleY(1f);
            frontCoin.setTranslationX(frontX);
            frontCoin.setTranslationY(frontY);
            frontCoin.setScaleX(frontScale);
            frontCoin.setScaleY(frontScale);
            updateTint(next > 0);
            return;
        }

        if (next == 2 && previous < 2) {
            backCoin.setVisibility(VISIBLE);
            backCoin.setAlpha(0f);
            backCoin.setTranslationX(0f);
            backCoin.setTranslationY(0f);
            backCoin.setScaleX(0.6f);
            backCoin.setScaleY(0.6f);
            updateTint(true);
            backCoin.animate().alpha(1f)
                .translationX(backX).translationY(backY)
                .scaleX(1f).scaleY(1f)
                .setDuration(420)
                .setInterpolator(new OvershootInterpolator(1.6f))
                .start();
            frontCoin.animate().translationX(frontX).translationY(frontY)
                .scaleX(frontScale).scaleY(frontScale)
                .setDuration(300)
                .setInterpolator(new OvershootInterpolator(1.4f))
                .start();
            frontCoin.setAlpha(1f);
            return;
        }

        if (next == 1 && previous == 0) {
            updateTint(true);
            frontCoin.setScaleX(0.55f);
            frontCoin.setScaleY(0.55f);
            frontCoin.animate().scaleX(frontScale).scaleY(frontScale)
                .setDuration(320)
                .setInterpolator(new OvershootInterpolator(2.2f))
                .start();
            return;
        }

        updateTint(next > 0);
        backCoin.setVisibility(VISIBLE);
        backCoin.animate().alpha(next >= 2 ? 1f : 0f)
            .translationX(next >= 2 ? backX : 0f)
            .translationY(next >= 2 ? backY : 0f)
            .setDuration(260)
            .start();
        frontCoin.animate().translationX(frontX).translationY(frontY)
            .scaleX(frontScale).scaleY(frontScale)
            .setDuration(260)
            .withEndAction(() -> {
                if (coins < 2) backCoin.setVisibility(INVISIBLE);
            })
            .start();
    }

    private void updateTint(boolean gold) {
        int color = gold ? 0xFFE6A53C : NativeTheme.tertiary(getContext());
        backCoin.setColorFilter(color);
        frontCoin.setColorFilter(color);
    }
}
