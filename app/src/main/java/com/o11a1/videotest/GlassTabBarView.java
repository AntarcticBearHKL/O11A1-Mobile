package com.o11a1.videotest;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Bottom navigation ported from iOS GlassTabBar: four compact slots that
 * unfold upward into one continuous nine-row list. The compact bar and the
 * list share the same item views, so nothing cross-fades between two layouts.
 */
final class GlassTabBarView extends FrameLayout {
    interface OnSelect {
        void select(String id);
    }

    interface OnReselect {
        void reselect(String id);
    }

    private final String[] entryTitles = {
        "推荐", "动态", "养鱼", "收藏", "直播", "番剧", "消息", "历史", "设置"
    };
    private final String[] entryIds = {
        "recommend", "dynamic", "fish", "favorites", "live",
        "bangumi", "messages", "history", "settings"
    };
    private final int[] entryIcons = {
        R.drawable.ic_nav_home, R.drawable.ic_nav_dynamic, R.drawable.ic_nav_fish,
        R.drawable.ic_nav_favorite, R.drawable.ic_nav_live, R.drawable.ic_nav_bangumi,
        R.drawable.ic_nav_messages, R.drawable.ic_nav_history,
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

    private final int compactHeight;
    private final int rowHeight;
    private final int expandedHeight;
    private final int barRadius;
    private final View contentClip;
    private final View pill;
    private final View[] separators = new View[entryTitles.length - 1];
    private final TabItem[] items = new TabItem[entryTitles.length];
    private final int[] compactSlots = new int[entryTitles.length];
    private OnSelect onSelect;
    private OnReselect onReselect;
    private Runnable onExpand;
    private String selectedId = "recommend";
    private String activeExtraId = "settings";
    private float expansion = 0f;
    private float dragStartExpansion = 0f;
    private float downX = 0f;
    private float downY = 0f;
    private boolean dragging = false;
    private boolean hidden = false;
    private boolean forcedDark = false;
    private VelocityTracker velocity;
    private final int touchSlop;
    private ValueAnimator expansionAnimator;
    private ValueAnimator pillAnimator;
    private boolean pillAnimating = false;

    GlassTabBarView(Context context) {
        super(context);
        compactHeight = NativeTheme.dp(context, 76);
        rowHeight = NativeTheme.dp(context, 60);
        expandedHeight = rowHeight * entryTitles.length;
        barRadius = NativeTheme.dp(context, 18);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        setClipChildren(false);
        setClipToPadding(false);

        GradientDrawable bar = NativeTheme.rounded(0x00000000, barRadius);
        bar.setStroke(Math.max(1, NativeTheme.dp(context, 0.5f)),
            NativeTheme.hairline(context));
        setBackground(bar);
        setElevation(NativeTheme.dp(context, 12));
        setClipToOutline(true);

        // Blurred page snapshot + a soft material tint, matching the iOS
        // ultra-thin material rather than a flat translucent rectangle.
        addView(new FrostedBackdropView(context), new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        contentClip = new View(context);
        contentClip.setBackgroundColor(NativeTheme.isDark(context)
            ? 0x94000000 : 0x99FFFFFF);
        addView(contentClip, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        pill = new View(context);
        pill.setBackground(NativeTheme.rounded(macaronSoft[0], barRadius));
        addView(pill, new LayoutParams(0, 0));

        for (int i = 0; i < separators.length; i++) {
            View line = new View(context);
            line.setBackgroundColor(NativeTheme.hairline(context));
            line.setAlpha(0f);
            addView(line, new LayoutParams(0, 0));
            separators[i] = line;
        }

        for (int i = 0; i < entryTitles.length; i++) {
            final int index = i;
            TabItem item = new TabItem(context);
            item.configure(entryTitles[i], entryIcons[i],
                macaronSoft[colorIndex(entryIds[i])],
                macaronDeep[colorIndex(entryIds[i])]);
            item.setOnClickListener(v -> tapped(index));
            addView(item, new LayoutParams(0, 0));
            items[i] = item;
        }
        rebuildSlots();
        updateColors();
        applyExpansion(0f);
        applyAppearance();
    }

    /**
     * Douyin mode keeps the bottom bar dark even in the light theme. Every
     * other page clears this flag so its toolbar follows the normal theme.
     */
    void setForcedDark(boolean value) {
        if (forcedDark == value) return;
        forcedDark = value;
        applyAppearance();
    }

    private void applyAppearance() {
        boolean dark = forcedDark || NativeTheme.isDark(getContext());
        contentClip.setBackgroundColor(
            forcedDark ? 0xE6141414 : (dark ? 0x94000000 : 0x99FFFFFF));
        if (getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) getBackground()).setStroke(
                Math.max(1, NativeTheme.dp(getContext(), 0.5f)),
                dark ? 0x1AFFFFFF : NativeTheme.hairline(getContext()));
        }
        int lineColor = dark ? 0x1AFFFFFF : NativeTheme.hairline(getContext());
        for (View line : separators) {
            if (line != null) line.setBackgroundColor(lineColor);
        }
        for (TabItem item : items) {
            if (item != null) item.setForcedDark(forcedDark);
        }
    }

    void setOnSelect(OnSelect value) {
        onSelect = value;
    }

    void setOnReselect(OnReselect value) {
        onReselect = value;
    }

    /** Legacy hook; the bar now expands itself instead of opening a drawer. */
    void setOnExpand(Runnable value) {
        onExpand = value;
    }

    private int colorIndex(String id) {
        for (int i = 0; i < entryIds.length; i++) {
            if (entryIds[i].equals(id)) return i;
        }
        return 0;
    }

    private boolean isFixed(String id) {
        return "recommend".equals(id) || "dynamic".equals(id) || "fish".equals(id);
    }

    private void rebuildSlots() {
        for (int i = 0; i < compactSlots.length; i++) compactSlots[i] = -1;
        compactSlots[0] = 0;
        compactSlots[1] = 1;
        compactSlots[2] = 2;
        int extra = indexOf(activeExtraId);
        if (extra >= 0) compactSlots[extra] = 3;
    }

    private int indexOf(String id) {
        for (int i = 0; i < entryIds.length; i++) {
            if (entryIds[i].equals(id)) return i;
        }
        return -1;
    }

    int selected() {
        return 0;
    }

    void setFourth(String title, int iconRes, String id) {
        if (id == null || id.isEmpty()) return;
        activeExtraId = id;
        selectedId = id;
        rebuildSlots();
        updateColors();
        requestLayout();
    }

    void selectId(String id, boolean notify) {
        int index = indexOf(id);
        if (index < 0) return;
        activeExtraId = isFixed(id) ? "settings" : id;
        boolean changed = !id.equals(selectedId);
        selectedId = id;
        rebuildSlots();
        updateColors();
        animatePill(changed);
        if (changed) {
            bounce(items[index]);
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
        }
        requestLayout();
        if (notify && onSelect != null) onSelect.select(id);
        if (expansion > 0.01f) setExpanded(false, true);
    }

    void select(int index, boolean notify) {
        String id;
        if (index >= 0 && index <= 2) {
            id = entryIds[index];
        } else {
            id = activeExtraId;
        }
        if (notify) {
            selectId(id, true);
        } else {
            activeExtraId = isFixed(id) ? "settings" : id;
            selectedId = id;
            rebuildSlots();
            updateColors();
            requestLayout();
        }
    }

    private void tapped(int index) {
        String id = entryIds[index];
        if (id.equals(selectedId)) {
            bounce(items[index]);
            if (onReselect != null) onReselect.reselect(id);
            if (expansion > 0.01f) setExpanded(false, true);
            return;
        }
        selectId(id, true);
    }

    private void updateColors() {
        for (int i = 0; i < items.length; i++) {
            items[i].setActive(entryIds[i].equals(selectedId));
        }
        int index = Math.max(0, indexOf(selectedId));
        pill.setBackground(NativeTheme.rounded(
            macaronSoft[colorIndex(entryIds[index])], barRadius));
    }

    private void applyExpansion(float value) {
        expansion = Math.max(0f, Math.min(1f, value));
        int height = Math.round(compactHeight
            + (expandedHeight - compactHeight) * expansion);
        ViewGroup.LayoutParams params = getLayoutParams();
        if (params != null && params.height != height) {
            params.height = height;
            setLayoutParams(params);
        }
        for (TabItem item : items) item.setMorph(expansion);
        requestLayout();
    }

    boolean isExpanded() {
        return expansion > 0.01f;
    }

    void collapse() {
        setExpanded(false, true);
    }

    void setExpanded(boolean expanded, boolean animate) {
        if (expansionAnimator != null) expansionAnimator.cancel();
        float target = expanded ? 1f : 0f;
        if (!animate || Math.abs(target - expansion) < 0.001f) {
            applyExpansion(target);
            return;
        }
        float from = expansion;
        expansionAnimator = ValueAnimator.ofFloat(0f, 1f);
        expansionAnimator.setDuration(520);
        expansionAnimator.addUpdateListener(animation -> {
            float t = (float) animation.getAnimatedValue();
            applyExpansion(from + (target - from) * springCurve(t));
        });
        expansionAnimator.start();
    }

    private static float springCurve(float t) {
        double zeta = 0.78;
        double omega = 14.0;
        double damped = omega * Math.sqrt(1 - zeta * zeta);
        double time = Math.max(0, Math.min(1, t));
        double decay = Math.exp(-zeta * omega * time);
        return (float) (1 - decay * (Math.cos(damped * time)
            + (zeta * omega / damped) * Math.sin(damped * time)));
    }

    private void animatePill(boolean animate) {
        if (!animate || getWidth() <= 1) {
            positionPill();
            return;
        }
        if (pillAnimator != null) pillAnimator.cancel();
        final float startX = pill.getX();
        final float startY = pill.getY();
        final float startW = pill.getWidth();
        final float startH = pill.getHeight();
        final float[] target = pillFrame(expansion);
        pillAnimating = true;
        pillAnimator = ValueAnimator.ofFloat(0f, 1f);
        pillAnimator.setDuration(380);
        pillAnimator.setInterpolator(new OvershootInterpolator(0.9f));
        pillAnimator.addUpdateListener(animation -> {
            float f = (float) animation.getAnimatedValue();
            setPillFrame(startX + (target[0] - startX) * f,
                startY + (target[1] - startY) * f,
                startW + (target[2] - startW) * f,
                startH + (target[3] - startH) * f,
                barRadius * (1 - expansion));
        });
        pillAnimator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                pillAnimating = false;
                positionPill();
            }
        });
        pillAnimator.start();
    }

    private void positionPill() {
        if (getWidth() <= 0) return;
        float[] frame = pillFrame(expansion);
        setPillFrame(frame[0], frame[1], frame[2], frame[3],
            barRadius * (1 - expansion));
    }

    private void setPillFrame(float x, float y, float width, float height,
                              float radius) {
        int left = Math.round(x);
        int top = Math.round(y);
        int right = left + Math.max(0, Math.round(width));
        int bottom = top + Math.max(0, Math.round(height));
        if (pill.getLeft() != left || pill.getTop() != top
            || pill.getRight() != right || pill.getBottom() != bottom) {
            pill.layout(left, top, right, bottom);
        }
        GradientDrawable bg = (GradientDrawable) pill.getBackground();
        bg.setCornerRadius(Math.max(0, radius));
    }

    private float[] pillFrame(float morph) {
        float p = Math.max(0f, Math.min(1f, morph));
        int width = Math.max(1, getWidth());
        float quarter = width / 4f;
        int selectedRow = Math.max(0, indexOf(selectedId));
        int slot = compactSlots[selectedRow];
        if (slot < 0) slot = 3;
        float compactX = slot * quarter + NativeTheme.dp(getContext(), 5);
        float compactY = NativeTheme.dp(getContext(), 7);
        float compactW = Math.max(0, quarter - NativeTheme.dp(getContext(), 10));
        float compactH = compactHeight - NativeTheme.dp(getContext(), 14);
        float rowX = 0;
        float rowY = selectedRow * rowHeight;
        float rowW = width;
        float rowH = rowHeight;
        return new float[]{
            compactX + (rowX - compactX) * p,
            compactY + (rowY - compactY) * p,
            compactW + (rowW - compactW) * p,
            compactH + (rowH - compactH) * p
        };
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        int width = getWidth();
        if (width <= 1) return;
        float quarter = width / 4f;
        float p = expansion;
        for (int i = 0; i < items.length; i++) {
            TabItem item = items[i];
            int slot = compactSlots[i];
            float compactX;
            float compactY;
            float compactW;
            float compactH;
            if (slot >= 0) {
                compactX = slot * quarter;
                compactY = 0;
                compactW = quarter;
                compactH = compactHeight;
            } else {
                compactX = 0;
                compactY = compactHeight;
                compactW = width;
                compactH = compactHeight;
            }
            float rowY = i * rowHeight;
            int itemX = Math.round(compactX + (0 - compactX) * p);
            int itemY = Math.round(compactY + (rowY - compactY) * p);
            int itemW = Math.round(compactW + (width - compactW) * p);
            int itemH = Math.round(compactH + (rowHeight - compactH) * p);
            item.measure(MeasureSpec.makeMeasureSpec(itemW, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(itemH, MeasureSpec.EXACTLY));
            item.layout(itemX, itemY, itemX + itemW, itemY + itemH);
            item.setMorph(p);
            if (slot < 0) {
                float reveal = Math.min(1f, Math.max(0f, (p - 0.02f) / 0.55f));
                item.setAlpha(reveal * reveal * (3 - 2 * reveal));
                item.setEnabled(p > 0.16f);
            } else {
                item.setAlpha(1f);
                item.setEnabled(true);
            }
        }
        for (int i = 0; i < separators.length; i++) {
            View line = separators[i];
            int left = NativeTheme.dp(getContext(), 18);
            int top = (i + 1) * rowHeight;
            line.layout(left, top,
                Math.max(left, width - NativeTheme.dp(getContext(), 18)),
                top + Math.max(1, NativeTheme.dp(getContext(), 0.5f)));
            line.setAlpha(p);
        }
        if (!pillAnimating) positionPill();
    }

    private void bounce(View view) {
        view.animate().cancel();
        view.setScaleX(0.82f);
        view.setScaleY(0.82f);
        view.animate().scaleX(1f).scaleY(1f)
            .setStartDelay(45).setDuration(260)
            .setInterpolator(new OvershootInterpolator(1.6f)).start();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                dragging = false;
                if (velocity != null) velocity.recycle();
                velocity = VelocityTracker.obtain();
                velocity.addMovement(event);
                break;
            case MotionEvent.ACTION_MOVE:
                if (velocity != null) velocity.addMovement(event);
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (!dragging && Math.abs(dy) > touchSlop
                    && Math.abs(dy) > Math.abs(dx) * 1.1f) {
                    dragging = true;
                    dragStartExpansion = expansion;
                    if (expansionAnimator != null) expansionAnimator.cancel();
                    return true;
                }
                break;
            default:
                break;
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downY = event.getY();
                dragStartExpansion = expansion;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (velocity != null) velocity.addMovement(event);
                float travel = Math.max(1, expandedHeight - compactHeight);
                float value = dragStartExpansion - (event.getY() - downY) / travel;
                applyExpansion(Math.max(0, Math.min(1, value)));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float velocityY = 0;
                if (velocity != null) {
                    velocity.addMovement(event);
                    velocity.computeCurrentVelocity(1000);
                    velocityY = velocity.getYVelocity();
                    velocity.recycle();
                    velocity = null;
                }
                boolean open = expansion > 0.34f || velocityY < -260;
                if (velocityY > 320) open = false;
                setExpanded(open, true);
                dragging = false;
                return true;
            default:
                return super.onTouchEvent(event);
        }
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
            animate().cancel();
            animate().translationY(shouldHide ? distance : 0)
                .alpha(shouldHide ? 0 : 1)
                .setDuration(750)
                .setInterpolator(new DecelerateInterpolator())
                .start();
        } else {
            animate().cancel();
            setTranslationY(shouldHide ? distance : 0);
            setAlpha(shouldHide ? 0 : 1);
        }
        if (shouldHide) setExpanded(false, false);
    }

    private final class TabItem extends FrameLayout {
        private final ImageView icon = new ImageView(getContext());
        private final TextView label = new TextView(getContext());
        private float morph = 0f;
        private boolean active = false;
        private boolean forcedDark = false;
        private int soft;
        private int deep;

        TabItem(Context context) {
            super(context);
            setClipChildren(false);
            setClickable(true);
            setFocusable(true);
            icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            addView(icon);
            label.setGravity(Gravity.CENTER);
            label.setSingleLine(true);
            label.setIncludeFontPadding(false);
            addView(label);
        }

        void configure(String title, int iconRes, int softColor, int deepColor) {
            soft = softColor;
            deep = deepColor;
            icon.setImageResource(iconRes);
            label.setText(title);
            setContentDescription(title);
            updateStyle();
        }

        void setMorph(float value) {
            if (Math.abs(morph - value) > 0.0001f) {
                morph = value;
                updateStyle();
                requestLayout();
            }
        }

        void setActive(boolean value) {
            if (active != value) {
                active = value;
                updateStyle();
                requestLayout();
            }
        }

        void setForcedDark(boolean value) {
            if (forcedDark != value) {
                forcedDark = value;
                updateStyle();
            }
        }

        private void updateStyle() {
            boolean dark = forcedDark || NativeTheme.isDark(getContext());
            int inactive = dark ? soft : deep;
            int color = active ? deep : inactive;
            icon.setColorFilter(color);
            label.setTextColor(color);
            label.setTypeface(Typeface.create(Typeface.SANS_SERIF,
                active ? Typeface.BOLD : Typeface.NORMAL));
            label.setTextSize(TypedValue.COMPLEX_UNIT_SP,
                10.5f + (16f - 10.5f) * Math.max(0f, Math.min(1f, morph)));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            float m = Math.max(0f, Math.min(1f, morph));
            int iconSize = NativeTheme.dp(getContext(), 25);
            int gap = NativeTheme.dp(getContext(), 9);
            float textWidth = label.getPaint().measureText(label.getText().toString());
            float groupWidth = iconSize + gap + textWidth;
            float groupX = Math.max(0, (getWidth() - groupWidth) / 2f);
            float compactIconX = getWidth() / 2f - iconSize / 2f;
            float compactIconY = getHeight() / 2f - NativeTheme.dp(getContext(), 8)
                - iconSize / 2f;
            float rowIconX = groupX;
            float rowIconY = getHeight() / 2f - iconSize / 2f;
            icon.layout(Math.round(compactIconX + (rowIconX - compactIconX) * m),
                Math.round(compactIconY + (rowIconY - compactIconY) * m),
                Math.round(compactIconX + (rowIconX - compactIconX) * m) + iconSize,
                Math.round(compactIconY + (rowIconY - compactIconY) * m) + iconSize);

            int compactLabelTop = Math.round(getHeight() / 2f
                + NativeTheme.dp(getContext(), 4));
            int rowLabelTop = Math.round(getHeight() / 2f - NativeTheme.dp(getContext(), 11));
            int labelTop = Math.round(compactLabelTop
                + (rowLabelTop - compactLabelTop) * m);
            int compactLeft = 1;
            int compactWidth = Math.max(1, getWidth() - 2);
            int rowLeft = Math.round(groupX + iconSize + gap);
            int rowWidth = Math.max(1, Math.round(textWidth));
            int left = Math.round(compactLeft + (rowLeft - compactLeft) * m);
            int width = Math.max(1, Math.round(compactWidth
                + (rowWidth - compactWidth) * m));
            label.layout(left, labelTop, left + width,
                labelTop + Math.round(NativeTheme.dp(getContext(), 14)
                    + (22 - 14) * m));
            label.setGravity(m < 0.5f ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
        }
    }
}
