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
        float density = context.getResources().getDisplayMetrics().density;
        for (ImageView coin : new ImageView[]{backCoin, frontCoin}) {
            coin.setImageResource(R.drawable.ic_coin);
            coin.setScaleType(ImageView.ScaleType.FIT_CENTER);
            coin.setCameraDistance(8000f * density);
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

        // Investing is the only direction that animates: 0 → 1 → 2. Changing
        // video or resetting the ledger snaps without a reverse animation.
        if (!animated || next <= previous) {
            snap(next, frontX, frontY, frontScale, backX, backY);
            return;
        }

        if (next == 1 && previous == 0) {
            frontCoin.animate().cancel();
            frontCoin.setRotationY(0f);
            frontCoin.animate()
                .rotationY(90f)
                .setDuration(130)
                .withEndAction(() -> {
                    updateTint(true);
                    frontCoin.setRotationY(-90f);
                    frontCoin.animate()
                        .rotationY(0f)
                        .setDuration(170)
                        .start();
                })
                .start();
            return;
        }

        if (next == 2 && previous == 1) {
            backCoin.animate().cancel();
            frontCoin.animate().cancel();
            frontCoin.setRotationY(0f);
            backCoin.setVisibility(VISIBLE);
            backCoin.setAlpha(0f);
            backCoin.setTranslationX(0f);
            backCoin.setTranslationY(0f);
            backCoin.setScaleX(0.68f);
            backCoin.setScaleY(0.68f);
            updateTint(true);
            backCoin.animate()
                .alpha(1f)
                .translationX(backX)
                .translationY(backY)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(440)
                .setInterpolator(new OvershootInterpolator(1.6f))
                .start();
            frontCoin.animate()
                .translationX(frontX)
                .translationY(frontY)
                .scaleX(frontScale)
                .scaleY(frontScale)
                .setDuration(300)
                .setInterpolator(new OvershootInterpolator(1.4f))
                .start();
            return;
        }

        snap(next, frontX, frontY, frontScale, backX, backY);
    }

    private void snap(int count, float frontX, float frontY, float frontScale,
                      float backX, float backY) {
        backCoin.animate().cancel();
        frontCoin.animate().cancel();
        frontCoin.setRotationY(0f);
        backCoin.setVisibility(count >= 2 ? VISIBLE : INVISIBLE);
        backCoin.setAlpha(count >= 2 ? 1f : 0f);
        backCoin.setTranslationX(backX);
        backCoin.setTranslationY(backY);
        backCoin.setScaleX(count >= 2 ? 1f : 0.68f);
        backCoin.setScaleY(count >= 2 ? 1f : 0.68f);
        frontCoin.setTranslationX(frontX);
        frontCoin.setTranslationY(frontY);
        frontCoin.setScaleX(frontScale);
        frontCoin.setScaleY(frontScale);
        updateTint(count > 0);
    }

    private void updateTint(boolean gold) {
        int front = gold ? 0xFFE6A53C : NativeTheme.tertiary(getContext());
        int back = gold ? 0xFFFACD72 : NativeTheme.tertiary(getContext());
        backCoin.setColorFilter(back);
        frontCoin.setColorFilter(front);
    }
}
