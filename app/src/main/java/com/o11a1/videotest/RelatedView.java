package com.o11a1.videotest;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.core.view.GravityCompat;
import com.bumptech.glide.Glide;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;
import org.json.JSONArray;
import org.json.JSONObject;

/* JADX INFO: loaded from: classes3.dex */
final class RelatedView extends FrameLayout {
    private final Context context;
    private boolean destroyed;
    private final BiliExtras extras;
    private Listener listener;
    private final Handler main;
    private final ExecutorService pool;
    private ContentScrollListener scrollListener;
    private final LinearLayout stack;
    private final TextView status;
    private float swipeDownX;
    private float swipeDownY;
    private boolean swipeHorizontal;
    private IntConsumer swipeListener;
    private boolean swipeTracking;

    interface Listener {
        void onOpenVideo(VideoItem videoItem);
    }

    RelatedView(Context context, BiliExtras extras, String bvid) {
        super(context);
        this.pool = Executors.newSingleThreadExecutor();
        this.main = new Handler(Looper.getMainLooper());
        this.swipeDownX = 0.0f;
        this.swipeDownY = 0.0f;
        this.swipeTracking = false;
        this.swipeHorizontal = false;
        this.destroyed = false;
        this.context = context;
        this.extras = extras;
        setBackgroundColor(NativeTheme.surface(context));
        ScrollView scroll = new ScrollView(context);
        scroll.setClipToPadding(false);
        scroll.setOnScrollChangeListener(new View.OnScrollChangeListener() {
        final RelatedView f$0 = RelatedView.this; // from class: com.o11a1.videotest.RelatedView$$ExternalSyntheticLambda1
            @Override // android.view.View.OnScrollChangeListener
            public final void onScrollChange(View view, int i, int i2, int i3, int i4) {
                this.f$0.lambda$new$0(view, i, i2, i3, i4);
            }
        });
        scroll.setPadding(0, NativeTheme.dp(context, 56.0f), 0, NativeTheme.dp(context, 96.0f));
        FrameLayout contentHost = new FrameLayout(context);
        contentHost.setBackgroundColor(NativeTheme.surface(context));
        contentHost.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        addView(contentHost, new FrameLayout.LayoutParams(-1, -1));
        FrostedBackdropView headerBlur = new FrostedBackdropView(context);
        headerBlur.setSource(contentHost);
        headerBlur.setSolidColor(NativeTheme.solidGlassColor(context));
        headerBlur.setFrameIntervalMs(30L);
        headerBlur.setBlurRadiusDp(44.0f);
        headerBlur.setGpuBlurEnabled(false);
        FrameLayout.LayoutParams headerBlurParams = new FrameLayout.LayoutParams(-1, NativeTheme.dp(context, 56.0f));
        headerBlurParams.gravity = 48;
        addView(headerBlur, headerBlurParams);
        FrameLayout headerBar = new FrameLayout(context);
        headerBar.setBackgroundColor(NativeTheme.glassBarColor(context));
        FrameLayout.LayoutParams headerParams = new FrameLayout.LayoutParams(-1, NativeTheme.dp(context, 56.0f));
        headerParams.gravity = 48;
        addView(headerBar, headerParams);
        TextView headerTitle = new TextView(context);
        headerTitle.setText("推荐");
        headerTitle.setTextColor(NativeTheme.foreground(context));
        headerTitle.setTextSize(2, 15.0f);
        headerTitle.setTypeface(NativeTheme.bodyTypeface());
        headerTitle.setGravity(16);
        FrameLayout.LayoutParams headerTitleParams = new FrameLayout.LayoutParams(-2, -1);
        headerTitleParams.leftMargin = NativeTheme.dp(context, 18.0f);
        headerBar.addView(headerTitle, headerTitleParams);
        View headerLine = new View(context);
        headerLine.setBackgroundColor(NativeTheme.hairline(context));
        FrameLayout.LayoutParams headerLineParams = new FrameLayout.LayoutParams(-1, Math.max(1, NativeTheme.dp(context, 0.5f)));
        headerLineParams.gravity = 80;
        headerLineParams.leftMargin = NativeTheme.dp(context, 18.0f);
        headerLineParams.rightMargin = NativeTheme.dp(context, 18.0f);
        headerBar.addView(headerLine, headerLineParams);
        this.stack = new LinearLayout(context);
        this.stack.setOrientation(1);
        this.stack.setPadding(NativeTheme.dp(context, 10.0f), NativeTheme.dp(context, 4.0f), NativeTheme.dp(context, 10.0f), NativeTheme.dp(context, 16.0f));
        scroll.addView(this.stack, new FrameLayout.LayoutParams(-1, -2));
        this.status = new TextView(context);
        this.status.setText("正在加载推荐…");
        this.status.setTextColor(NativeTheme.secondary(context));
        this.status.setTextSize(2, 11.0f);
        this.status.setGravity(17);
        this.status.setPadding(0, NativeTheme.dp(context, 24.0f), 0, 0);
        this.stack.addView(this.status);
        load(bvid);
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$new$0(View view, int scrollX, int scrollY, int oldScrollX, int oldScrollY) {
        final RelatedView f$0 = RelatedView.this;
        int dy = scrollY - oldScrollY;
        if (dy != 0 && this.scrollListener != null) {
            this.scrollListener.onContentScroll(dy, scrollY);
        }
    }

    void setListener(Listener value) {
        this.listener = value;
    }

    void setOnSwipeListener(IntConsumer value) {
        this.swipeListener = value;
    }

    void setOnContentScrollListener(ContentScrollListener value) {
        this.scrollListener = value;
    }

    @Override // android.view.ViewGroup
    public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case 0:
                this.swipeDownX = event.getX();
                this.swipeDownY = event.getY();
                this.swipeTracking = true;
                this.swipeHorizontal = false;
                return false;
            case 1:
            default:
                return false;
            case 2:
                if (!this.swipeTracking) {
                    return false;
                }
                float dx = event.getX() - this.swipeDownX;
                float dy = event.getY() - this.swipeDownY;
                float slop = NativeTheme.dp(this.context, 14.0f);
                if (Math.abs(dx) <= slop || Math.abs(dx) <= Math.abs(dy) * 1.4f) {
                    return false;
                }
                this.swipeHorizontal = true;
                return true;
        }
    }

    @Override // android.view.View
    public boolean onTouchEvent(MotionEvent event) {
        if (!this.swipeHorizontal) {
            return super.onTouchEvent(event);
        }
        switch (event.getActionMasked()) {
            case 1:
            case 3:
                float dx = event.getX() - this.swipeDownX;
                if (Math.abs(dx) > NativeTheme.dp(this.context, 40.0f) && this.swipeListener != null) {
                    this.swipeListener.accept(dx < 0.0f ? 1 : -1);
                }
                this.swipeHorizontal = false;
                this.swipeTracking = false;
                return true;
            case 2:
                return true;
            default:
                return true;
        }
    }

    private void load(final String bvid) {
        this.pool.execute(new Runnable() {
        final RelatedView f$0 = RelatedView.this; // from class: com.o11a1.videotest.RelatedView$$ExternalSyntheticLambda2
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$load$2(bvid);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$load$2(String bvid) {
        final JSONObject value = this.extras.related(bvid);
        this.main.post(new Runnable() {
        final RelatedView f$0 = RelatedView.this; // from class: com.o11a1.videotest.RelatedView$$ExternalSyntheticLambda0
            @Override // java.lang.Runnable
            public final void run() {
                this.f$0.lambda$load$1(value);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$load$1(JSONObject value) {
        if (this.destroyed) {
            return;
        }
        if (value == null || !value.optBoolean("ok", false)) {
            this.status.setText(value != null ? value.optString("error", "推荐加载失败") : "推荐加载失败");
            return;
        }
        this.stack.removeView(this.status);
        JSONArray items = value.optJSONArray("items");
        if (items == null || items.length() == 0) {
            this.status.setText("暂无相关推荐");
            return;
        }
        for (int i = 0; i < items.length(); i++) {
            JSONObject row = items.optJSONObject(i);
            if (row != null) {
                VideoItem video = VideoItem.from(row);
                if (!video.bvid.isEmpty()) {
                    View view = videoRow(video);
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
                    params.topMargin = NativeTheme.dp(this.context, 6.0f);
                    this.stack.addView(view, params);
                    if (i < 4) {
                        this.extras.prefetchPlay(video, NativeTheme.quality(this.context));
                    }
                }
            }
        }
    }

    private View videoRow(final VideoItem video) {
        LinearLayout linearLayout = new LinearLayout(this.context);
        linearLayout.setOrientation(0);
        linearLayout.setGravity(48);
        linearLayout.setPadding(0, NativeTheme.dp(this.context, 6.0f), 0, NativeTheme.dp(this.context, 6.0f));
        linearLayout.setOnClickListener(new View.OnClickListener() {
        final RelatedView f$0 = RelatedView.this; // from class: com.o11a1.videotest.RelatedView$$ExternalSyntheticLambda3
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                this.f$0.lambda$videoRow$3(video, view);
            }
        });
        FrameLayout thumb = new FrameLayout(this.context);
        thumb.setBackground(NativeTheme.rounded(NativeTheme.mediaPlaceholder(this.context), NativeTheme.videoCornerRadius(this.context)));
        thumb.setClipToOutline(true);
        linearLayout.addView(thumb, new LinearLayout.LayoutParams(NativeTheme.dp(this.context, 132.0f), NativeTheme.dp(this.context, 74.0f)));
        ImageView image = new ImageView(this.context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.addView(image, new FrameLayout.LayoutParams(-1, -1));
        Glide.with(this).load(video.pic).centerCrop().into(image);
        TextView duration = new TextView(this.context);
        duration.setText(video.duration);
        duration.setTextColor(-1);
        duration.setTextSize(2, 11.0f);
        duration.setTypeface(NativeTheme.numberTypeface());
        duration.setPadding(NativeTheme.dp(this.context, 4.0f), 0, NativeTheme.dp(this.context, 4.0f), 0);
        duration.setBackground(NativeTheme.rounded(-1291845632, NativeTheme.dp(this.context, 4.0f)));
        FrameLayout.LayoutParams durationParams = new FrameLayout.LayoutParams(-2, -2);
        durationParams.gravity = 8388693;
        durationParams.rightMargin = NativeTheme.dp(this.context, 4.0f);
        durationParams.bottomMargin = NativeTheme.dp(this.context, 4.0f);
        thumb.addView(duration, durationParams);
        LinearLayout linearLayout2 = new LinearLayout(this.context);
        linearLayout2.setOrientation(1);
        linearLayout2.setMinimumHeight(NativeTheme.dp(this.context, 74.0f));
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(0, -2, 1.0f);
        copyParams.leftMargin = NativeTheme.dp(this.context, 10.0f);
        linearLayout.addView(linearLayout2, copyParams);
        TextView title = new TextView(this.context);
        title.setText(video.title);
        title.setTextColor(NativeTheme.foreground(this.context));
        title.setTextSize(2, 14.0f);
        title.setTypeface(NativeTheme.bodyTypeface());
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        NativeTheme.applyIosLineHeight(title, 17.0f);
        linearLayout2.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView owner = new TextView(this.context);
        owner.setText(video.owner == null ? "" : video.owner);
        owner.setTextColor(NativeTheme.secondary(this.context));
        owner.setTextSize(2, 11.0f);
        owner.setTypeface(NativeTheme.bodyTypeface());
        owner.setSingleLine(true);
        owner.setEllipsize(TextUtils.TruncateAt.END);
        owner.setVisibility(owner.getText().length() == 0 ? 8 : 0);
        LinearLayout.LayoutParams ownerParams = new LinearLayout.LayoutParams(-1, -2);
        ownerParams.topMargin = NativeTheme.dp(this.context, 3.0f);
        linearLayout2.addView(owner, ownerParams);
        View spacer = new View(this.context);
        linearLayout2.addView(spacer, new LinearLayout.LayoutParams(-1, 0, 1.0f));
        LinearLayout metaRow = new LinearLayout(this.context);
        metaRow.setOrientation(0);
        metaRow.setGravity(16);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(-1, -2);
        metaParams.topMargin = NativeTheme.dp(this.context, 4.0f);
        linearLayout2.addView(metaRow, metaParams);
        TextView play = new TextView(this.context);
        play.setTextSize(2, 11.0f);
        play.setTypeface(NativeTheme.bodyTypeface());
        play.setSingleLine(true);
        play.setTextColor(NativeTheme.playColor(this.context, video.play));
        if (video.play > 0) {
            play.setText(NativeTheme.count(video.play) + "播放");
        } else {
            play.setVisibility(8);
        }
        metaRow.addView(play);
        View metaGap = new View(this.context);
        metaRow.addView(metaGap, new LinearLayout.LayoutParams(0, 1, 1.0f));
        TextView fresh = new TextView(this.context);
        fresh.setTextSize(2, 11.0f);
        fresh.setTypeface(NativeTheme.bodyTypeface());
        fresh.setSingleLine(true);
        fresh.setGravity(GravityCompat.END);
        fresh.setText(NativeTheme.freshness(video.pubdate));
        fresh.setTextColor(NativeTheme.freshnessColor(video.pubdate));
        fresh.setVisibility(fresh.getText().length() == 0 ? 8 : 0);
        metaRow.addView(fresh);
        return linearLayout;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$videoRow$3(VideoItem video, View v) {
        if (this.listener != null) {
            this.listener.onOpenVideo(video);
        }
    }

    void destroy() {
        this.destroyed = true;
        this.pool.shutdownNow();
        this.main.removeCallbacksAndMessages(null);
    }
}
