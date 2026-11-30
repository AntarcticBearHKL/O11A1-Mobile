package com.o11a1.videotest;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

final class GlassTabBarView extends FrameLayout {
    interface OnSelect {
        void select(int index);
    }

    private final String[] titles = {"推荐", "动态", "养鱼", "设置"};
    private final String[] ids = {"recommend", "dynamic", "fish", "settings"};
    private final int[] icons = {
        R.drawable.ic_nav_home,
        R.drawable.ic_nav_dynamic,
        R.drawable.ic_nav_fish,
        android.R.drawable.ic_menu_manage
    };
    private final int[] macaronSoft = {
        0xFFF6C9D5, 0xFFCDEBDD, 0xFFDBD7F4, 0xFFFBE9C6,
        0xFFCFE8F7, 0xFFFAD8C7, 0xFFF2D3E5, 0xFFDDE8D4, 0xFFC2E6E6
    };
    private final int[] macaronDeep = {
        0xFFB65D78, 0xFF4E8B6E, 0xFF6F64A5, 0xFFA17C32,
        0xFF4B7F9C, 0xFFA76145, 0xFFA25A80, 0xFF5D7F52, 0xFF458C8C
    };
    private final LinearLayout row;
    private final LinearLayout[] items = new LinearLayout[titles.length];
    private final ImageView[] images = new ImageView[titles.length];
    private final TextView[] labels = new TextView[titles.length];
    private final View pill;
    private OnSelect onSelect;
    private Runnable onExpand;
    private final GestureDetector expandDetector;
    private int selected = 0;
    private boolean hidden = false;
    private float pillLeft = -1;
    private ValueAnimator pillAnimator;

    GlassTabBarView(Context context) {
        super(context);
        setClipChildren(false);
        setClipToPadding(false);
        GradientDrawable bar;
        if (NativeTheme.isDark(context)) {
            bar = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xD60A0A0C, 0xD60A0A0C});
        } else {
            bar = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xD9FFFFFF, 0xE6FFFFFF});
        }
        bar.setCornerRadius(NativeTheme.dp(context, 18));
        bar.setStroke(Math.max(1, NativeTheme.dp(context, 0.5f)),
            NativeTheme.isDark(context) ? 0x1AFFFFFF : 0xCCFFFFFF);
        setBackground(bar);
        setElevation(NativeTheme.dp(context, 12));

        pill = new View(context);
        GradientDrawable pillBg = NativeTheme.rounded(macaronSoft[0],
            NativeTheme.dp(context, 18));
        pill.setBackground(pillBg);
        LayoutParams pillParams = new LayoutParams(0, 0);
        pillParams.gravity = Gravity.TOP | Gravity.LEFT;
        addView(pill, pillParams);

        row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(0, 0, 0, 0);
        addView(row, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        expandDetector = new GestureDetector(context,
            new GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onFling(MotionEvent first, MotionEvent second,
                                                float velocityX, float velocityY) {
                    if (first != null && second != null && velocityY < -700f
                        && Math.abs(second.getY() - first.getY())
                            > NativeTheme.dp(context, 18)) {
                        if (onExpand != null) onExpand.run();
                        return true;
                    }
                    return false;
                }
            });

        for (int i = 0; i < titles.length; i++) {
            LinearLayout item = new LinearLayout(context);
            item.setOrientation(LinearLayout.VERTICAL);
            item.setGravity(Gravity.CENTER);
            item.setClickable(true);
            final int index = i;
            item.setOnClickListener(v -> {
                if (index == selected) {
                    bounce(images[index]);
                    return;
                }
                select(index, true);
            });
            ImageView icon = new ImageView(context);
            icon.setImageResource(icons[i]);
            icon.setColorFilter(NativeTheme.tertiary(context));
            item.addView(icon, new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 22), NativeTheme.dp(context, 22)));
            TextView label = new TextView(context);
            label.setText(titles[i]);
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f);
            label.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL));
            label.setTextColor(NativeTheme.tertiary(context));
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            labelParams.topMargin = NativeTheme.dp(context, 2);
            item.addView(label, labelParams);
            row.addView(item, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f));
            items[i] = item;
            images[i] = icon;
            labels[i] = label;
        }
        select(0, false);
    }

    void setOnSelect(OnSelect value) {
        onSelect = value;
    }

    void setOnExpand(Runnable value) {
        onExpand = value;
    }

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        expandDetector.onTouchEvent(event);
        return super.dispatchTouchEvent(event);
    }

    /** Replace the fourth compact slot with the last opened module. */
    void setFourth(String title, int iconRes, String id) {
        if (title == null || title.isEmpty() || iconRes == 0) return;
        titles[3] = title;
        icons[3] = iconRes;
        ids[3] = id == null ? "settings" : id;
        labels[3].setText(title);
        images[3].setImageResource(iconRes);
        int color = NativeTheme.isDark(getContext())
            ? macaronSoft[colorIndex(ids[3])] : macaronDeep[colorIndex(ids[3])];
        if (selected == 3) color = macaronDeep[colorIndex(ids[3])];
        images[3].setColorFilter(color);
        labels[3].setTextColor(color);
    }

    private int colorIndex(String id) {
        switch (id == null ? "" : id) {
            case "recommend": return 0;
            case "dynamic": return 1;
            case "fish": return 2;
            case "settings": return 3;
            case "following": return 4;
            case "favorites": return 4;
            case "live": return 5;
            case "bangumi": return 6;
            case "messages": return 7;
            case "history": return 8;
            default: return 0;
        }
    }

    void select(int index, boolean notify) {
        if (index < 0 || index >= items.length) return;
        boolean changed = index != selected;
        selected = index;
        boolean dark = NativeTheme.isDark(getContext());
        for (int i = 0; i < items.length; i++) {
            boolean active = i == index;
            int ci = colorIndex(ids[i]);
            int color = active
                ? macaronDeep[ci]
                : (dark ? macaronSoft[ci] : macaronDeep[ci]);
            images[i].setColorFilter(color);
            labels[i].setTextColor(color);
            labels[i].setTypeface(Typeface.create(
                Typeface.SANS_SERIF, active ? Typeface.BOLD : Typeface.NORMAL));
            items[i].setBackground(null);
            items[i].setAlpha(1f);
        }
        pill.setBackground(NativeTheme.rounded(
            macaronSoft[colorIndex(ids[index])], NativeTheme.dp(getContext(), 18)));
        if (changed) {
            animatePillToSelected();
            bounce(images[index]);
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        } else {
            positionPill();
        }
        if (notify && onSelect != null) onSelect.select(index);
    }

    int selected() {
        return selected;
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        if (!isPillAnimating()) {
            positionPill();
        }
    }

    private boolean isPillAnimating() {
        return pillAnimator != null && pillAnimator.isRunning();
    }

    private void positionPill() {
        if (items[selected].getWidth() <= 0) return;
        int insetX = NativeTheme.dp(getContext(), 6);
        int insetY = NativeTheme.dp(getContext(), 8);
        int width = Math.max(0, items[selected].getWidth() - insetX * 2);
        int height = Math.max(0, getHeight() - insetY * 2);
        LayoutParams params = (LayoutParams) pill.getLayoutParams();
        if (params.width != width || params.height != height
            || params.topMargin != insetY) {
            params.width = width;
            params.height = height;
            params.leftMargin = 0;
            params.topMargin = insetY;
            pill.setLayoutParams(params);
        }
        pillLeft = row.getLeft() + items[selected].getLeft() + insetX;
        pill.setTranslationX(pillLeft);
    }

    private void animatePillToSelected() {
        if (items[selected].getWidth() <= 0) {
            positionPill();
            return;
        }
        if (pillLeft < 0) {
            positionPill();
            return;
        }
        float target = row.getLeft() + items[selected].getLeft()
            + NativeTheme.dp(getContext(), 6);
        if (pillAnimator != null) pillAnimator.cancel();
        float startLeft = pill.getTranslationX();
        pillAnimator = ValueAnimator.ofFloat(0f, 1f);
        pillAnimator.setDuration(420);
        pillAnimator.setInterpolator(new OvershootInterpolator(0.9f));
        pillAnimator.addUpdateListener(animation -> {
            float f = (float) animation.getAnimatedValue();
            pillLeft = startLeft + (target - startLeft) * f;
            pill.setTranslationX(pillLeft);
        });
        pillAnimator.start();
    }

    private void bounce(ImageView icon) {
        icon.animate().cancel();
        icon.setScaleX(0.82f);
        icon.setScaleY(0.82f);
        icon.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(45)
            .setDuration(260)
            .setInterpolator(new OvershootInterpolator(1.6f))
            .start();
    }

    void setHidden(boolean shouldHide, boolean animate) {
        if (!shouldHide) {
            setVisibility(VISIBLE);
            if (!hidden) {
                animate().cancel();
                setTranslationY(0);
                setAlpha(1f);
                return;
            }
        } else if (hidden) {
            return;
        }
        hidden = shouldHide;
        float distance = getHeight() + NativeTheme.dp(getContext(), 28);
        if (animate) {
            animate()
                .translationY(shouldHide ? distance : 0)
                .alpha(shouldHide ? 0 : 1)
                .setDuration(750)
                .start();
        } else {
            setTranslationY(shouldHide ? distance : 0);
            setAlpha(shouldHide ? 0 : 1);
        }
    }
}
