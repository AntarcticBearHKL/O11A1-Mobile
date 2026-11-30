package com.o11a1.videotest;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CircleCrop;

import java.util.ArrayList;
import java.util.List;

/**
 * Port of iOS OwnerDeckView: a single owner renders as a normal card; several
 * collaborators are stacked and cycle with a circular horizontal swipe.
 */
final class OwnerDeckView extends FrameLayout implements FollowStore.Listener {
    interface Listener {
        void onOpenProfile(long mid);
        void onFollow(VideoOwner owner, boolean next);
    }

    private interface FollowAction {
        void run(boolean next);
    }

    private final List<OwnerCard> cards = new ArrayList<>();
    private final List<VideoOwner> owners = new ArrayList<>();
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ringRect = new RectF();
    private final int touchSlop;
    private Listener listener;
    private int currentIndex = 0;
    private float dragX = 0;
    private float spread = 0;
    private boolean snapping = false;
    private float panBaseDrag = 0;
    private float panBaseSpread = 0;
    private ValueAnimator snapAnimator;
    private int snapToken = 0;
    private boolean dragging = false;
    private boolean moved = false;
    private float downX = 0;
    private float downY = 0;
    private final int deckHeight;
    private final int cardHeight;
    private final int queueGap;

    OwnerDeckView(Context context) {
        super(context);
        setClipChildren(false);
        setClipToPadding(false);
        setBackgroundColor(Color.TRANSPARENT);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        deckHeight = NativeTheme.dp(context, 180);
        cardHeight = NativeTheme.dp(context, 138);
        queueGap = NativeTheme.dp(context, 24);
        setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, deckHeight));
        FollowStore.addListener(this);
        ringPaint.setStyle(Paint.Style.STROKE);
        ringTrack.setStyle(Paint.Style.STROKE);
        ringTrack.setColor(NativeTheme.hairline(context));
        ringPaint.setStrokeWidth(NativeTheme.dp(context, 2));
        ringTrack.setStrokeWidth(NativeTheme.dp(context, 1));
    }

    void setListener(Listener value) {
        listener = value;
    }

    void setOwners(List<VideoOwner> values) {
        stopSnap();
        long previousMid = currentIndex < owners.size() ? owners.get(currentIndex).mid : 0;
        List<VideoOwner> merged = new ArrayList<>();
        if (values != null) {
            for (VideoOwner incoming : values) {
                if (incoming == null || incoming.mid <= 0) continue;
                VideoOwner copy = new VideoOwner();
                copy.mid = incoming.mid;
                copy.name = incoming.name;
                copy.face = incoming.face;
                copy.role = incoming.role;
                copy.follower = incoming.follower;
                for (VideoOwner old : owners) {
                    if (old.mid == copy.mid) {
                        if (copy.name.isEmpty()) copy.name = old.name;
                        if (copy.face.isEmpty()) copy.face = old.face;
                        if (copy.follower == 0) copy.follower = old.follower;
                        break;
                    }
                }
                merged.add(copy);
            }
        }
        boolean sameMids = merged.size() == owners.size();
        if (sameMids) {
            for (int i = 0; i < merged.size(); i++) {
                if (merged.get(i).mid != owners.get(i).mid) {
                    sameMids = false;
                    break;
                }
            }
        }
        owners.clear();
        owners.addAll(merged);
        if (sameMids && cards.size() == owners.size()) {
            for (int i = 0; i < owners.size(); i++) cards.get(i).update(owners.get(i));
            return;
        }
        removeAllViews();
        cards.clear();
        for (int i = 0; i < owners.size(); i++) {
            VideoOwner owner = owners.get(i);
            OwnerCard card = new OwnerCard(getContext(), owner);
            final int index = i;
            card.onFollow = next -> {
                if (index < owners.size() && listener != null) {
                    listener.onFollow(owners.get(index), next);
                }
            };
            addView(card, new LayoutParams(LayoutParams.MATCH_PARENT, cardHeight));
            cards.add(card);
        }
        currentIndex = 0;
        if (previousMid > 0) {
            for (int i = 0; i < owners.size(); i++) {
                if (owners.get(i).mid == previousMid) {
                    currentIndex = i;
                    break;
                }
            }
        }
        dragX = 0;
        spread = 0;
        for (OwnerCard card : cards) applyFollowState(card);
        requestLayout();
        applyTransforms(0, 0);
    }

    void updateOwner(VideoOwner owner) {
        if (owner == null) return;
        for (int i = 0; i < owners.size(); i++) {
            if (owners.get(i).mid == owner.mid) {
                VideoOwner merged = owners.get(i);
                if (!owner.name.isEmpty()) merged.name = owner.name;
                if (!owner.face.isEmpty()) merged.face = owner.face;
                if (owner.follower > 0) merged.follower = owner.follower;
                if (!owner.role.isEmpty()) merged.role = owner.role;
                cards.get(i).update(merged);
                break;
            }
        }
    }

    void setFollowState(long mid, boolean followed) {
        for (OwnerCard card : cards) {
            if (card.owner.mid == mid) card.setFollowing(followed);
        }
    }

    void setFollowBusy(long mid, boolean busy) {
        for (OwnerCard card : cards) {
            if (card.owner.mid == mid) card.setBusy(busy);
        }
    }

    private void applyFollowState(OwnerCard card) {
        Boolean cached = FollowStore.cached(card.owner.mid);
        if (cached != null) card.setFollowing(cached);
    }

    @Override public void onFollowChanged(long mid, boolean followed) {
        setFollowState(mid, followed);
    }

    void destroy() {
        stopSnap();
        FollowStore.removeListener(this);
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(deckHeight, MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int height = b - t;
        int top = (height - cardHeight) / 2;
        for (OwnerCard card : cards) {
            card.layout(0, top, width, top + cardHeight);
        }
        if (!snapping) applyTransforms(dragX, spread);
    }

    private int relativeOffset(int index, int count, float drag) {
        int relative = (index - currentIndex + count) % count;
        if (relative > count / 2) {
            relative -= count;
        } else if (relative == count / 2 && drag > 0) {
            relative -= count;
        }
        return relative;
    }

    private void applyTransforms(float drag, float spreadValue) {
        int count = cards.size();
        if (count == 0) return;
        int width = Math.max(1, getWidth());
        if (count == 1) {
            OwnerCard card = cards.get(0);
            card.setTranslationX(0);
            card.setTranslationY(0);
            card.setScaleX(1f);
            card.setScaleY(1f);
            card.setRotation(0);
            card.setAlpha(1f);
            card.setClickable(true);
            return;
        }
        float spread = Math.max(0f, Math.min(1f, spreadValue));
        float step = width + queueGap;
        for (int i = 0; i < count; i++) {
            OwnerCard card = cards.get(i);
            int relative = relativeOffset(i, count, drag);
            int order = (i - currentIndex + count) % count;
            int depth = Math.min(2, order);
            float restX = depth == 1 ? NativeTheme.dp(getContext(), 10)
                : depth == 2 ? NativeTheme.dp(getContext(), -12) : 0;
            float restY = depth == 1 ? NativeTheme.dp(getContext(), 8)
                : depth == 2 ? NativeTheme.dp(getContext(), 16) : 0;
            float restRotation = depth == 1 ? 3.4f : depth == 2 ? -4.3f : 0f;
            float restScale = depth == 1 ? 0.97f : depth == 2 ? 0.945f : 1f;
            float queueX = i == currentIndex ? drag : relative * step + drag;
            // The front card tracks the finger exactly; behind cards fan out.
            float x = i == currentIndex ? drag
                : restX + (queueX - restX) * spread;
            float y = restY * (1f - spread);
            float scale = restScale + (1f - restScale) * spread;
            float dragTilt = i == currentIndex ? drag / width * 0.7f : 0f;
            float rotation = restRotation * (1f - spread) + dragTilt;
            card.setTranslationX(x);
            card.setTranslationY(y);
            card.setScaleX(scale);
            card.setScaleY(scale);
            card.setRotation(rotation);
            card.setAlpha(i == currentIndex ? 1f :
                Math.max(0.35f, 1f - depth * 0.18f));
            card.setClickable(i == currentIndex && !snapping);
            card.setElevation(0);
        }
    }

    private int maxSteps() {
        return Math.max(1, cards.size() / 2);
    }

    private float fanProgress(float distance) {
        float ramp = Math.max(NativeTheme.dp(getContext(), 140), getWidth() * 0.5f);
        float t = Math.max(0f, Math.min(1f, distance / Math.max(1f, ramp)));
        return t * t * (3f - 2f * t);
    }

    private void stopSnap() {
        snapToken += 1;
        if (snapAnimator != null) {
            snapAnimator.cancel();
            snapAnimator = null;
        }
        if (snapping) {
            snapping = false;
            applyTransforms(dragX, spread);
        }
    }

    private void snap(final int steps) {
        stopSnap();
        if (cards.isEmpty()) return;
        snapping = true;
        final int count = cards.size();
        final float step = Math.max(1, getWidth()) + queueGap;
        final float startDrag = dragX;
        final float startSpread = spread;
        final int target = ((currentIndex + steps) % count + count) % count;
        final float targetDrag = -steps * step;
        if (steps == 0) {
            final int token = ++snapToken;
            ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
            animator.setDuration(300);
            animator.setInterpolator(new DecelerateInterpolator());
            animator.addUpdateListener(value -> {
                if (token != snapToken) return;
                float t = (float) value.getAnimatedValue();
                dragX = startDrag * (1f - t);
                spread = startSpread * (1f - t);
                applyTransforms(dragX, spread);
            });
            animator.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(android.animation.Animator animation) {
                    if (token != snapToken) return;
                    snapAnimator = null;
                    dragX = 0;
                    spread = 0;
                    snapping = false;
                    applyTransforms(0, 0);
                }
            });
            snapAnimator = animator;
            animator.start();
            return;
        }
        final int token = ++snapToken;
        ValueAnimator move = ValueAnimator.ofFloat(0f, 1f);
        move.setDuration(220);
        move.setInterpolator(new DecelerateInterpolator());
        move.addUpdateListener(value -> {
            if (token != snapToken) return;
            float t = (float) value.getAnimatedValue();
            dragX = startDrag + (targetDrag - startDrag) * t;
            spread = startSpread + (1f - startSpread) * t;
            applyTransforms(dragX, spread);
        });
        move.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (token != snapToken) return;
                currentIndex = target;
                dragX = 0;
                spread = 1f;
                applyTransforms(0, 1f);
                ValueAnimator fold = ValueAnimator.ofFloat(1f, 0f);
                fold.setDuration(240);
                fold.setInterpolator(new DecelerateInterpolator());
                fold.addUpdateListener(value -> {
                    if (token != snapToken) return;
                    spread = (float) value.getAnimatedValue();
                    applyTransforms(0, spread);
                });
                fold.addListener(new android.animation.AnimatorListenerAdapter() {
                    @Override public void onAnimationEnd(android.animation.Animator animation) {
                        if (token != snapToken) return;
                        snapAnimator = null;
                        dragX = 0;
                        spread = 0;
                        snapping = false;
                        applyTransforms(0, 0);
                        performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                    }
                });
                snapAnimator = fold;
                fold.start();
            }
        });
        snapAnimator = move;
        move.start();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (cards.size() <= 1) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                dragging = false;
                moved = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (Math.abs(dx) > touchSlop * 1.2f
                    && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                    if (snapping) {
                        // Take over the release animation without jumping:
                        // the current visual drag becomes the base.
                        stopSnap();
                        panBaseDrag = dragX - dx;
                        panBaseSpread = spread;
                    } else {
                        panBaseDrag = dragX;
                        panBaseSpread = spread;
                    }
                    dragging = true;
                    moved = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (cards.size() <= 1) return super.onTouchEvent(event);
        int width = Math.max(1, getWidth());
        float step = width + queueGap;
        float limit = maxSteps() * step;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                dragging = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (!dragging) {
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                        if (snapping) {
                            stopSnap();
                            panBaseDrag = dragX - dx;
                            panBaseSpread = spread;
                        } else {
                            panBaseDrag = dragX;
                            panBaseSpread = spread;
                        }
                        dragging = true;
                        moved = true;
                    } else {
                        return true;
                    }
                }
                dragX = Math.max(-limit, Math.min(limit, panBaseDrag + dx));
                spread = Math.max(panBaseSpread, fanProgress(Math.abs(dragX)));
                applyTransforms(dragX, spread);
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                if (!dragging) {
                    if (event.getActionMasked() == MotionEvent.ACTION_UP && !moved) {
                        if (currentIndex < owners.size() && listener != null) {
                            listener.onOpenProfile(owners.get(currentIndex).mid);
                        }
                    }
                    return true;
                }
                float projected = dragX;
                int steps = Math.round(-projected / step);
                steps = Math.max(-maxSteps(), Math.min(maxSteps(), steps));
                snap(steps);
                dragging = false;
                return true;
            default:
                return true;
        }
    }

    private final class RingView extends View {
        private long follower = 0;

        RingView(Context context) {
            super(context);
        }

        void setFollower(long value) {
            if (follower == value) return;
            follower = value;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float cx = getWidth() / 2f;
            float cy = getHeight() / 2f;
            float radius = Math.min(getWidth(), getHeight()) / 2f - ringPaint.getStrokeWidth();
            ringRect.set(cx - radius, cy - radius, cx + radius, cy + radius);
            canvas.drawCircle(cx, cy, radius, ringTrack);
            int[] colors = NativeTheme.ownerRingColors(getContext(), follower);
            ringPaint.setShader(new android.graphics.SweepGradient(cx, cy, colors, null));
            canvas.drawArc(ringRect, -90f, 360f, false, ringPaint);
        }
    }

    private final class OwnerCard extends FrameLayout {
        final VideoOwner owner;
        private final ImageView avatar;
        private final TextView name;
        private final TextView meta;
        private final TextView follow;
        private final View hero;
        private final RingView ring;
        private boolean following = false;
        private boolean busy = false;
        FollowAction onFollow;

        OwnerCard(Context context, VideoOwner value) {
            super(context);
            this.owner = value;
            setClipChildren(false);
            setClickable(true);

            hero = new View(context);
            GradientDrawable heroBackground = NativeTheme.ownerGradient(
                context, 0, NativeTheme.dp(context, 18));
            heroBackground.setStroke(0, 0x00000000);
            hero.setBackground(heroBackground);
            addView(hero, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

            ring = new RingView(context);
            LayoutParams ringParams = new LayoutParams(NativeTheme.dp(context, 60),
                NativeTheme.dp(context, 60));
            ringParams.leftMargin = NativeTheme.dp(context, 16);
            ringParams.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
            addView(ring, ringParams);

            avatar = new ImageView(context);
            avatar.setClipToOutline(true);
            avatar.setBackgroundColor(NativeTheme.tertiary(context));
            LayoutParams avatarParams = new LayoutParams(NativeTheme.dp(context, 54),
                NativeTheme.dp(context, 54));
            avatarParams.leftMargin = NativeTheme.dp(context, 19);
            avatarParams.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
            addView(avatar, avatarParams);

            follow = new TextView(context);
            follow.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            follow.setTypeface(NativeTheme.titleTypeface());
            follow.setGravity(Gravity.CENTER);
            follow.setPadding(NativeTheme.dp(context, 14), 0, NativeTheme.dp(context, 14), 0);
            LayoutParams followParams = new LayoutParams(
                LayoutParams.WRAP_CONTENT, NativeTheme.dp(context, 34));
            followParams.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
            followParams.rightMargin = NativeTheme.dp(context, 16);
            follow.setOnClickListener(v -> {
                if (!busy && onFollow != null) onFollow.run(!following);
            });
            addView(follow, followParams);

            LinearLayout info = new LinearLayout(context);
            info.setOrientation(LinearLayout.VERTICAL);
            LayoutParams infoParams = new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            infoParams.leftMargin = NativeTheme.dp(context, 76);
            infoParams.rightMargin = NativeTheme.dp(context, 88);
            infoParams.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
            addView(info, infoParams);

            name = new TextView(context);
            name.setTextColor(NativeTheme.foreground(context));
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            name.setTypeface(NativeTheme.titleTypeface());
            name.setSingleLine(true);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            info.addView(name, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            meta = new TextView(context);
            meta.setTextColor(NativeTheme.secondary(context));
            meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            meta.setTypeface(NativeTheme.numberTypeface());
            meta.setSingleLine(true);
            meta.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            metaParams.topMargin = NativeTheme.dp(context, 2);
            info.addView(meta, metaParams);

            update(value);
            updateFollowStyle();
            setOnClickListener(v -> {
                if (listener != null && currentIndex < owners.size()) {
                    listener.onOpenProfile(owners.get(currentIndex).mid);
                }
            });
        }

        void update(VideoOwner value) {
            name.setText(value.name.isEmpty() ? "UP 主" : value.name);
            StringBuilder text = new StringBuilder();
            if (value.mid > 0) text.append("UID ").append(value.mid);
            if (value.follower > 0) {
                if (text.length() > 0) text.append(" · ");
                text.append(NativeTheme.count(value.follower)).append(" 粉丝");
            }
            if (text.length() == 0 && !value.role.isEmpty()) text.append(value.role);
            meta.setText(text.toString());
            hero.setBackground(NativeTheme.ownerGradient(
                getContext(), value.follower, NativeTheme.dp(getContext(), 18)));
            ring.setFollower(value.follower);
            if (value.face == null || value.face.isEmpty()) {
                avatar.setImageResource(android.R.drawable.sym_def_app_icon);
            } else {
                Glide.with(this).load(value.face).transform(new CircleCrop()).into(avatar);
            }
        }

        void setFollowing(boolean value) {
            following = value;
            updateFollowStyle();
        }

        void setBusy(boolean value) {
            busy = value;
            updateFollowStyle();
        }

        private void updateFollowStyle() {
            follow.setEnabled(!busy);
            follow.setAlpha(busy ? 0.55f : (following ? 0.6f : 1f));
            if (following) {
                follow.setText("已关注");
                follow.setTextColor(NativeTheme.navBlue(getContext()));
                follow.setBackground(NativeTheme.rounded(
                    NativeTheme.navBlue(getContext()) & 0x20FFFFFF,
                    NativeTheme.dp(getContext(), 18)));
            } else {
                follow.setText("关注");
                follow.setTextColor(NativeTheme.foreground(getContext()));
                GradientDrawable bg = NativeTheme.rounded(
                    NativeTheme.isDark(getContext()) ? 0x14FFFFFF : 0x0D000000,
                    NativeTheme.dp(getContext(), 18));
                bg.setStroke(Math.max(1, NativeTheme.dp(getContext(), 0.5f)),
                    NativeTheme.hairline(getContext()));
                follow.setBackground(bg);
            }
        }
    }
}
