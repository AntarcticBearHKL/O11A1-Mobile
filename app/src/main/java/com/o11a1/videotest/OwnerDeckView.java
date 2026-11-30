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
    private final List<Integer> stack = new ArrayList<>();
    private final Paint ringPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint ringTrack = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF ringRect = new RectF();
    private final int touchSlop;
    private final int singleDeckHeight;
    private final int stackedDeckHeight;
    private final int singleCardHeight;
    private final int stackedCardHeight;
    private Listener listener;
    private int currentIndex = 0;
    private float flipValue = 0;
    private float flipBaseValue = 0;
    private float lastDirection = -1;
    private boolean snapping = false;
    private boolean dragging = false;
    private boolean moved = false;
    private float downX = 0;
    private float downY = 0;
    private ValueAnimator snapAnimator;
    private int snapToken = 0;

    OwnerDeckView(Context context) {
        super(context);
        setClipChildren(false);
        setClipToPadding(false);
        setBackgroundColor(Color.TRANSPARENT);
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        singleDeckHeight = NativeTheme.dp(context, 108);
        stackedDeckHeight = NativeTheme.dp(context, 180);
        singleCardHeight = NativeTheme.dp(context, 108);
        stackedCardHeight = NativeTheme.dp(context, 138);
        setLayoutParams(new LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, singleDeckHeight));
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

    private int deckHeight() {
        return cards.size() > 1 ? stackedDeckHeight : singleDeckHeight;
    }

    private int cardHeight() {
        return cards.size() > 1 ? stackedCardHeight : singleCardHeight;
    }

    private void updateHeight() {
        int height = deckHeight();
        ViewGroup.LayoutParams params = getLayoutParams();
        if (params != null && params.height != height) {
            params.height = height;
            setLayoutParams(params);
        }
        int ch = cardHeight();
        for (OwnerCard card : cards) {
            ViewGroup.LayoutParams lp = card.getLayoutParams();
            if (lp != null && lp.height != ch) {
                lp.height = ch;
                card.setLayoutParams(lp);
            }
        }
        requestLayout();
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
            normalizeStack(previousMid);
            updateHeight();
            applyTransforms();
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
            addView(card, new LayoutParams(LayoutParams.MATCH_PARENT, cardHeight()));
            cards.add(card);
        }
        normalizeStack(previousMid);
        flipValue = 0;
        lastDirection = -1;
        for (OwnerCard card : cards) applyFollowState(card);
        updateHeight();
        requestLayout();
        applyTransforms();
    }

    private void normalizeStack(long preferredMid) {
        stack.clear();
        if (owners.isEmpty()) {
            currentIndex = 0;
            return;
        }
        int preferred = -1;
        for (int i = 0; i < owners.size(); i++) {
            if (owners.get(i).mid == preferredMid) {
                preferred = i;
                break;
            }
        }
        if (preferred >= 0) stack.add(preferred);
        for (int i = 0; i < owners.size(); i++) {
            if (!stack.contains(i)) stack.add(i);
        }
        currentIndex = stack.get(0);
    }

    private List<Integer> pendingOrder() {
        List<Integer> result = new ArrayList<>(stack.size());
        if (stack.size() > 1) {
            result.add(stack.get(stack.size() - 1));
            for (int i = 0; i < stack.size() - 1; i++) result.add(stack.get(i));
        } else {
            result.addAll(stack);
        }
        return result;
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
            MeasureSpec.makeMeasureSpec(deckHeight(), MeasureSpec.EXACTLY));
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int ch = cardHeight();
        int top = (b - t - ch) / 2;
        for (OwnerCard card : cards) {
            card.layout(0, top, width, top + ch);
        }
        if (!snapping) applyTransforms();
    }

    private float[] restPose(int position, int cardIndex) {
        if (cards.size() <= 1) return new float[]{0f, 0f, 0f, 1f};
        switch (position) {
            case 0:
                return new float[]{0f, 0f, cardIndex % 2 == 0 ? 1.03f : -1.03f, 1f};
            case 1:
                return new float[]{NativeTheme.dp(getContext(), 10),
                    NativeTheme.dp(getContext(), 8), 3.15f, 0.97f};
            default:
                return new float[]{NativeTheme.dp(getContext(), -12),
                    NativeTheme.dp(getContext(), 16), -3.7f, 0.945f};
        }
    }

    private void applyTransforms() {
        int count = cards.size();
        if (count == 0) return;
        if (count == 1) {
            OwnerCard card = cards.get(0);
            card.setTranslationX(0);
            card.setTranslationY(0);
            card.setScaleX(1f);
            card.setScaleY(1f);
            card.setRotation(0);
            card.setRotationY(0);
            card.setAlpha(1f);
            card.setTranslationZ(0f);
            card.setClickable(true);
            return;
        }
        if (stack.size() != count) normalizeStack(currentIndex < owners.size() ? owners.get(currentIndex).mid : 0);
        if (stack.isEmpty()) return;
        int width = Math.max(1, getWidth());
        float p = Math.max(0f, Math.min(1f, Math.abs(flipValue)));
        float eased = p * p * (3f - 2f * p);
        List<Integer> order = p > 0.001f ? pendingOrder() : stack;
        float direction = flipValue < 0 ? -1f : (flipValue > 0 ? 1f : lastDirection);
        int promoted = stack.get(stack.size() - 1);
        for (int i = 0; i < count; i++) {
            OwnerCard card = cards.get(i);
            int fromPosition = stack.indexOf(i);
            int toPosition = order.indexOf(i);
            if (fromPosition < 0 || toPosition < 0) continue;
            float[] from = restPose(fromPosition, i);
            float[] to = restPose(toPosition, i);
            float x = from[0] + (to[0] - from[0]) * eased;
            float y = from[1] + (to[1] - from[1]) * eased;
            float rotation = from[2] + (to[2] - from[2]) * eased;
            float scale = from[3] + (to[3] - from[3]) * eased;
            float rotationY = 0f;
            if (i == promoted) {
                float arc = (float) Math.sin(p * Math.PI);
                x += direction * arc * width * 0.24f;
                y -= arc * NativeTheme.dp(getContext(), 30);
                rotation += direction * arc * 5.2f;
                rotationY = direction * arc * 95f;
            }
            card.setTranslationX(x);
            card.setTranslationY(y);
            card.setScaleX(scale);
            card.setScaleY(scale);
            card.setRotation(rotation);
            card.setRotationY(rotationY);
            card.setAlpha(1f);
            int reference = p > 0.5f ? toPosition : fromPosition;
            card.setTranslationZ(i == promoted && p > 0.25f
                ? NativeTheme.dp(getContext(), 30)
                : NativeTheme.dp(getContext(), -Math.min(2, reference)));
            card.setClickable(i == stack.get(0) && !snapping && p < 0.01f);
        }
    }

    private void stopSnap() {
        snapToken += 1;
        if (snapAnimator != null) {
            snapAnimator.cancel();
            snapAnimator = null;
        }
        if (snapping) {
            snapping = false;
            applyTransforms();
        }
    }

    private void snap(final float target) {
        stopSnap();
        if (cards.size() <= 1) return;
        if (Math.abs(flipValue - target) < 0.001f) {
            flipValue = target == 0 ? 0 : flipValue;
            applyTransforms();
            if (target != 0) commitFlip();
            return;
        }
        snapping = true;
        final int token = ++snapToken;
        final float from = flipValue;
        final float to = target;
        final List<Integer> targetOrder = target == 0 ? null : pendingOrder();
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(300);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(value -> {
            if (token != snapToken) return;
            float t = (float) value.getAnimatedValue();
            flipValue = from + (to - from) * t;
            applyTransforms();
        });
        animator.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator animation) {
                if (token != snapToken) return;
                snapAnimator = null;
                flipValue = to;
                if (targetOrder != null) {
                    stack.clear();
                    stack.addAll(targetOrder);
                    currentIndex = stack.get(0);
                }
                flipValue = 0;
                snapping = false;
                applyTransforms();
                if (targetOrder != null) {
                    performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                }
            }
        });
        snapAnimator = animator;
        animator.start();
    }

    private void commitFlip() {
        List<Integer> order = pendingOrder();
        stack.clear();
        stack.addAll(order);
        currentIndex = stack.get(0);
        flipValue = 0;
        snapping = false;
        applyTransforms();
        performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (cards.size() <= 1) return false;
        if (dragging) return true;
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
                    float distance = Math.max(NativeTheme.dp(getContext(), 90),
                        getWidth() * 0.30f);
                    if (snapping) {
                        stopSnap();
                        flipBaseValue = flipValue - dx / distance;
                    } else {
                        flipBaseValue = flipValue;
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
        float distance = Math.max(NativeTheme.dp(getContext(), 90), getWidth() * 0.30f);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getX();
                downY = event.getY();
                dragging = false;
                moved = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getX() - downX;
                float dy = event.getY() - downY;
                if (!dragging) {
                    if (Math.abs(dx) > touchSlop && Math.abs(dx) > Math.abs(dy) * 1.15f) {
                        if (snapping) {
                            stopSnap();
                            flipBaseValue = flipValue - dx / distance;
                        } else {
                            flipBaseValue = flipValue;
                        }
                        dragging = true;
                        moved = true;
                    } else {
                        return true;
                    }
                }
                flipValue = Math.max(-1f, Math.min(1f, flipBaseValue + dx / distance));
                if (Math.abs(flipValue) > 0.001f) {
                    lastDirection = flipValue < 0 ? -1f : 1f;
                }
                applyTransforms();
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
                float target = Math.abs(flipValue) >= 0.38f
                    ? (flipValue < 0 ? -1f : 1f) : 0f;
                snap(target);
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
            setCameraDistance(getResources().getDisplayMetrics().density * 900f);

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
