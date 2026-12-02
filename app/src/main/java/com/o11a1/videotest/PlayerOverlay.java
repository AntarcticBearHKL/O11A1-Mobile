package com.o11a1.videotest;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.media3.common.Player;

import com.bumptech.glide.Glide;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import java.util.function.LongConsumer;

/**
 * Portrait player page, matching iOS PlayerViewController: a 16:9 stage on
 * top, the scrollable detail/comments/related pages under it, and the floating
 * glass tab dock. Includes drag-anywhere seeking, frosted seek bubble/loading
 * pill, edge-faded wheel, resume position, and profile pause/resume.
 */
final class PlayerOverlay extends FrameLayout implements FollowStore.Listener {
    private static final int TAB_DETAIL = 0;
    private static final int TAB_COMMENTS = 1;
    private static final int TAB_RELATED = 2;
    private static final int[] TAB_SOFT = {0xFFF6C9D5, 0xFFCDEBDD, 0xFFFBE9C6};
    private static final int[] TAB_DEEP = {0xFFB65D78, 0xFF4E8B6E, 0xFFA17C32};

    private final BiliApi api;
    private final CookieStore cookies;
    private final BiliExtras extras;
    private final VideoItem item;
    private final Runnable onClose;
    private final LongConsumer onProfile;
    private Consumer<VideoItem> onOpenVideo;
    private final VideoEngine engine;
    private final View sourceView;
    private final boolean handedOff;
    private final String handoffQualityLabel;
    private boolean returningToFeed = false;
    private boolean handedBack = false;
    private boolean openingTransition = false;
    private boolean openingStarted = false;
    private ValueAnimator openingAnimator;
    private final FrameLayout videoStage;
    private final FrameLayout contentHost;
    private final ImageView poster;
    private final View dim;
    private final LinearLayout topBar;
    private final LinearLayout bottomPanel;
    private final LinearLayout qualityToolbar;
    private final LinearLayout qualityOptions;
    private boolean qualityToolbarVisible = false;
    private boolean twoFingerTracking = false;
    private float twoFingerStartY = 0f;
    private final TextView titleView;
    private final TextView followButton;
    private final TextView ownerText;
    private final TextView ownerLink;
    private final TextView quality;
    private final TextView speed;
    private final TextView dmToggle;
    private final TextView dmSend;
    private final TextView seekBubble;
    private final LinearLayout loadingPill;
    private final TextView loadingText;
    private final ProgressBar loadingSpinner;
    private final ImageView loadingError;
    private final TextView danmakuError;
    private android.app.AlertDialog danmakuDialog;
    private long danmakuErrorCid = 0;
    private long danmakuErrorAt = 0;
    private boolean cidResolveScheduled = false;
    private boolean cidResolveInFlight = false;
    private int cidResolveAttempts = 0;
    private boolean missingCidReported = false;
    private final LinearLayout danmakuLogPanel;
    private final TextView danmakuLogText;
    private final List<String> danmakuLogLines = new ArrayList<>();
    private long danmakuLogStartedAt = 0;
    private boolean danmakuLogHidden = false;
    // Diagnostics overlay is a debug aid; keep it off the video.
    private static final boolean SHOW_DANMAKU_LOG = false;
    private final ProgressWheelView wheel;
    private final GridProgressView grid;
    private final DanmakuView danmaku;
    private final ImageButton playButton;
    private final LinearLayout liveChat;
    private final LinearLayout tabDock;
    private final TextView[] tabButtons = new TextView[3];
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private PlayerDetailView detailView;
    private CommentsPanelView commentsView;
    private RelatedView relatedView;
    private LiveChatClient liveChatClient;
    private final java.util.List<String[]> liveMessages = new java.util.ArrayList<>();
    private final int statusInset;
    private final int navInset;
    private int selectedTab = TAB_COMMENTS;
    private long tabLockUntil = 0;
    private boolean dockHidden = false;
    private int dockAccumulator = 0;
    private long dockLastChange = 0;
    private int contentScrollPosition = 0;
    private int qualityQn;
    private final List<Integer> availableQualities = new ArrayList<>();
    private boolean dashSource = false;
    private boolean dashFallbackTried = false;
    private boolean preferProgressive = false;
    private int loadToken = 0;
    private long initialStartMs = 0;
    private long durationMs = 0;
    private long lastSaveAt = 0;
    private long lastLiveSeekAt = 0;
    private long touchStartAt = 0;
    private float touchStartX = 0;
    private float touchStartY = 0;
    private float scrubStartRatio = 0;
    private float scrubRatio = 0;
    private boolean started = false;
    private boolean destroyed = false;
    private boolean closing = false;
    private boolean connecting = true;
    private boolean loadingVisible = false;
    private boolean errorMode = false;
    private boolean scrubbing = false;
    private boolean wasPlayingBeforeScrub = false;
    private boolean dragging = false;
    private boolean pulling = false;
    private boolean longPressed = false;
    private float pullProgress = 0;
    private boolean controlsVisible = true;
    private boolean following = false;
    private boolean danmakuOn = true;
    private boolean loopOn = false;
    private boolean live = false;
    private boolean profilePaused = false;
    private boolean profileWasPlaying = false;
    private boolean progressSaved = false;
    private boolean lastPlaybackPlaying = false;
    private boolean singleTapPending = false;
    private boolean edgeClosing = false;
    private boolean immersiveEdgeClose = false;
    private int edgeCloseStartTop = 0;
    private int edgeCloseStartHeight = 0;
    private float edgeStartX = 0;
    private long lastTapAt = 0;
    private final float[] speeds = {1f, 1.25f, 1.5f, 2f};
    private int speedIndex = 0;
    private float playbackSpeed = 1f;
    private int videoBottomPx = 0;
    private int panelTopPx = 0;
    private int topBarBottomPx = 0;
    private boolean videoGestureTracked = false;
    private final Runnable longPressRunnable;
    private final Runnable singleTapRunnable;
    private final Runnable hideControlsRunnable;

    PlayerOverlay(Context context, BiliApi api, CookieStore cookies, VideoItem item,
                  View sourceView, ImmersiveFeedView.Handoff handoff,
                  Runnable onClose, LongConsumer onProfile) {
        super(context);
        this.api = api;
        this.cookies = cookies;
        this.extras = new BiliExtras(cookies, api);
        this.item = item;
        this.sourceView = sourceView;
        this.onClose = onClose;
        this.onProfile = onProfile;
        setBackgroundColor(NativeTheme.surface(context));
        setClipChildren(true);
        FollowStore.init(context);
        WatchStore.init(context);

        statusInset = statusBarHeight(context);
        navInset = navBarHeight(context);
        handedOff = handoff != null && handoff.engine != null;
        handoffQualityLabel = handedOff ? handoff.qualityLabel : "";
        if (handedOff && handoff.cid > 0) item.cid = handoff.cid;
        engine = handedOff ? handoff.engine : new VideoEngine(context, cookies, false);
        live = item.roomId > 0;
        qualityQn = handedOff && handoff.quality > 0
            ? handoff.quality : NativeTheme.quality(context);
        if (handedOff && handoff.availableQn != null) {
            for (int qn : handoff.availableQn) {
                if (qn > 0 && !availableQualities.contains(qn)) {
                    availableQualities.add(qn);
                }
            }
        }
        initialStartMs = initialStart(context, item);

        videoStage = new FrameLayout(context);
        videoStage.setBackgroundColor(Color.BLACK);
        videoStage.setClipChildren(true);
        addView(videoStage, new LayoutParams(LayoutParams.MATCH_PARENT, 0));

        poster = new ImageView(context);
        poster.setScaleType(ImageView.ScaleType.CENTER_CROP);
        poster.setBackgroundColor(Color.BLACK);
        Glide.with(this).load(item.pic).centerCrop().into(poster);
        // Poster sits above the surface until the first video frame arrives, so
        // the stage never flashes black while the media source is connecting.
        engine.view().setClickable(false);
        engine.view().setFocusable(false);
        videoStage.addView(engine.view(), new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        videoStage.addView(poster, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        if (handedOff) {
            engine.adoptAsPlayer();
            poster.setVisibility(GONE);
            engine.view().setAlpha(1f);
            engine.view().setVisibility(VISIBLE);
        }

        danmaku = new DanmakuView(context, api, extras);
        videoStage.addView(danmaku, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        liveChat = new LinearLayout(context);
        liveChat.setOrientation(LinearLayout.VERTICAL);
        liveChat.setGravity(Gravity.BOTTOM);
        liveChat.setVisibility(View.GONE);
        FrameLayout.LayoutParams chatParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        chatParams.gravity = Gravity.BOTTOM;
        chatParams.leftMargin = NativeTheme.dp(context, 14);
        chatParams.rightMargin = NativeTheme.dp(context, 14);
        chatParams.bottomMargin = NativeTheme.dp(context, 112);
        videoStage.addView(liveChat, chatParams);

        dim = new View(context);
        dim.setBackgroundColor(0x1A000000);
        dim.setClickable(false);
        videoStage.addView(dim, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        topBar = new LinearLayout(context);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setPadding(NativeTheme.dp(context, 6), NativeTheme.dp(context, 4),
            NativeTheme.dp(context, 12), NativeTheme.dp(context, 4));
        GradientDrawable topFade = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xA6000000, 0x00000000});
        topBar.setBackground(topFade);
        videoStage.addView(topBar, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        ImageButton back = new ImageButton(context);
        back.setImageResource(R.drawable.ic_back);
        back.setBackgroundColor(Color.TRANSPARENT);
        back.setColorFilter(Color.WHITE);
        back.setOnClickListener(v -> close());
        topBar.addView(back, new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 44), NativeTheme.dp(context, 44)));

        titleView = new TextView(context);
        titleView.setText(item.title);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        titleView.setTypeface(NativeTheme.titleTypeface());
        titleView.setMaxLines(1);
        titleView.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.leftMargin = NativeTheme.dp(context, 4);
        topBar.addView(titleView, titleParams);

        dmSend = new TextView(context);
        dmSend.setText("＋弹");
        dmSend.setTextColor(0xCCFFFFFF);
        dmSend.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        dmSend.setTypeface(NativeTheme.numberTypeface());
        dmSend.setGravity(Gravity.CENTER);
        dmSend.setOnClickListener(v -> showDanmakuInput());
        topBar.addView(dmSend, new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 34), NativeTheme.dp(context, 30)));

        dmToggle = new TextView(context);
        dmToggle.setText("弹");
        dmToggle.setTextColor(0xCCFFFFFF);
        dmToggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        dmToggle.setTypeface(NativeTheme.numberTypeface());
        dmToggle.setGravity(Gravity.CENTER);
        dmToggle.setOnClickListener(v -> {
            danmakuOn = !danmakuOn;
            danmaku.setDanmakuEnabled(danmakuOn);
            if (danmakuOn) ensureDanmakuLoaded();
            dmToggle.setTextColor(danmakuOn ? 0xFFFFFFFF : 0x66FFFFFF);
            if (detailView != null) detailView.setPlaybackState(qualityQn, danmakuOn, loopOn);
        });
        LinearLayout.LayoutParams dmToggleParams = new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 28), NativeTheme.dp(context, 30));
        dmToggleParams.leftMargin = NativeTheme.dp(context, 2);
        topBar.addView(dmToggle, dmToggleParams);

        followButton = new TextView(context);
        followButton.setText("关注");
        followButton.setTextColor(Color.WHITE);
        followButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        followButton.setTypeface(NativeTheme.titleTypeface());
        followButton.setGravity(Gravity.CENTER);
        followButton.setPadding(NativeTheme.dp(context, 12), 0,
            NativeTheme.dp(context, 12), 0);
        followButton.setBackground(NativeTheme.rounded(0x33FFFFFF,
            NativeTheme.dp(context, 15)));
        LinearLayout.LayoutParams followParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, NativeTheme.dp(context, 30));
        topBar.addView(followButton, followParams);
        followButton.setOnClickListener(v -> toggleFollow());

        playButton = new ImageButton(context);
        playButton.setImageResource(R.drawable.ic_play_filled);
        playButton.setBackground(NativeTheme.rounded(0x4D000000, NativeTheme.dp(context, 32)));
        playButton.setColorFilter(Color.WHITE);
        playButton.setPadding(NativeTheme.dp(context, 18), NativeTheme.dp(context, 18),
            NativeTheme.dp(context, 18), NativeTheme.dp(context, 18));
        playButton.setOnClickListener(v -> togglePlay());
        LayoutParams playParams = new LayoutParams(
            NativeTheme.dp(context, 64), NativeTheme.dp(context, 64));
        playParams.gravity = Gravity.CENTER;
        videoStage.addView(playButton, playParams);

        loadingPill = new LinearLayout(context);
        loadingPill.setOrientation(LinearLayout.HORIZONTAL);
        loadingPill.setGravity(Gravity.CENTER_VERTICAL);
        loadingPill.setPadding(NativeTheme.dp(context, 14), NativeTheme.dp(context, 10),
            NativeTheme.dp(context, 14), NativeTheme.dp(context, 10));
        loadingPill.setMinimumHeight(NativeTheme.dp(context, 46));
        loadingPill.setBackground(NativeTheme.glassPanel(context,
            NativeTheme.dp(context, 8)));
        loadingPill.setElevation(NativeTheme.dp(context, 8));
        LayoutParams loadingParams = new LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        loadingParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        loadingParams.topMargin = NativeTheme.dp(context, 56);
        videoStage.addView(loadingPill, loadingParams);

        loadingSpinner = new ProgressBar(context, null,
            android.R.attr.progressBarStyleSmall);
        loadingSpinner.setIndeterminateTintList(ColorStateList.valueOf(
            NativeTheme.secondary(context)));
        loadingPill.addView(loadingSpinner, new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 18), NativeTheme.dp(context, 18)));

        loadingError = new ImageView(context);
        loadingError.setImageResource(android.R.drawable.ic_dialog_alert);
        loadingError.setColorFilter(NativeTheme.ROSE);
        loadingError.setVisibility(View.GONE);
        LinearLayout.LayoutParams errorIconParams = new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 16), NativeTheme.dp(context, 16));
        errorIconParams.rightMargin = NativeTheme.dp(context, 2);
        loadingPill.addView(loadingError, errorIconParams);

        loadingText = new TextView(context);
        loadingText.setText("正在连接…");
        loadingText.setTextColor(NativeTheme.foreground(context));
        loadingText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        loadingText.setMaxWidth(NativeTheme.dp(context, 240));
        LinearLayout.LayoutParams loadingTextParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        loadingTextParams.leftMargin = NativeTheme.dp(context, 10);
        loadingPill.addView(loadingText, loadingTextParams);
        showLoading("正在连接…");
        playButton.setAlpha(0f);
        playButton.setClickable(false);

        danmakuError = new TextView(context);
        danmakuError.setText("弹幕连接失败\n轻点重试");
        danmakuError.setTextColor(NativeTheme.foreground(context));
        danmakuError.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        danmakuError.setGravity(Gravity.CENTER);
        danmakuError.setPadding(NativeTheme.dp(context, 14), NativeTheme.dp(context, 10),
            NativeTheme.dp(context, 14), NativeTheme.dp(context, 10));
        danmakuError.setBackground(NativeTheme.glassPanel(context,
            NativeTheme.dp(context, 8)));
        danmakuError.setVisibility(View.GONE);
        danmakuError.setOnClickListener(v -> retryDanmaku());
        LayoutParams danmakuErrorParams = new LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        danmakuErrorParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        danmakuErrorParams.topMargin = NativeTheme.dp(context, 112);
        videoStage.addView(danmakuError, danmakuErrorParams);
        danmaku.setOnError(message -> {
            appendDanmakuLog("错误：" + message);
            danmakuError.setText(message);
            danmakuError.setVisibility(View.VISIBLE);
            danmakuError.bringToFront();
            showDanmakuErrorDialog(message);
        });
        danmaku.setOnRecover(() -> {
            danmakuError.setVisibility(View.GONE);
            cidResolveAttempts = 0;
            cidResolveScheduled = false;
            missingCidReported = false;
            if (danmakuDialog != null) {
                danmakuDialog.dismiss();
                danmakuDialog = null;
            }
        });
        danmaku.setOnEmpty(() -> {
            danmakuError.setVisibility(View.GONE);
            danmakuErrorCid = 0;
            danmakuErrorAt = 0;
            if (danmakuDialog != null) {
                danmakuDialog.dismiss();
                danmakuDialog = null;
            }
        });
        danmaku.setOnTrace(this::appendDanmakuLog);

        contentHost = new FrameLayout(context);
        contentHost.setBackgroundColor(NativeTheme.surface(context));
        FrameLayout.LayoutParams contentParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        addView(contentHost, contentParams);

        tabDock = new LinearLayout(context);
        tabDock.setOrientation(LinearLayout.HORIZONTAL);
        tabDock.setGravity(Gravity.CENTER);
        tabDock.setPadding(NativeTheme.dp(context, 5), 0,
            NativeTheme.dp(context, 5), 0);
        GradientDrawable dockBg = NativeTheme.rounded(
            NativeTheme.isDark(context) ? 0x94000000 : 0x99FFFFFF,
            NativeTheme.dp(context, 18));
        dockBg.setStroke(Math.max(1, NativeTheme.dp(context, 0.5f)),
            NativeTheme.hairline(context));
        tabDock.setBackground(dockBg);
        tabDock.setElevation(NativeTheme.dp(context, 10));
        int dockWidth = Math.min(NativeTheme.dp(context, 304),
            context.getResources().getDisplayMetrics().widthPixels - NativeTheme.dp(context, 24));
        FrameLayout.LayoutParams dockParams = new FrameLayout.LayoutParams(
            dockWidth, NativeTheme.dp(context, 66));
        dockParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        dockParams.bottomMargin = NativeTheme.dp(context, 28) + navInset;
        contentHost.addView(tabDock, dockParams);

        String[] tabTitles = {"详情", "评论", "推荐"};
        int[] tabIcons = {R.drawable.ic_tab_detail, R.drawable.ic_comment_bubble,
            R.drawable.ic_tab_recommend};
        int gap = NativeTheme.dp(context, 3);
        int buttonWidth = (dockWidth - NativeTheme.dp(context, 10)
            - gap * 2) / 3;
        for (int i = 0; i < 3; i++) {
            final int index = i;
            TextView button = new TextView(context);
            button.setText(tabTitles[i]);
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            button.setTypeface(NativeTheme.titleTypeface());
            button.setGravity(Gravity.CENTER);
            button.setSingleLine(true);
            android.graphics.drawable.Drawable tabIcon =
                getResources().getDrawable(tabIcons[i]).mutate();
            int iconSide = NativeTheme.dp(context, 14);
            tabIcon.setBounds(0, 0, iconSide, iconSide);
            button.setCompoundDrawablesRelative(tabIcon, null, null, null);
            button.setCompoundDrawablePadding(NativeTheme.dp(context, 5));
            button.setClickable(true);
            button.setOnClickListener(v -> selectTab(index));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                buttonWidth, NativeTheme.dp(context, 52));
            if (i > 0) params.leftMargin = gap;
            params.gravity = Gravity.CENTER_VERTICAL;
            tabDock.addView(button, params);
            tabButtons[i] = button;
        }
        updateTabStyles();

        bottomPanel = new LinearLayout(context);
        bottomPanel.setOrientation(LinearLayout.VERTICAL);
        bottomPanel.setPadding(NativeTheme.dp(context, 12), NativeTheme.dp(context, 8),
            NativeTheme.dp(context, 12), NativeTheme.dp(context, 8));
        GradientDrawable panelBg = NativeTheme.rounded(0xE6141414,
            NativeTheme.dp(context, 8));
        panelBg.setStroke(Math.max(1, NativeTheme.dp(context, 0.5f)), 0x26FFFFFF);
        bottomPanel.setBackground(panelBg);
        bottomPanel.setElevation(NativeTheme.dp(context, 10));
        FrameLayout.LayoutParams panelParams = new FrameLayout.LayoutParams(
            Math.round(context.getResources().getDisplayMetrics().widthPixels * 0.9f),
            NativeTheme.dp(context, 136));
        panelParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        addView(bottomPanel, panelParams);

        LinearLayout ownerRow = new LinearLayout(context);
        ownerRow.setOrientation(LinearLayout.HORIZONTAL);
        ownerRow.setGravity(Gravity.CENTER_VERTICAL);
        ownerRow.setMinimumHeight(NativeTheme.dp(context, 16));
        ownerRow.setOnClickListener(v -> openProfile(item.mid));
        bottomPanel.addView(ownerRow, new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        ownerText = new TextView(context);
        ownerText.setText(item.owner);
        ownerText.setTextColor(Color.WHITE);
        ownerText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        ownerText.setSingleLine(true);
        ownerText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ownerRow.addView(ownerText, new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        ownerLink = new TextView(context);
        ownerLink.setText("UP 主页");
        ownerLink.setTextColor(0xB3FFFFFF);
        ownerLink.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        ownerLink.setGravity(Gravity.CENTER);
        ownerLink.setOnClickListener(v -> openProfile(item.mid));
        ownerRow.addView(ownerLink, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT));

        grid = new GridProgressView(context);
        LinearLayout.LayoutParams gridParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 18));
        gridParams.topMargin = NativeTheme.dp(context, 6);
        bottomPanel.addView(grid, gridParams);
        grid.setOnScrub(this::onWheelScrub);

        wheel = new ProgressWheelView(context);
        LinearLayout.LayoutParams wheelParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 48));
        wheelParams.topMargin = NativeTheme.dp(context, 2);
        bottomPanel.addView(wheel, wheelParams);
        wheel.setOnScrub(this::onWheelScrub);

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        bottomPanel.addView(actions, new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 30)));

        ImageButton commentsButton = iconButton(R.drawable.ic_comment_bubble);
        commentsButton.setOnClickListener(v -> {
            selectTab(TAB_COMMENTS);
            hideControls();
        });
        LinearLayout.LayoutParams commentsParams = new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 34), NativeTheme.dp(context, 30));
        commentsParams.leftMargin = NativeTheme.dp(context, 6);
        actions.addView(commentsButton, commentsParams);

        LinearLayout.LayoutParams likeParams = new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 34), NativeTheme.dp(context, 30));
        likeParams.leftMargin = NativeTheme.dp(context, 18);
        ImageButton likeButton = iconButton(R.drawable.ic_heart);
        likeButton.setOnClickListener(v -> pool.execute(() -> extras.like(item.aid, true)));
        actions.addView(likeButton, likeParams);

        LinearLayout.LayoutParams coinParams = new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 34), NativeTheme.dp(context, 30));
        coinParams.leftMargin = NativeTheme.dp(context, 18);
        ImageButton coinButton = iconButton(R.drawable.ic_coin);
        coinButton.setOnClickListener(v -> pool.execute(
            () -> extras.coin(item.aid, 1, true)));
        actions.addView(coinButton, coinParams);

        LinearLayout.LayoutParams favParams = new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 34), NativeTheme.dp(context, 30));
        favParams.leftMargin = NativeTheme.dp(context, 18);
        ImageButton favButton = iconButton(R.drawable.ic_star);
        favButton.setOnClickListener(v -> pool.execute(
            () -> extras.favorite(item.aid, true)));
        actions.addView(favButton, favParams);

        View spacer = new View(context);
        actions.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        quality = new TextView(context);
        quality.setTextColor(0xB3FFFFFF);
        quality.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        quality.setTypeface(NativeTheme.numberTypeface());
        quality.setText(qualityLabel(qualityQn));
        quality.setGravity(Gravity.CENTER);
        quality.setPadding(NativeTheme.dp(context, 4), 0, NativeTheme.dp(context, 4), 0);
        quality.setOnClickListener(v -> cycleQuality());
        actions.addView(quality, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        speed = new TextView(context);
        speed.setTextColor(0xB3FFFFFF);
        speed.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        speed.setTypeface(NativeTheme.numberTypeface());
        speed.setText("1.0x");
        speed.setPadding(NativeTheme.dp(context, 6), 0, 0, 0);
        speed.setGravity(Gravity.CENTER);
        speed.setOnClickListener(v -> cycleSpeed());
        actions.addView(speed, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        seekBubble = new TextView(context);
        seekBubble.setTextColor(Color.WHITE);
        seekBubble.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        seekBubble.setTypeface(NativeTheme.numberTypeface());
        seekBubble.setGravity(Gravity.CENTER);
        seekBubble.setMinWidth(NativeTheme.dp(context, 80));
        seekBubble.setPadding(NativeTheme.dp(context, 6), 0,
            NativeTheme.dp(context, 6), 0);
        GradientDrawable bubbleBg = NativeTheme.rounded(0x99000000,
            NativeTheme.dp(context, 5));
        bubbleBg.setStroke(Math.max(1, NativeTheme.dp(context, 0.5f)), 0x24FFFFFF);
        seekBubble.setBackground(bubbleBg);
        seekBubble.setElevation(NativeTheme.dp(context, 8));
        seekBubble.setVisibility(View.GONE);
        FrameLayout.LayoutParams bubbleParams = new FrameLayout.LayoutParams(
            NativeTheme.dp(context, 80), NativeTheme.dp(context, 21));
        bubbleParams.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        addView(seekBubble, bubbleParams);

        qualityToolbar = new LinearLayout(context);
        qualityToolbar.setOrientation(LinearLayout.HORIZONTAL);
        qualityToolbar.setGravity(Gravity.CENTER_VERTICAL);
        qualityToolbar.setPadding(NativeTheme.dp(context, 10), NativeTheme.dp(context, 6),
            NativeTheme.dp(context, 8), NativeTheme.dp(context, 6));
        GradientDrawable qualityBg = NativeTheme.rounded(0xE6141414,
            NativeTheme.dp(context, 8));
        qualityBg.setStroke(Math.max(1, NativeTheme.dp(context, 0.5f)), 0x26FFFFFF);
        qualityToolbar.setBackground(qualityBg);
        qualityToolbar.setElevation(NativeTheme.dp(context, 10));
        qualityToolbar.setVisibility(View.GONE);
        TextView qualityTitle = new TextView(context);
        qualityTitle.setText("清晰度");
        qualityTitle.setTextColor(0xD1FFFFFF);
        qualityTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        qualityTitle.setTypeface(NativeTheme.titleTypeface());
        qualityToolbar.addView(qualityTitle, new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        qualityOptions = new LinearLayout(context);
        qualityOptions.setOrientation(LinearLayout.HORIZONTAL);
        qualityOptions.setGravity(Gravity.CENTER_VERTICAL);
        HorizontalScrollView qualityScroller = new HorizontalScrollView(context);
        qualityScroller.setHorizontalScrollBarEnabled(false);
        qualityScroller.setOverScrollMode(View.OVER_SCROLL_NEVER);
        qualityScroller.addView(qualityOptions, new FrameLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams optionsParams = new LinearLayout.LayoutParams(
            0, LayoutParams.WRAP_CONTENT, 1f);
        optionsParams.leftMargin = NativeTheme.dp(context, 8);
        qualityToolbar.addView(qualityScroller, optionsParams);
        TextView qualityClose = new TextView(context);
        qualityClose.setText("×");
        qualityClose.setTextColor(0xA6FFFFFF);
        qualityClose.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        qualityClose.setGravity(Gravity.CENTER);
        qualityClose.setPadding(NativeTheme.dp(context, 8), 0,
            NativeTheme.dp(context, 4), 0);
        qualityClose.setOnClickListener(v -> hideQualityToolbar());
        qualityToolbar.addView(qualityClose, new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 28), NativeTheme.dp(context, 28)));
        FrameLayout.LayoutParams qualityParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        qualityParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        qualityParams.leftMargin = NativeTheme.dp(context, 16);
        qualityParams.rightMargin = NativeTheme.dp(context, 16);
        qualityParams.bottomMargin = NativeTheme.dp(context, 24) + navInset;
        addView(qualityToolbar, qualityParams);

        danmakuLogPanel = new LinearLayout(context);
        danmakuLogPanel.setOrientation(LinearLayout.VERTICAL);
        danmakuLogPanel.setPadding(NativeTheme.dp(context, 12), NativeTheme.dp(context, 8),
            NativeTheme.dp(context, 12), NativeTheme.dp(context, 10));
        GradientDrawable logBg = NativeTheme.rounded(0xD9000000,
            NativeTheme.dp(context, 10));
        logBg.setStroke(Math.max(1, NativeTheme.dp(context, 0.5f)), 0x33FFFFFF);
        danmakuLogPanel.setBackground(logBg);
        danmakuLogPanel.setElevation(NativeTheme.dp(context, 12));
        danmakuLogPanel.setVisibility(View.GONE);

        LinearLayout logHeader = new LinearLayout(context);
        logHeader.setOrientation(LinearLayout.HORIZONTAL);
        logHeader.setGravity(Gravity.CENTER_VERTICAL);
        danmakuLogPanel.addView(logHeader, new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        TextView logTitle = new TextView(context);
        logTitle.setText("弹幕加载进度");
        logTitle.setTextColor(0xEBFFFFFF);
        logTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        logTitle.setTypeface(NativeTheme.titleTypeface());
        logHeader.addView(logTitle, new LinearLayout.LayoutParams(
            0, LayoutParams.WRAP_CONTENT, 1f));

        TextView logClose = new TextView(context);
        logClose.setText("×");
        logClose.setTextColor(0xB3FFFFFF);
        logClose.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        logClose.setGravity(Gravity.CENTER);
        logClose.setPadding(NativeTheme.dp(context, 6), 0,
            NativeTheme.dp(context, 6), 0);
        logClose.setOnClickListener(v -> {
            danmakuLogHidden = true;
            danmakuLogPanel.setVisibility(View.GONE);
        });
        logHeader.addView(logClose, new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 24), NativeTheme.dp(context, 24)));

        danmakuLogText = new TextView(context);
        danmakuLogText.setTextColor(0xD9FFFFFF);
        danmakuLogText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        danmakuLogText.setTypeface(android.graphics.Typeface.MONOSPACE);
        danmakuLogText.setLineSpacing(NativeTheme.dp(context, 1), 1f);
        danmakuLogText.setMaxLines(9);
        LinearLayout.LayoutParams logTextParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        logTextParams.topMargin = NativeTheme.dp(context, 4);
        danmakuLogPanel.addView(danmakuLogText, logTextParams);

        FrameLayout.LayoutParams logParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        logParams.gravity = Gravity.TOP;
        logParams.leftMargin = NativeTheme.dp(context, 12);
        logParams.rightMargin = NativeTheme.dp(context, 12);
        logParams.topMargin = statusInset + NativeTheme.dp(context, 56);
        addView(danmakuLogPanel, logParams);

        longPressRunnable = () -> {
            if (!engine.isPlaying() || pulling || scrubbing) return;
            longPressed = true;
            engine.setSpeed(2f);
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS);
        };
        singleTapRunnable = () -> {
            singleTapPending = false;
            if (controlsVisible) hideControls(); else showControls();
        };
        hideControlsRunnable = this::hideControls;

        engine.setListener(new VideoEngine.Listener() {
            @Override public void onProgress(long positionMs, long durationMsValue, boolean playing) {
                if (durationMsValue > 0) durationMs = durationMsValue;
                if (!scrubbing) {
                    wheel.setProgress(positionMs, durationMsValue);
                    grid.setProgress(positionMs, durationMsValue);
                }
                danmaku.setPlaying(playing, positionMs);
                updatePlayState(playing);
                updateLoadingState();
                long now = System.currentTimeMillis();
                if (now - lastSaveAt > 5000) {
                    lastSaveAt = now;
                    WatchStore.save(item.bvid, positionMs, durationMsValue);
                }
            }

            @Override public void onReady() {
                connecting = false;
                poster.setVisibility(View.GONE);
                hideLoading();
                updatePlayState(engine.isPlaying());
            }

            @Override public void onFirstFrame() {
                connecting = false;
                poster.setVisibility(View.GONE);
                hideLoading();
            }

            @Override public void onError(String message) {
                connecting = false;
                if (dashSource && !dashFallbackTried && item.roomId == 0) {
                    // Some devices/codecs reject Bilibili's fragmented DASH
                    // tracks. Fall back to the single-file stream once instead
                    // of leaving the page on an error screen.
                    dashFallbackTried = true;
                    preferProgressive = true;
                    loadQuality(qualityQn);
                    return;
                }
                showError(message + "\n轻点重试");
            }
        });

        if (!live && !handedOff) loadQuality(qualityQn);
        else if (live) {
            wheel.setVisibility(View.GONE);
            grid.setVisibility(View.GONE);
            liveChat.setVisibility(View.VISIBLE);
            quality.setText("LIVE");
            startLiveChat();
        } else {
            connecting = false;
            hideLoading();
            quality.setText(handoffQualityLabel.isEmpty()
                ? qualityLabel(qualityQn) : handoffQualityLabel);
            if (handoff != null && handoff.durationMs > 0) {
                durationMs = handoff.durationMs;
                wheel.setProgress(handoff.positionMs, handoff.durationMs);
                grid.setProgress(handoff.positionMs, handoff.durationMs);
            }
            updatePlayState(engine.isPlaying());
        }
        beginDanmakuLog();
        if (handedOff && item.cid > 0) {
            appendDanmakuLog("信息流交接 CID=" + item.cid);
        }
        if (!live) ensureDanmakuLoaded();
        else appendDanmakuLog("直播模式，不加载视频弹幕");
        if (item.mid > 0) {
            refreshFollow();
            FollowStore.addListener(this);
        }
        tabLockUntil = System.currentTimeMillis() + 700;
        selectTab(TAB_COMMENTS);
        // Prepare the detail page up front so its ten recommended videos load
        // with the player instead of waiting for the tab to be opened.
        ensureDetail();
        showControls();
        postDelayed(hideControlsRunnable, 4200);
    }

    void setOnOpenVideo(Consumer<VideoItem> value) {
        onOpenVideo = value;
    }

    private static int statusBarHeight(Context context) {
        int id = context.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id)
            : NativeTheme.dp(context, 24);
    }

    private static int navBarHeight(Context context) {
        int id = context.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id) : 0;
    }

    private static long initialStart(Context context, VideoItem item) {
        long seconds = WatchStore.position(item.bvid);
        seconds = Math.max(seconds, Math.max(0, item.progressSec));
        if (seconds < 5) return 0;
        if (item.durationSec > 0 && item.durationSec - seconds <= 3) return 0;
        return seconds * 1000L;
    }

    private ImageButton iconButton(int resource) {
        ImageButton button = new ImageButton(getContext());
        button.setImageResource(resource);
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setColorFilter(Color.WHITE);
        button.setPadding(NativeTheme.dp(getContext(), 3), NativeTheme.dp(getContext(), 2),
            NativeTheme.dp(getContext(), 3), NativeTheme.dp(getContext(), 2));
        return button;
    }

    private void layoutStage() {
        int width = getWidth();
        if (width <= 0 || openingTransition) return;
        int videoHeight = Math.round(width * 9f / 16f);
        FrameLayout.LayoutParams stageParams =
            (FrameLayout.LayoutParams) videoStage.getLayoutParams();
        stageParams.topMargin = statusInset;
        stageParams.height = videoHeight;
        videoStage.setLayoutParams(stageParams);
        FrameLayout.LayoutParams contentParams =
            (FrameLayout.LayoutParams) contentHost.getLayoutParams();
        contentParams.topMargin = statusInset + videoHeight;
        contentParams.height = Math.max(0, getHeight() - statusInset - videoHeight);
        contentHost.setLayoutParams(contentParams);
        int panelHeight = NativeTheme.dp(getContext(), 136);
        int panelTop = statusInset + videoHeight - panelHeight - NativeTheme.dp(getContext(), 8);
        videoBottomPx = statusInset + videoHeight;
        panelTopPx = panelTop;
        topBarBottomPx = statusInset + NativeTheme.dp(getContext(), 52);
        FrameLayout.LayoutParams panelParams =
            (FrameLayout.LayoutParams) bottomPanel.getLayoutParams();
        panelParams.topMargin = panelTop;
        bottomPanel.setLayoutParams(panelParams);
        FrameLayout.LayoutParams bubbleParams =
            (FrameLayout.LayoutParams) seekBubble.getLayoutParams();
        bubbleParams.topMargin = panelTop - NativeTheme.dp(getContext(), 27);
        seekBubble.setLayoutParams(bubbleParams);
        FrameLayout.LayoutParams loadingParams =
            (FrameLayout.LayoutParams) loadingPill.getLayoutParams();
        loadingParams.topMargin = Math.max(NativeTheme.dp(getContext(), 50),
            videoHeight - panelHeight - NativeTheme.dp(getContext(), 64));
        loadingPill.setLayoutParams(loadingParams);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        layoutStage();
        startOpeningTransition();
    }

    /**
     * Morph the handed-off feed video from its full-screen frame into the top
     * half-screen stage so opening the player keeps the same picture on screen.
     */
    private void startOpeningTransition() {
        if (openingStarted || openingTransition
            || !(sourceView instanceof ImmersiveFeedView.ImmersivePageView)) return;
        int height = getHeight();
        int width = getWidth();
        if (height <= 0 || width <= 0) return;
        openingStarted = true;
        FrameLayout.LayoutParams params =
            (FrameLayout.LayoutParams) videoStage.getLayoutParams();
        if (params == null) return;
        final int finalTop = params.topMargin;
        final int finalHeight = params.height;
        int sourceTop = 0;
        int sourceHeight = height;
        if (sourceView != null && sourceView.getHeight() > 0
            && sourceView.getWidth() > 0) {
            int[] location = new int[2];
            sourceView.getLocationOnScreen(location);
            int[] own = new int[2];
            getLocationOnScreen(own);
            sourceTop = Math.max(0, location[1] - own[1]);
            sourceHeight = Math.min(height, sourceView.getHeight());
        }
        if (sourceHeight <= finalHeight + 4) return;
        openingTransition = true;
        params.topMargin = sourceTop;
        params.height = sourceHeight;
        videoStage.setLayoutParams(params);
        bringChildToFront(videoStage);
        contentHost.setAlpha(0f);
        topBar.setAlpha(0f);
        bottomPanel.setAlpha(0f);
        playButton.setAlpha(0f);
        danmaku.setAlpha(0f);
        dim.setAlpha(0f);
        final int startTop = sourceTop;
        final int startHeight = sourceHeight;
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(460L);
        animator.setInterpolator(new DecelerateInterpolator(1.6f));
        animator.addUpdateListener(animation -> {
            float t = animation.getAnimatedFraction();
            FrameLayout.LayoutParams value =
                (FrameLayout.LayoutParams) videoStage.getLayoutParams();
            value.topMargin = Math.round(startTop + (finalTop - startTop) * t);
            value.height = Math.round(startHeight + (finalHeight - startHeight) * t);
            videoStage.setLayoutParams(value);
            contentHost.setAlpha(t);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                openingTransition = false;
                openingAnimator = null;
                if (closing) return;
                layoutStage();
                contentHost.setAlpha(1f);
                bringChildToFront(contentHost);
                bringChildToFront(bottomPanel);
                bringChildToFront(seekBubble);
                topBar.setAlpha(1f);
                danmaku.setAlpha(1f);
                dim.setAlpha(1f);
                showControls();
                updatePlayState(engine.isPlaying());
            }
        });
        openingAnimator = animator;
        animator.start();
    }

    void start() {
        started = true;
    }

    private void loadQuality(int qn) {
        boolean progressive = preferProgressive;
        preferProgressive = false;
        if (!progressive) dashFallbackTried = false;
        dashSource = false;
        qualityQn = qn <= 0 ? 80 : qn;
        quality.setText(qualityLabel(qualityQn));
        loadToken += 1;
        final int token = loadToken;
        final boolean liveRoom = item.roomId > 0;
        connecting = true;
        showLoading("正在连接…");
        pool.execute(() -> {
            JSONObject result;
            if (liveRoom) {
                result = extras.liveRoom(item.roomId);
            } else if (item.epId > 0) {
                result = progressive
                    ? extras.playPgcProgressive(item.epId, item.bvid, item.cid, qn)
                    : extras.playPgc(item.epId, item.bvid, item.cid, qn);
            } else {
                result = progressive
                    ? api.playProgressiveQuality(item.bvid, item.cid, qn)
                    : api.playQuality(item.bvid, item.cid, qn);
            }
            final JSONObject value = result;
            main.post(() -> {
                if (destroyed || token != loadToken) return;
                if (value == null || !value.optBoolean("ok", false)) {
                    int next = nextQualityBelow(qualityQn);
                    if (!liveRoom && next > 0) {
                        loadQuality(next);
                    } else {
                        connecting = false;
                        showError(liveRoom ? "无法获取直播地址\n轻点重试"
                            : "无法获取播放地址\n轻点重试");
                    }
                    return;
                }
                String url = value.optString("url", value.optString("remote", ""));
                String backup = value.optString("backup", value.optString("backupRemote", ""));
                String audio = value.optString("audio", "");
                String audioBackup = value.optString("audioBackup", "");
                String label = value.optString("qualityLabel", "");
                dashSource = "dash".equals(value.optString("format", ""));
                if (!liveRoom && !label.isEmpty()) quality.setText(label);
                if (!liveRoom) {
                    int actualQn = value.optInt("quality", 0);
                    if (actualQn > 0) {
                        qualityQn = actualQn;
                        NativeTheme.setEffectiveQuality(actualQn);
                    }
                }
                JSONArray availableQn = value.optJSONArray("availableQn");
                if (availableQn != null && availableQn.length() > 0) {
                    availableQualities.clear();
                    for (int i = 0; i < availableQn.length(); i += 1) {
                        int valueQn = availableQn.optInt(i, 0);
                        if (valueQn > 0 && !availableQualities.contains(valueQn)) {
                            availableQualities.add(valueQn);
                        }
                    }
                    refreshQualityToolbar();
                }
                if (!value.optString("title", "").isEmpty()) {
                    titleView.setText(value.optString("title"));
                    item.title = value.optString("title");
                }
                if (!value.optString("owner", "").isEmpty()) {
                    ownerText.setText(value.optString("owner"));
                    item.owner = value.optString("owner");
                }
                if (url.isEmpty()) return;
                if (!liveRoom) {
                    long playbackCid = value.optLong("cid", 0);
                    if (playbackCid > 0 && playbackCid != item.cid) {
                        android.util.Log.i("O11A1", "danmaku cid " + item.cid + " -> " + playbackCid
                            + " bvid=" + item.bvid);
                        appendDanmakuLog("播放接口返回 CID=" + playbackCid);
                        item.cid = playbackCid;
                        cidResolveAttempts = 0;
                        missingCidReported = false;
                    }
                    if (item.cid > 0) danmaku.load(item.cid);
                    else ensureDanmakuLoaded();
                }
                long startMs = initialStartMs;
                if (started && engine.player().getDuration() > 0) {
                    startMs = engine.player().getCurrentPosition();
                }
                if (liveRoom) startMs = 0;
                engine.load(url, backup, audio, audioBackup, true, false, loopOn, startMs);
                if (detailView != null) {
                    detailView.setPlaybackState(qualityQn, danmakuOn, loopOn);
                }
            });
        });
    }

    private static int nextQualityBelow(int qn) {
        int[] ladder = {120, 116, 112, 80, 74, 64, 32, 16};
        for (int value : ladder) {
            if (value < qn) return value;
        }
        return 0;
    }

    private static String qualityLabel(int qn) {
        if (qn >= 120) return "4K";
        if (qn >= 116) return "1080P60";
        if (qn >= 112) return "1080P+";
        if (qn >= 80) return "1080P";
        if (qn >= 74) return "720P60";
        if (qn >= 64) return "720P";
        if (qn >= 32) return "480P";
        return "360P";
    }

    private void refreshQualityToolbar() {
        if (qualityOptions == null) return;
        qualityOptions.removeAllViews();
        LinkedHashSet<Integer> unique = new LinkedHashSet<>(availableQualities);
        List<Integer> values = new ArrayList<>();
        for (Integer qn : unique) {
            if (qn != null && qn > 0) values.add(qn);
        }
        int selected = qualityQn;
        if (selected > 0 && !values.contains(selected)) values.add(selected);
        if (values.isEmpty()) {
            for (int qn : BiliApi.qualityLadder(NativeTheme.quality(getContext()))) {
                values.add(qn);
            }
        }
        Collections.sort(values, Collections.reverseOrder());
        for (int qn : values) {
            TextView button = new TextView(getContext());
            button.setText(qualityLabel(qn));
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            button.setTypeface(NativeTheme.titleTypeface());
            button.setGravity(Gravity.CENTER);
            button.setPadding(NativeTheme.dp(getContext(), 8), NativeTheme.dp(getContext(), 5),
                NativeTheme.dp(getContext(), 8), NativeTheme.dp(getContext(), 5));
            boolean active = qn == selected;
            button.setTextColor(active ? Color.WHITE : 0xB3FFFFFF);
            button.setBackground(NativeTheme.rounded(
                active ? 0x38FFFFFF : 0x14FFFFFF, NativeTheme.dp(getContext(), 6)));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            params.leftMargin = NativeTheme.dp(getContext(), 4);
            final int target = qn;
            button.setOnClickListener(v -> {
                hideQualityToolbar();
                if (target != qualityQn) {
                    NativeTheme.setQuality(getContext(), target);
                    loadQuality(target);
                }
            });
            qualityOptions.addView(button, params);
        }
    }

    private void toggleQualityToolbar() {
        if (qualityToolbarVisible) hideQualityToolbar();
        else showQualityToolbar();
    }

    private void showQualityToolbar() {
        if (live || closing || destroyed || qualityToolbar == null) return;
        if (!isFullscreenStage()) return;
        refreshQualityToolbar();
        hideControls();
        qualityToolbarVisible = true;
        qualityToolbar.setVisibility(View.VISIBLE);
        qualityToolbar.setAlpha(0f);
        qualityToolbar.setTranslationY(NativeTheme.dp(getContext(), 10));
        qualityToolbar.bringToFront();
        qualityToolbar.animate().alpha(1f).translationY(0f)
            .setDuration(220).start();
    }

    private void hideQualityToolbar() {
        if (!qualityToolbarVisible || qualityToolbar == null) return;
        qualityToolbarVisible = false;
        qualityToolbar.animate().alpha(0f)
            .translationY(NativeTheme.dp(getContext(), 8))
            .setDuration(180)
            .withEndAction(() -> {
                if (!qualityToolbarVisible) qualityToolbar.setVisibility(View.GONE);
            }).start();
    }

    private boolean isFullscreenStage() {
        // The Android player page itself is full screen; the video stage may be
        // the top half. The gesture is only meaningful while a quality choice
        // exists, so allow it for every VOD page.
        return !live && getWidth() > 0 && getHeight() > 0;
    }

    void showQualityToolbarGesture() {
        showQualityToolbar();
    }

    private float averagePointerY(MotionEvent event) {
        int count = Math.max(1, event.getPointerCount());
        float total = 0f;
        for (int i = 0; i < count; i += 1) total += event.getY(i);
        return total / count;
    }

    private void cycleQuality() {
        if (live) return;
        List<Integer> values = new ArrayList<>();
        int ceiling = NativeTheme.quality(getContext());
        for (Integer qn : availableQualities) {
            if (qn != null && qn > 0 && (qn <= ceiling || qn == qualityQn)
                && !values.contains(qn)) {
                values.add(qn);
            }
        }
        if (values.isEmpty()) {
            for (int qn : BiliApi.qualityLadder(ceiling)) values.add(qn);
        }
        Collections.sort(values, Collections.reverseOrder());
        int next = -1;
        for (int i = 0; i < values.size(); i += 1) {
            if (values.get(i) == qualityQn) {
                next = i + 1 < values.size() ? values.get(i + 1) : values.get(0);
                break;
            }
        }
        if (next < 0 && !values.isEmpty()) next = values.get(0);
        if (next > 0 && next != qualityQn) loadQuality(next);
    }

    private void cycleSpeed() {
        speedIndex = (speedIndex + 1) % speeds.length;
        playbackSpeed = speeds[speedIndex];
        engine.setSpeed(playbackSpeed);
        speed.setText(playbackSpeed == 1f ? "1.0x" : playbackSpeed + "x");
        if (loadingVisible) showLoading(speedIndex > 0 ? "正在加载 · " + speedLabel()
            : "正在加载…");
    }

    private String speedLabel() {
        return playbackSpeed == 1f ? "1.0x" : playbackSpeed + "x";
    }

    private void togglePlay() {
        if (engine.isPlaying()) engine.pause();
        else engine.play();
        updatePlayState(engine.isPlaying());
    }

    private void updatePlayState(boolean playing) {
        playButton.setAlpha(playing ? 0f : 1f);
        playButton.setClickable(!playing);
        playButton.setImageResource(R.drawable.ic_play_filled);
        if (playing != lastPlaybackPlaying) {
            lastPlaybackPlaying = playing;
            if (playing) {
                if (controlsVisible && !scrubbing) {
                    main.removeCallbacks(hideControlsRunnable);
                    main.postDelayed(hideControlsRunnable, 4200);
                }
            } else {
                main.removeCallbacks(hideControlsRunnable);
                if (!controlsVisible && !pulling) showControls();
            }
        }
    }

    private void updateLoadingState() {
        if (errorMode) return;
        if (scrubbing) {
            hideLoading();
            return;
        }
        int state = engine.player().getPlaybackState();
        boolean buffering = state == Player.STATE_BUFFERING;
        if (connecting) {
            showLoading("正在连接…");
        } else if (buffering) {
            showLoading(playbackSpeed != 1f ? "正在加载 · " + speedLabel() : "正在加载…");
        } else if (state == Player.STATE_READY) {
            hideLoading();
        }
    }

    private void showLoading(String text) {
        errorMode = false;
        loadingSpinner.setVisibility(View.VISIBLE);
        loadingError.setVisibility(View.GONE);
        loadingText.setMaxLines(1);
        loadingText.setTextColor(NativeTheme.foreground(getContext()));
        loadingText.setText(text);
        loadingPill.setClickable(false);
        loadingPill.setOnClickListener(null);
        if (!loadingVisible) {
            loadingPill.animate().cancel();
            loadingPill.setAlpha(1f);
            loadingPill.setVisibility(View.VISIBLE);
            loadingPill.animate().alpha(1f).setDuration(140).start();
            loadingVisible = true;
        }
    }

    private void beginDanmakuLog() {
        if (!SHOW_DANMAKU_LOG) {
            danmakuLogHidden = true;
            danmakuLogPanel.setVisibility(View.GONE);
            return;
        }
        danmakuLogHidden = false;
        danmakuLogStartedAt = System.currentTimeMillis();
        danmakuLogLines.clear();
        danmakuLogText.setText("");
        danmakuLogPanel.setVisibility(View.VISIBLE);
        danmakuLogPanel.bringToFront();
        appendDanmakuLog("打开视频，准备加载弹幕");
    }

    private void appendDanmakuLog(String message) {
        if (!SHOW_DANMAKU_LOG || danmakuLogHidden
            || message == null || message.isEmpty()) return;
        long elapsed = Math.max(0, System.currentTimeMillis() - danmakuLogStartedAt);
        String line = String.format(Locale.CHINA, "%5.1fs  %s",
            elapsed / 1000f, message);
        if (!danmakuLogLines.isEmpty()
            && danmakuLogLines.get(danmakuLogLines.size() - 1).equals(line)) return;
        danmakuLogLines.add(line);
        while (danmakuLogLines.size() > 8) danmakuLogLines.remove(0);
        StringBuilder text = new StringBuilder();
        for (String value : danmakuLogLines) {
            if (text.length() > 0) text.append('\n');
            text.append(value);
        }
        danmakuLogText.setText(text.toString());
        danmakuLogPanel.setVisibility(View.VISIBLE);
        danmakuLogPanel.bringToFront();
    }

    private void retryDanmaku() {
        if (live || !danmakuOn || destroyed) return;
        appendDanmakuLog("手动重试弹幕加载");
        cidResolveAttempts = 0;
        cidResolveScheduled = false;
        missingCidReported = false;
        danmakuErrorCid = 0;
        danmakuError.setVisibility(View.GONE);
        if (item.cid > 0) {
            danmaku.retry();
        } else {
            resolveDanmakuCid();
        }
    }

    /**
     * Danmaku needs a CID, but feed items often only learn it from the play
     * response. Wait briefly, then resolve it through the pagelist endpoint
     * instead of declaring the video broken the moment the player opens.
     */
    private void ensureDanmakuLoaded() {
        if (live || !danmakuOn || destroyed) return;
        if (item.cid > 0) {
            appendDanmakuLog("使用 CID=" + item.cid + " 加载弹幕");
            cidResolveScheduled = false;
            cidResolveAttempts = 0;
            missingCidReported = false;
            danmaku.load(item.cid);
            return;
        }
        if (cidResolveScheduled || cidResolveInFlight) return;
        cidResolveScheduled = true;
        appendDanmakuLog("播放器暂无 CID，0.9 秒后解析");
        main.postDelayed(() -> {
            cidResolveScheduled = false;
            if (destroyed || live || !danmakuOn) return;
            if (item.cid > 0) {
                danmaku.load(item.cid);
                return;
            }
            appendDanmakuLog("开始解析视频 CID");
            resolveDanmakuCid();
        }, 900L);
    }

    private void resolveDanmakuCid() {
        if (destroyed || live || !danmakuOn || cidResolveInFlight) return;
        if (item.cid > 0) {
            danmaku.load(item.cid);
            return;
        }
        final String bvid = item.bvid == null ? "" : item.bvid;
        if (bvid.isEmpty()) {
            // Episodes and some related cards only get their CID from the play
            // response. Give that request time to land before reporting a
            // metadata failure.
            appendDanmakuLog("缺少 BV 号，等待播放接口返回 CID");
            if (cidResolveAttempts < 3) {
                cidResolveAttempts += 1;
                main.postDelayed(this::resolveDanmakuCid, 1500L);
            } else {
                reportMissingDanmakuCid();
            }
            return;
        }
        cidResolveInFlight = true;
        appendDanmakuLog("第 " + (cidResolveAttempts + 1)
            + " 次通过分 P 接口解析 CID…");
        pool.execute(() -> {
            long cid = api.resolveCid(bvid);
            main.post(() -> {
                cidResolveInFlight = false;
                if (destroyed || live || !danmakuOn) return;
                if (item.cid > 0) {
                    danmaku.load(item.cid);
                    return;
                }
                if (cid > 0) {
                    appendDanmakuLog("解析到 CID=" + cid);
                    item.cid = cid;
                    cidResolveAttempts = 0;
                    missingCidReported = false;
                    danmaku.load(cid);
                } else if (cidResolveAttempts < 2) {
                    appendDanmakuLog("CID 解析失败，1.2 秒后重试");
                    cidResolveAttempts += 1;
                    main.postDelayed(this::resolveDanmakuCid, 1200L);
                } else {
                    appendDanmakuLog("CID 多次解析失败，准备提示");
                    reportMissingDanmakuCid();
                }
            });
        });
    }

    private void reportMissingDanmakuCid() {
        if (missingCidReported) return;
        missingCidReported = true;
        String message = "弹幕未能加载：暂时无法解析视频 CID\n请检查网络后重试";
        appendDanmakuLog("错误：暂时无法解析视频 CID");
        danmakuError.setText(message);
        danmakuError.setVisibility(View.VISIBLE);
        danmakuError.bringToFront();
        showDanmakuErrorDialog(message);
    }

    private void showDanmakuErrorDialog(String message) {
        if (live || !danmakuOn || getContext() == null) return;
        long now = System.currentTimeMillis();
        if (item.cid == danmakuErrorCid && now - danmakuErrorAt < 8000L) return;
        if (danmakuDialog != null && danmakuDialog.isShowing()) return;
        danmakuErrorCid = item.cid;
        danmakuErrorAt = now;
        try {
            danmakuDialog = new android.app.AlertDialog.Builder(getContext())
                .setTitle("弹幕加载失败")
                .setMessage(message)
                .setPositiveButton("重试", (dialog, which) -> retryDanmaku())
                .setNegativeButton("关闭", null)
                .create();
            danmakuDialog.setOnDismissListener(dialog -> danmakuDialog = null);
            danmakuDialog.show();
        } catch (Throwable ignored) {
            danmakuDialog = null;
        }
    }

    private void showError(String message) {
        connecting = false;
        errorMode = true;
        loadingVisible = true;
        loadingPill.animate().cancel();
        loadingPill.setAlpha(1f);
        loadingPill.setVisibility(View.VISIBLE);
        loadingSpinner.setVisibility(View.GONE);
        loadingError.setVisibility(View.VISIBLE);
        loadingText.setMaxLines(3);
        loadingText.setTextColor(NativeTheme.foreground(getContext()));
        loadingText.setText(message);
        loadingPill.setClickable(true);
        loadingPill.setContentDescription(message);
        loadingPill.setOnClickListener(v -> retryPlayback());
    }

    private void retryPlayback() {
        if (destroyed) return;
        hideLoading();
        loadQuality(qualityQn);
    }

    private void hideLoading() {
        errorMode = false;
        loadingSpinner.setVisibility(View.VISIBLE);
        loadingError.setVisibility(View.GONE);
        loadingText.setMaxLines(1);
        loadingPill.setClickable(false);
        loadingPill.setOnClickListener(null);
        if (!loadingVisible) return;
        loadingVisible = false;
        loadingPill.animate().alpha(0f).setDuration(160).withEndAction(() -> {
            if (!loadingVisible) loadingPill.setVisibility(View.GONE);
        }).start();
    }

    private void showControls() {
        if (closing || destroyed) return;
        controlsVisible = true;
        topBar.animate().cancel();
        bottomPanel.animate().cancel();
        topBar.setVisibility(View.VISIBLE);
        bottomPanel.setVisibility(View.VISIBLE);
        topBar.setAlpha(1f);
        bottomPanel.setAlpha(1f);
        bottomPanel.setTranslationY(0f);
        main.removeCallbacks(hideControlsRunnable);
        if (engine.isPlaying() && !scrubbing) {
            main.postDelayed(hideControlsRunnable, 4200);
        }
    }

    private void hideControls() {
        if (!controlsVisible || scrubbing) return;
        controlsVisible = false;
        bottomPanel.animate().alpha(0f)
            .translationY(NativeTheme.dp(getContext(), 28))
            .setDuration(220).withEndAction(() -> {
                if (!controlsVisible) bottomPanel.setVisibility(View.GONE);
            }).start();
        if (engine.isPlaying()) {
            topBar.animate().alpha(0f).setDuration(180).withEndAction(() -> {
                if (!controlsVisible && engine.isPlaying()) topBar.setVisibility(View.GONE);
            }).start();
        }
        main.removeCallbacks(hideControlsRunnable);
    }

    private boolean onVideoTouch(View view, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                touchStartX = event.getX();
                touchStartY = event.getY();
                edgeStartX = event.getX();
                touchStartAt = System.currentTimeMillis();
                dragging = false;
                pulling = false;
                edgeClosing = false;
                immersiveEdgeClose = false;
                twoFingerTracking = false;
                animate().cancel();
                setTranslationX(0);
                setAlpha(1f);
                longPressed = false;
                pullProgress = 0;
                singleTapPending = false;
                main.removeCallbacks(singleTapRunnable);
                main.postDelayed(longPressRunnable, 350);
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (event.getPointerCount() >= 2 && isFullscreenStage()) {
                    main.removeCallbacks(longPressRunnable);
                    longPressed = false;
                    dragging = false;
                    pulling = false;
                    edgeClosing = false;
                    if (immersiveEdgeClose) {
                        immersiveEdgeClose = false;
                        cancelImmersiveEdgeClose();
                    }
                    twoFingerTracking = true;
                    twoFingerStartY = averagePointerY(event);
                }
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                if (event.getPointerCount() <= 2) twoFingerTracking = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (twoFingerTracking) {
                    if (twoFingerStartY - averagePointerY(event)
                        > NativeTheme.dp(getContext(), 48)) {
                        twoFingerTracking = false;
                        toggleQualityToolbar();
                    }
                    return true;
                }
                float moveDx = event.getX() - touchStartX;
                float moveDy = event.getY() - touchStartY;
                float slop = NativeTheme.dp(getContext(), 12);
                if (!dragging && !pulling && !edgeClosing
                    && Math.abs(moveDx) > slop
                    && Math.abs(moveDx) > Math.abs(moveDy) * 1.3f) {
                    int screenWidth = Math.max(1, getWidth());
                    boolean fromLeft = edgeStartX < screenWidth / 6f;
                    boolean fromRight = edgeStartX > screenWidth * 5f / 6f;
                    boolean inwardRight = fromLeft && moveDx > 0;
                    boolean inwardLeft = fromRight && moveDx < 0;
                    if (inwardRight || inwardLeft) {
                        main.removeCallbacks(longPressRunnable);
                        longPressed = false;
                        edgeClosing = true;
                        if (handedOff) {
                            immersiveEdgeClose = true;
                            FrameLayout.LayoutParams params =
                                (FrameLayout.LayoutParams) videoStage.getLayoutParams();
                            edgeCloseStartTop = params.topMargin;
                            edgeCloseStartHeight = params.height;
                            bringChildToFront(videoStage);
                        }
                    }
                }
                if (edgeClosing) {
                    if (immersiveEdgeClose) {
                        float p = Math.min(1f, Math.abs(moveDx)
                            / Math.max(1f, getWidth() * 0.42f));
                        applyImmersiveEdgeProgress(p);
                    } else {
                        setTranslationX(moveDx);
                        setAlpha(Math.max(0.55f, 1f - Math.abs(moveDx)
                            / (Math.max(1, getWidth()) * 1.4f)));
                    }
                    return true;
                }
                if (!dragging && !pulling && Math.abs(moveDx) > slop
                    && Math.abs(moveDx) > Math.abs(moveDy) * 1.3f) {
                    main.removeCallbacks(longPressRunnable);
                    longPressed = false;
                    if (!live && durationMs > 0) {
                        dragging = true;
                        beginScrub();
                    }
                } else if (!dragging && !pulling && !live
                    && moveDy > slop * 1.6f && Math.abs(moveDy) > Math.abs(moveDx) * 1.2f) {
                    main.removeCallbacks(longPressRunnable);
                    longPressed = false;
                    pulling = true;
                }
                if (dragging) {
                    updateScrub(moveDx);
                    return true;
                }
                if (pulling) {
                    float max = Math.max(NativeTheme.dp(getContext(), 120), getHeight() * 0.52f);
                    pullProgress = Math.min(1f, Math.max(0f, moveDy / max));
                    float offset = moveDy * 0.55f;
                    videoStage.setTranslationY(offset);
                    contentHost.setTranslationY(offset);
                    bottomPanel.setTranslationY(offset);
                    alphaForPull(pullProgress);
                    return true;
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                twoFingerTracking = false;
                main.removeCallbacks(longPressRunnable);
                if (edgeClosing) {
                    float dx = event.getX() - touchStartX;
                    long elapsed = Math.max(1, System.currentTimeMillis() - touchStartAt);
                    float velocity = Math.abs(dx) / (elapsed / 1000f);
                    edgeClosing = false;
                    boolean closeNow = Math.abs(dx) > getWidth() * 0.22f
                        || velocity > 380f;
                    if (immersiveEdgeClose) {
                        immersiveEdgeClose = false;
                        if (closeNow) {
                            close();
                        } else {
                            cancelImmersiveEdgeClose();
                        }
                    } else if (closeNow) {
                        close();
                    } else {
                        animate().translationX(0).alpha(1f)
                            .setDuration(220).start();
                    }
                    return true;
                }
                if (longPressed) {
                    longPressed = false;
                    engine.setSpeed(playbackSpeed);
                    return true;
                }
                if (dragging) {
                    float dx = event.getX() - touchStartX;
                    finishScrub(dx);
                    dragging = false;
                    return true;
                }
                if (pulling) {
                    float dy = event.getY() - touchStartY;
                    long elapsed = Math.max(1, System.currentTimeMillis() - touchStartAt);
                    float velocity = Math.max(0, dy) / (elapsed / 1000f);
                    pulling = false;
                    if (pullProgress > 0.28f || velocity > 800f) {
                        close();
                    } else {
                        resetPull();
                    }
                    return true;
                }
                long elapsed = System.currentTimeMillis() - touchStartAt;
                float movedX = Math.abs(event.getX() - touchStartX);
                float movedY = Math.abs(event.getY() - touchStartY);
                if (elapsed < 260 && movedX < NativeTheme.dp(getContext(), 18)
                    && movedY < NativeTheme.dp(getContext(), 18)) {
                    long now = System.currentTimeMillis();
                    if (now - lastTapAt < 280) {
                        lastTapAt = 0;
                        main.removeCallbacks(singleTapRunnable);
                        singleTapPending = false;
                        togglePlay();
                    } else {
                        lastTapAt = now;
                        singleTapPending = true;
                        main.postDelayed(singleTapRunnable, 280);
                    }
                }
                return true;
            default:
                return false;
        }
    }

    private void alphaForPull(float progress) {
        float alpha = Math.max(0.25f, 1f - progress * 0.9f);
        topBar.setAlpha(alpha);
        bottomPanel.setAlpha(alpha);
        playButton.setAlpha(alpha * (engine.isPlaying() ? 0f : 1f));
    }

    private void resetPull() {
        videoStage.animate().translationY(0f).setDuration(220)
            .setInterpolator(new DecelerateInterpolator()).start();
        contentHost.animate().translationY(0f).setDuration(220)
            .setInterpolator(new DecelerateInterpolator()).start();
        bottomPanel.animate().translationY(0f).setDuration(220).start();
        topBar.animate().alpha(1f).setDuration(200).start();
        bottomPanel.animate().alpha(controlsVisible ? 1f : 0f).setDuration(200).start();
        playButton.setAlpha(engine.isPlaying() ? 0f : 1f);
        pullProgress = 0;
    }

    private void beginScrub() {
        scrubbing = true;
        wasPlayingBeforeScrub = engine.isWantPlay();
        engine.pause();
        danmaku.setPlaying(false, engine.player().getCurrentPosition());
        showControls();
        durationMs = Math.max(durationMs, engine.player().getDuration());
        scrubStartRatio = durationMs > 0
            ? Math.max(0, Math.min(1, engine.player().getCurrentPosition()
                / (float) durationMs)) : 0;
        scrubRatio = scrubStartRatio;
        lastLiveSeekAt = 0;
        seekBubble.setVisibility(View.VISIBLE);
    }

    private void updateScrub(float dx) {
        if (durationMs <= 0) return;
        int width = Math.max(1, videoStage.getWidth());
        double secondsPerWidth = Math.max(20, Math.min(durationMs / 1000.0 * 0.25, 120));
        double seconds = (dx / (double) width) * secondsPerWidth;
        scrubRatio = (float) Math.max(0, Math.min(1,
            scrubStartRatio + seconds / (durationMs / 1000.0)));
        long value = (long) (durationMs * scrubRatio);
        wheel.setProgress(value, durationMs);
        grid.setProgress(value, durationMs);
        seekBubble.setText(formatBubble(value));
        long now = System.currentTimeMillis();
        if (now - lastLiveSeekAt >= 100) {
            lastLiveSeekAt = now;
            engine.seekTo(value);
        }
    }

    private void finishScrub(float dx) {
        if (durationMs > 0) {
            int width = Math.max(1, videoStage.getWidth());
            double secondsPerWidth = Math.max(20, Math.min(durationMs / 1000.0 * 0.25, 120));
            double seconds = (dx / (double) width) * secondsPerWidth;
            scrubRatio = (float) Math.max(0, Math.min(1,
                scrubStartRatio + seconds / (durationMs / 1000.0)));
            long value = (long) (durationMs * scrubRatio);
            engine.seekTo(value);
            danmaku.seekTo(value);
            wheel.setProgress(value, durationMs);
            grid.setProgress(value, durationMs);
        }
        scrubbing = false;
        seekBubble.setVisibility(View.GONE);
        if (wasPlayingBeforeScrub) engine.play();
        else engine.pause();
        showControls();
    }

    private void onWheelScrub(double ratio, boolean finished) {
        if (durationMs <= 0) return;
        if (!finished) {
            if (!scrubbing) {
                scrubbing = true;
                wasPlayingBeforeScrub = engine.isWantPlay();
                engine.pause();
                danmaku.setPlaying(false, engine.player().getCurrentPosition());
                seekBubble.setVisibility(View.VISIBLE);
                showControls();
            }
            long value = (long) (durationMs * ratio);
            wheel.setProgress(value, durationMs);
            grid.setProgress(value, durationMs);
            seekBubble.setText(formatBubble(value));
            return;
        }
        // A wheel tap can finish without a drag; use the current intent then.
        if (!scrubbing) wasPlayingBeforeScrub = engine.isWantPlay();
        engine.seekTo((long) (durationMs * ratio));
        danmaku.seekTo((long) (durationMs * ratio));
        scrubbing = false;
        seekBubble.setVisibility(View.GONE);
        if (wasPlayingBeforeScrub) engine.play();
        else engine.pause();
    }

    private static String formatBubble(long ms) {
        long total = Math.max(0, ms) / 1000;
        int minutes = (int) (total / 60);
        int seconds = (int) (total % 60);
        int millis = (int) (Math.max(0, ms) % 1000);
        return String.format(java.util.Locale.CHINA, "%02d:%02d.%03d",
            minutes, seconds, millis);
    }

    private void contentScrolled(int delta, int position) {
        contentScrollPosition = position;
        if (Math.abs(delta) < 8) return;
        long now = System.currentTimeMillis();
        if ((delta > 0) != (dockAccumulator > 0)) {
            dockAccumulator = 0;
        }
        dockAccumulator += delta;
        if (delta > 0 && !dockHidden && position > NativeTheme.dp(getContext(), 24)
            && dockAccumulator > NativeTheme.dp(getContext(), 44)
            && now - dockLastChange > 240) {
            dockAccumulator = 0;
            dockLastChange = now;
            setDockHidden(true, true);
        } else if (delta < 0 && dockHidden
            && dockAccumulator < -NativeTheme.dp(getContext(), 16)
            && now - dockLastChange > 180) {
            dockAccumulator = 0;
            dockLastChange = now;
            setDockHidden(false, true);
        }
    }

    private void setDockHidden(boolean hidden, boolean animate) {
        if (dockHidden == hidden) return;
        dockHidden = hidden;
        dockAccumulator = 0;
        tabDock.setEnabled(!hidden);
        float distance = tabDock.getHeight() + NativeTheme.dp(getContext(), 28);
        if (animate) {
            tabDock.animate().cancel();
            tabDock.animate()
                .translationY(hidden ? distance : 0)
                .setDuration(500)
                .setInterpolator(new DecelerateInterpolator())
                .start();
        } else {
            tabDock.animate().cancel();
            tabDock.setTranslationY(hidden ? distance : 0);
        }
    }

    private void selectTab(int index) {
        if (index < 0 || index > 2) return;
        if (index != TAB_COMMENTS && System.currentTimeMillis() < tabLockUntil) {
            return;
        }
        contentScrollPosition = 0;
        if (dockHidden) setDockHidden(false, false);
        selectedTab = index;
        if (detailView != null) detailView.setVisibility(index == TAB_DETAIL
            ? View.VISIBLE : View.GONE);
        if (commentsView != null) commentsView.setVisibility(index == TAB_COMMENTS
            ? View.VISIBLE : View.GONE);
        if (relatedView != null) relatedView.setVisibility(index == TAB_RELATED
            ? View.VISIBLE : View.GONE);
        if (index == TAB_DETAIL) ensureDetail();
        if (index == TAB_COMMENTS) ensureComments();
        if (index == TAB_RELATED) ensureRelated();
        updateTabStyles();
        if (detailView != null) detailView.setPlaybackState(qualityQn, danmakuOn, loopOn);
    }

    private void selectAdjacentTab(int step) {
        int next = selectedTab + step;
        if (next < 0 || next > 2) return;
        selectTab(next);
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
    }

    private void updateTabStyles() {
        boolean dark = NativeTheme.isDark(getContext());
        for (int i = 0; i < 3; i++) {
            boolean on = i == selectedTab;
            int soft = TAB_SOFT[i];
            int deep = TAB_DEEP[i];
            int base = dark ? soft : deep;
            int fg = on ? base : (base & 0x00FFFFFF) | 0xCC000000;
            tabButtons[i].setTextColor(fg);
            tabButtons[i].setTypeface(NativeTheme.titleTypeface());
            tabButtons[i].setCompoundDrawableTintList(ColorStateList.valueOf(fg));
            int activeBackground = dark
                ? (deep & 0x00FFFFFF) | 0x57000000
                : soft;
            tabButtons[i].setBackground(on ? NativeTheme.rounded(
                activeBackground, NativeTheme.dp(getContext(), 18)) : null);
        }
    }

    private PlayerDetailView ensureDetail() {
        if (detailView != null) return detailView;
        detailView = new PlayerDetailView(getContext(), api, extras, item);
        detailView.setListener(new PlayerDetailView.Listener() {
            @Override public void onOpenProfile(long mid) {
                openProfile(mid);
            }

            @Override public void onOpenVideo(VideoItem value) {
                openRelated(value);
            }

            @Override public void onQuality(int qn) {
                loadQuality(qn);
            }

            @Override public void onDanmaku(boolean on) {
                danmakuOn = on;
                danmaku.setDanmakuEnabled(on);
                dmToggle.setTextColor(on ? 0xFFFFFFFF : 0x66FFFFFF);
            }

            @Override public void onLoop(boolean on) {
                loopOn = on;
                engine.player().setRepeatMode(on
                    ? Player.REPEAT_MODE_ONE : Player.REPEAT_MODE_OFF);
            }
        });
        detailView.setOnSwipeListener(this::selectAdjacentTab);
        detailView.setOnContentScrollListener(this::contentScrolled);
        detailView.setPlaybackState(qualityQn, danmakuOn, loopOn);
        contentHost.addView(detailView, 0, new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        detailView.setVisibility(selectedTab == TAB_DETAIL ? View.VISIBLE : View.GONE);
        return detailView;
    }

    private CommentsPanelView ensureComments() {
        if (commentsView != null) return commentsView;
        commentsView = new CommentsPanelView(getContext(), api, extras, item.aid);
        commentsView.setOnSwipeListener(direction -> selectAdjacentTab(direction));
        commentsView.setOnContentScrollListener(this::contentScrolled);
        contentHost.addView(commentsView, 0, new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        commentsView.setVisibility(selectedTab == TAB_COMMENTS ? View.VISIBLE : View.GONE);
        return commentsView;
    }

    private RelatedView ensureRelated() {
        if (relatedView != null) return relatedView;
        relatedView = new RelatedView(getContext(), extras, item.bvid);
        relatedView.setListener(this::openRelated);
        relatedView.setOnSwipeListener(this::selectAdjacentTab);
        relatedView.setOnContentScrollListener(this::contentScrolled);
        contentHost.addView(relatedView, 0, new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        relatedView.setVisibility(selectedTab == TAB_RELATED ? View.VISIBLE : View.GONE);
        return relatedView;
    }

    private void openRelated(VideoItem value) {
        if (value == null) return;
        if (onOpenVideo != null) onOpenVideo.accept(value);
        else close();
    }

    private void openProfile(long mid) {
        if (mid <= 0) return;
        pauseForProfile();
        if (onProfile != null) onProfile.accept(mid);
    }

    void pauseForProfile() {
        if (profilePaused) return;
        profilePaused = true;
        profileWasPlaying = engine.isPlaying();
        if (profileWasPlaying) engine.pause();
    }

    void resumeAfterProfile() {
        if (!profilePaused) return;
        profilePaused = false;
        if (profileWasPlaying) engine.play();
    }

    private void toggleFollow() {
        final long mid = item.mid;
        if (mid <= 0) return;
        followButton.setEnabled(false);
        final boolean next = !following;
        pool.execute(() -> {
            JSONObject value = extras.follow(mid, next);
            main.post(() -> {
                if (destroyed) return;
                followButton.setEnabled(true);
                boolean ok = value != null && value.optBoolean("ok", false);
                if (ok) {
                    FollowStore.set(mid, next);
                    setFollowButton(next);
                } else {
                    setFollowButton(following);
                    android.widget.Toast.makeText(getContext(),
                        value == null ? "关注失败" : value.optString("error", "关注失败"),
                        android.widget.Toast.LENGTH_SHORT).show();
                }
            });
        });
    }

    private void refreshFollow() {
        final long mid = item.mid;
        if (mid <= 0) return;
        final int token = FollowStore.beginRefresh(mid);
        Boolean cached = FollowStore.cached(mid);
        if (cached != null) setFollowButton(cached);
        pool.execute(() -> {
            JSONObject value = extras.relation(mid);
            main.post(() -> {
                if (destroyed) return;
                if (value != null && value.optBoolean("ok", false)) {
                    boolean followed = value.optBoolean("followed", false);
                    FollowStore.applyRemote(mid, followed, token);
                    setFollowButton(followed);
                }
            });
        });
    }

    private void setFollowButton(boolean value) {
        following = value;
        followButton.setText(value ? "已关注" : "关注");
        followButton.setTextColor(value ? 0xFFB9DBFF : Color.WHITE);
        followButton.setBackground(NativeTheme.rounded(
            value ? 0x332F7CF6 : 0x33FFFFFF, NativeTheme.dp(getContext(), 15)));
    }

    @Override public void onFollowChanged(long mid, boolean followed) {
        if (mid == item.mid) main.post(() -> setFollowButton(followed));
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (closing || destroyed) return false;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            float y = event.getY();
            if (y < statusInset || y > videoBottomPx) return false;
            if (controlsVisible) {
                if (y >= panelTopPx) return false;
                if (y <= topBarBottomPx) return false;
                if (playButton.getVisibility() == View.VISIBLE
                    && playButton.getAlpha() > 0.4f) {
                    int[] location = new int[2];
                    playButton.getLocationInWindow(location);
                    float px = location[0] + playButton.getWidth() / 2f;
                    float py = location[1] + playButton.getHeight() / 2f;
                    if (Math.abs(event.getRawX() - px) < playButton.getWidth() / 2f
                        && Math.abs(event.getRawY() - py) < playButton.getHeight() / 2f) {
                        return false;
                    }
                }
            }
            videoGestureTracked = true;
            return true;
        }
        return false;
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!videoGestureTracked) return super.onTouchEvent(event);
        boolean handled = onVideoTouch(this, event);
        if (event.getActionMasked() == MotionEvent.ACTION_UP
            || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
            videoGestureTracked = false;
        }
        return handled;
    }

    void setPipMode(boolean pip) {
        if (pip) {
            FrameLayout.LayoutParams stageParams =
                (FrameLayout.LayoutParams) videoStage.getLayoutParams();
            stageParams.topMargin = 0;
            stageParams.height = LayoutParams.MATCH_PARENT;
            videoStage.setLayoutParams(stageParams);
            FrameLayout.LayoutParams contentParams =
                (FrameLayout.LayoutParams) contentHost.getLayoutParams();
            contentParams.topMargin = 0;
            contentParams.height = 0;
            contentHost.setLayoutParams(contentParams);
            contentHost.setVisibility(View.GONE);
            topBar.setVisibility(View.GONE);
            bottomPanel.setVisibility(View.GONE);
            seekBubble.setVisibility(View.GONE);
            playButton.setVisibility(View.GONE);
            poster.setVisibility(View.GONE);
            danmaku.setVisibility(View.GONE);
            liveChat.setVisibility(View.GONE);
            dim.setVisibility(View.GONE);
            setBackgroundColor(Color.BLACK);
        } else {
            layoutStage();
            contentHost.setVisibility(View.VISIBLE);
            topBar.setVisibility(View.VISIBLE);
            bottomPanel.setVisibility(controlsVisible ? View.VISIBLE : View.GONE);
            playButton.setVisibility(View.VISIBLE);
            dim.setVisibility(View.VISIBLE);
            danmaku.setVisibility(danmakuOn ? View.VISIBLE : View.GONE);
            liveChat.setVisibility(live ? View.VISIBLE : View.GONE);
            setBackgroundColor(NativeTheme.surface(getContext()));
        }
    }

    boolean isPlaying() {
        return engine.isPlaying();
    }

    void close() {
        if (closing) return;
        closing = true;
        saveProgress();
        stopLiveChat();
        if (handedOff) {
            animateReturnToFeed();
            return;
        }
        engine.stop();
        onClose.run();
    }

    String immersiveBvid() {
        return item.bvid;
    }

    ImmersiveFeedView.Handoff takeImmersiveHandback() {
        if (!handedOff || !returningToFeed) return null;
        ImmersiveFeedView.Handoff handoff = new ImmersiveFeedView.Handoff();
        handoff.engine = engine;
        handoff.bvid = item.bvid;
        handoff.cid = item.cid;
        handoff.positionMs = Math.max(0, engine.player().getCurrentPosition());
        handoff.durationMs = Math.max(0, engine.player().getDuration());
        handoff.quality = qualityQn;
        handoff.qualityLabel = quality.getText() == null ? "" : quality.getText().toString();
        handedBack = true;
        return handoff;
    }

    private void applyImmersiveEdgeProgress(float p) {
        FrameLayout.LayoutParams params =
            (FrameLayout.LayoutParams) videoStage.getLayoutParams();
        params.topMargin = Math.round(edgeCloseStartTop * (1f - p));
        params.height = Math.round(edgeCloseStartHeight
            + (getHeight() - edgeCloseStartHeight) * p);
        videoStage.setLayoutParams(params);
        contentHost.setAlpha(Math.max(0f, 1f - p * 1.4f));
        topBar.setAlpha(0f);
        bottomPanel.setAlpha(0f);
        playButton.setAlpha(0f);
        loadingPill.setAlpha(0f);
        dim.setAlpha(Math.max(0f, 1f - p * 0.9f));
    }

    private void cancelImmersiveEdgeClose() {
        FrameLayout.LayoutParams params =
            (FrameLayout.LayoutParams) videoStage.getLayoutParams();
        params.topMargin = edgeCloseStartTop;
        params.height = edgeCloseStartHeight;
        videoStage.setLayoutParams(params);
        contentHost.setAlpha(1f);
        topBar.setAlpha(controlsVisible ? 1f : 0f);
        bottomPanel.setAlpha(controlsVisible ? 1f : 0f);
        playButton.setAlpha(engine.isPlaying() ? 0f : 1f);
        loadingPill.setAlpha(1f);
        dim.setAlpha(1f);
    }

    private void animateReturnToFeed() {
        if (destroyed || getHeight() <= 0) {
            onClose.run();
            return;
        }
        returningToFeed = true;
        if (openingAnimator != null) {
            openingAnimator.cancel();
            openingAnimator = null;
        }
        openingTransition = false;
        animate().cancel();
        setTranslationX(0f);
        setAlpha(1f);
        videoStage.setTranslationY(0f);
        contentHost.setTranslationY(0f);
        bottomPanel.setTranslationY(0f);
        FrameLayout.LayoutParams params =
            (FrameLayout.LayoutParams) videoStage.getLayoutParams();
        final int startTop = params.topMargin;
        final int startHeight = params.height;
        final int finalTop = 0;
        final int finalHeight = getHeight();
        bringChildToFront(videoStage);
        contentHost.setAlpha(0f);
        topBar.setAlpha(0f);
        bottomPanel.setAlpha(0f);
        playButton.setAlpha(0f);
        loadingPill.setAlpha(0f);
        danmakuLogPanel.setVisibility(View.GONE);
        dim.setAlpha(0f);
        engine.play();
        ValueAnimator animator = ValueAnimator.ofFloat(0f, 1f);
        animator.setDuration(400L);
        animator.setInterpolator(new DecelerateInterpolator(1.4f));
        animator.addUpdateListener(animation -> {
            float t = animation.getAnimatedFraction();
            FrameLayout.LayoutParams value =
                (FrameLayout.LayoutParams) videoStage.getLayoutParams();
            value.topMargin = Math.round(startTop + (finalTop - startTop) * t);
            value.height = Math.round(startHeight + (finalHeight - startHeight) * t);
            videoStage.setLayoutParams(value);
            contentHost.setAlpha(0f);
        });
        animator.addListener(new AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(Animator animation) {
                contentHost.setAlpha(0f);
                onClose.run();
            }
        });
        animator.start();
    }

    private void saveProgress() {
        if (progressSaved) return;
        progressSaved = true;
        long position = engine.player().getCurrentPosition();
        long duration = engine.player().getDuration();
        if (duration <= 0) duration = durationMs;
        if (position > 0) WatchStore.save(item.bvid, position, duration);
    }

    void destroy() {
        if (destroyed) return;
        destroyed = true;
        saveProgress();
        stopLiveChat();
        FollowStore.removeListener(this);
        if (detailView != null) detailView.destroy();
        if (commentsView != null) commentsView.destroy();
        if (relatedView != null) relatedView.destroy();
        if (danmakuDialog != null) {
            danmakuDialog.dismiss();
            danmakuDialog = null;
        }
        danmaku.destroy();
        if (!handedBack) engine.release();
        pool.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }

    private void startLiveChat() {
        if (liveChatClient != null || item.roomId <= 0) return;
        liveChatClient = new LiveChatClient();
        pool.execute(() -> {
            JSONObject info = extras.liveDanmuInfo(item.roomId);
            final String token = info == null ? "" : info.optString("token", "");
            final String host = info == null ? "" : info.optString("host", "");
            final int port = info == null ? 443 : info.optInt("wssPort", 443);
            main.post(() -> {
                if (destroyed || closing || token.isEmpty() || host.isEmpty()) return;
                LiveChatClient client = liveChatClient;
                if (client == null) return;
                client.connect(item.roomId, token, host, port, new LiveChatClient.Listener() {
                    @Override public void onMessage(String user, String text) {
                        appendLiveChat(user, text);
                    }

                    @Override public void onClosed() {}
                });
            });
        });
    }

    private void appendLiveChat(String user, String text) {
        if (destroyed || text == null || text.isEmpty()) return;
        liveMessages.add(new String[]{user == null || user.isEmpty() ? "观众" : user, text});
        while (liveMessages.size() > 5) liveMessages.remove(0);
        renderLiveChat();
    }

    private void renderLiveChat() {
        liveChat.removeAllViews();
        for (String[] message : liveMessages) {
            TextView line = new TextView(getContext());
            String prefix = message[0] + "：";
            android.text.SpannableString value =
                new android.text.SpannableString(prefix + message[1]);
            value.setSpan(new android.text.style.ForegroundColorSpan(0xFF8FC4FF),
                0, prefix.length(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            line.setText(value);
            line.setTextColor(Color.WHITE);
            line.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            line.setMaxLines(1);
            line.setEllipsize(android.text.TextUtils.TruncateAt.END);
            line.setShadowLayer(2f, 0f, 0f, Color.BLACK);
            liveChat.addView(line);
        }
    }

    private void stopLiveChat() {
        LiveChatClient client = liveChatClient;
        liveChatClient = null;
        if (client != null) client.close();
        liveMessages.clear();
        liveChat.removeAllViews();
    }

    private void showDanmakuInput() {
        final android.widget.EditText input = new android.widget.EditText(getContext());
        input.setHint("发一条弹幕");
        input.setSingleLine(true);
        input.setTextColor(NativeTheme.foreground(getContext()));
        input.setHintTextColor(NativeTheme.tertiary(getContext()));
        int pad = NativeTheme.dp(getContext(), 12);
        input.setPadding(pad, pad / 2, pad, pad / 2);
        new android.app.AlertDialog.Builder(getContext())
            .setTitle("发弹幕")
            .setView(input)
            .setPositiveButton("发送", (dialog, which) -> {
                String text = input.getText().toString().trim();
                if (text.isEmpty()) return;
                danmaku.send(text, engine.player().getCurrentPosition());
            })
            .setNegativeButton("取消", null)
            .show();
    }
}
