package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.bumptech.glide.Glide;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Recommendation page under the player, equivalent to iOS RelatedViewController. */
final class RelatedView extends FrameLayout {
    interface Listener {
        void onOpenVideo(VideoItem item);
    }

    private final Context context;
    private final BiliExtras extras;
    private final LinearLayout stack;
    private final TextView status;
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Listener listener;
    private ContentScrollListener scrollListener;
    private java.util.function.IntConsumer swipeListener;
    private float swipeDownX = 0;
    private float swipeDownY = 0;
    private boolean swipeTracking = false;
    private boolean swipeHorizontal = false;
    private boolean destroyed = false;

    RelatedView(Context context, BiliExtras extras, String bvid) {
        super(context);
        this.context = context;
        this.extras = extras;
        setBackgroundColor(NativeTheme.surface(context));

        ScrollView scroll = new ScrollView(context);
        scroll.setClipToPadding(false);
        scroll.setOnScrollChangeListener((view, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            int dy = scrollY - oldScrollY;
            if (dy != 0 && scrollListener != null) {
                scrollListener.onContentScroll(dy, scrollY);
            }
        });
        scroll.setPadding(0, NativeTheme.dp(context, 56), 0,
            NativeTheme.dp(context, 140));
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        FrostedBackdropView headerBlur = new FrostedBackdropView(context);
        FrameLayout.LayoutParams headerBlurParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 56));
        headerBlurParams.gravity = Gravity.TOP;
        addView(headerBlur, headerBlurParams);

        FrameLayout headerBar = new FrameLayout(context);
        headerBar.setBackgroundColor(NativeTheme.isDark(context)
            ? 0x94000000 : 0x57FFFFFF);
        FrameLayout.LayoutParams headerParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 56));
        headerParams.gravity = Gravity.TOP;
        addView(headerBar, headerParams);
        TextView headerTitle = new TextView(context);
        headerTitle.setText("推荐");
        headerTitle.setTextColor(NativeTheme.foreground(context));
        headerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        headerTitle.setTypeface(NativeTheme.titleTypeface());
        headerTitle.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams headerTitleParams = new FrameLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT);
        headerTitleParams.leftMargin = NativeTheme.dp(context, 18);
        headerBar.addView(headerTitle, headerTitleParams);
        View headerLine = new View(context);
        headerLine.setBackgroundColor(NativeTheme.hairline(context));
        FrameLayout.LayoutParams headerLineParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, Math.max(1, NativeTheme.dp(context, 0.5f)));
        headerLineParams.gravity = Gravity.BOTTOM;
        headerLineParams.leftMargin = NativeTheme.dp(context, 18);
        headerLineParams.rightMargin = NativeTheme.dp(context, 18);
        headerBar.addView(headerLine, headerLineParams);

        stack = new LinearLayout(context);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setPadding(NativeTheme.dp(context, 10), NativeTheme.dp(context, 4),
            NativeTheme.dp(context, 10), NativeTheme.dp(context, 24));
        scroll.addView(stack, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        status = new TextView(context);
        status.setText("正在加载推荐…");
        status.setTextColor(NativeTheme.secondary(context));
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, NativeTheme.dp(context, 24), 0, 0);
        stack.addView(status);

        load(bvid);
    }

    void setListener(Listener value) {
        listener = value;
    }

    void setOnSwipeListener(java.util.function.IntConsumer value) {
        swipeListener = value;
    }

    void setOnContentScrollListener(ContentScrollListener value) {
        scrollListener = value;
    }

    @Override public boolean onInterceptTouchEvent(android.view.MotionEvent event) {
        switch (event.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                swipeDownX = event.getX();
                swipeDownY = event.getY();
                swipeTracking = true;
                swipeHorizontal = false;
                return false;
            case android.view.MotionEvent.ACTION_MOVE:
                if (!swipeTracking) return false;
                float dx = event.getX() - swipeDownX;
                float dy = event.getY() - swipeDownY;
                float slop = NativeTheme.dp(context, 14);
                if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                    swipeHorizontal = true;
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    @Override public boolean onTouchEvent(android.view.MotionEvent event) {
        if (!swipeHorizontal) return super.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case android.view.MotionEvent.ACTION_MOVE:
                return true;
            case android.view.MotionEvent.ACTION_UP:
            case android.view.MotionEvent.ACTION_CANCEL:
                float dx = event.getX() - swipeDownX;
                if (Math.abs(dx) > NativeTheme.dp(context, 40) && swipeListener != null) {
                    swipeListener.accept(dx < 0 ? 1 : -1);
                }
                swipeHorizontal = false;
                swipeTracking = false;
                return true;
            default:
                return true;
        }
    }

    private void load(String bvid) {
        pool.execute(() -> {
            JSONObject value = extras.related(bvid);
            main.post(() -> {
                if (destroyed) return;
                if (value == null || !value.optBoolean("ok", false)) {
                    status.setText(value == null ? "推荐加载失败"
                        : value.optString("error", "推荐加载失败"));
                    return;
                }
                stack.removeView(status);
                JSONArray items = value.optJSONArray("items");
                if (items == null || items.length() == 0) {
                    status.setText("暂无相关推荐");
                    return;
                }
                for (int i = 0; i < items.length(); i++) {
                    JSONObject row = items.optJSONObject(i);
                    if (row == null) continue;
                    VideoItem video = VideoItem.from(row);
                    if (video.bvid.isEmpty()) continue;
                    View view = videoRow(video);
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                    params.topMargin = NativeTheme.dp(context, 6);
                    stack.addView(view, params);
                }
            });
        });
    }

    private View videoRow(VideoItem video) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setPadding(0, NativeTheme.dp(context, 6), 0, NativeTheme.dp(context, 6));
        row.setOnClickListener(v -> {
            if (listener != null) listener.onOpenVideo(video);
        });

        FrameLayout thumb = new FrameLayout(context);
        thumb.setBackground(NativeTheme.rounded(
            0xFFE4E7EC, NativeTheme.videoCornerRadius(context)));
        thumb.setClipToOutline(true);
        row.addView(thumb, new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 132), NativeTheme.dp(context, 74)));

        ImageView image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.addView(image, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        Glide.with(this).load(video.pic).centerCrop().into(image);

        TextView duration = new TextView(context);
        duration.setText(video.duration);
        duration.setTextColor(Color.WHITE);
        duration.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        duration.setTypeface(NativeTheme.numberTypeface());
        duration.setPadding(NativeTheme.dp(context, 4), 0, NativeTheme.dp(context, 4), 0);
        duration.setBackground(NativeTheme.rounded(0xB3000000, NativeTheme.dp(context, 4)));
        FrameLayout.LayoutParams durationParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        durationParams.gravity = Gravity.END | Gravity.BOTTOM;
        durationParams.rightMargin = NativeTheme.dp(context, 4);
        durationParams.bottomMargin = NativeTheme.dp(context, 4);
        thumb.addView(duration, durationParams);

        LinearLayout copy = new LinearLayout(context);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setMinimumHeight(NativeTheme.dp(context, 74));
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(
            0, LayoutParams.WRAP_CONTENT, 1f);
        copyParams.leftMargin = NativeTheme.dp(context, 10);
        row.addView(copy, copyParams);

        TextView title = new TextView(context);
        title.setText(video.title);
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLineSpacing(0, 1.15f);
        copy.addView(title, new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        TextView owner = new TextView(context);
        owner.setText(video.owner == null ? "" : video.owner);
        owner.setTextColor(NativeTheme.secondary(context));
        owner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        owner.setSingleLine(true);
        owner.setEllipsize(TextUtils.TruncateAt.END);
        owner.setVisibility(owner.getText().length() == 0 ? GONE : VISIBLE);
        LinearLayout.LayoutParams ownerParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ownerParams.topMargin = NativeTheme.dp(context, 3);
        copy.addView(owner, ownerParams);

        View spacer = new View(context);
        copy.addView(spacer, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout metaRow = new LinearLayout(context);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = NativeTheme.dp(context, 4);
        copy.addView(metaRow, metaParams);

        TextView play = new TextView(context);
        play.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        play.setSingleLine(true);
        play.setTextColor(NativeTheme.playColor(video.play));
        if (video.play > 0) {
            play.setText(NativeTheme.count(video.play) + "播放");
        } else {
            play.setVisibility(GONE);
        }
        metaRow.addView(play);

        View metaGap = new View(context);
        metaRow.addView(metaGap, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView fresh = new TextView(context);
        fresh.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        fresh.setSingleLine(true);
        fresh.setGravity(Gravity.END);
        fresh.setText(NativeTheme.freshness(video.pubdate));
        fresh.setTextColor(NativeTheme.freshnessColor(video.pubdate));
        fresh.setVisibility(fresh.getText().length() == 0 ? GONE : VISIBLE);
        metaRow.addView(fresh);
        return row;
    }

    void destroy() {
        destroyed = true;
        pool.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }
}
