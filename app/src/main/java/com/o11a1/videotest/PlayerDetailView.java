package com.o11a1.videotest;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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
import android.widget.Toast;

import com.bumptech.glide.Glide;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Detail page under the player, ported from iOS VideoDetailViewController:
 * hero card, metadata, stacked owner deck, pastel action row, playback
 * settings, description, and the “UP最新视频” / “UP最赞视频” pools.
 */
final class PlayerDetailView extends FrameLayout implements FollowStore.Listener,
    FavoriteFolderDrawer.Host {
    interface Listener {
        void onOpenProfile(long mid);
        void onOpenVideo(VideoItem item);
        void onQuality(int qn);
        void onDanmaku(boolean on);
        void onLoop(boolean on);
    }

    private final Context context;
    private final BiliApi api;
    private final BiliExtras extras;
    private final VideoItem item;
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final LinearLayout stack;
    private final TextView heroTitle;
    private final TextView heroMeta;
    private final TextView playLabel;
    private final TextView dateLabel;
    private final TextView likeValue;
    private final TextView coinValue;
    private final TextView favValue;
    private final TextView shareLabel;
    private final ImageView likeIcon;
    private final CoinStateView coinIcon;
    private final ImageView favIcon;
    private final ImageView cover;
    private final TextView durationChip;
    private final TextView descLabel;
    private final LinearLayout latestStack;
    private final LinearLayout popularStack;
    private final View latestSection;
    private final View popularSection;
    private final OwnerDeckView ownerDeck;
    private final TextView qualityValue;
    private final TextView danmakuValue;
    private final TextView loopValue;
    private final List<VideoOwner> owners = new ArrayList<>();
    private final Map<Long, List<VideoItem>> latestPools = new HashMap<>();
    private final Map<Long, List<VideoItem>> popularPools = new HashMap<>();
    private final List<VideoItem> relatedFallback = new ArrayList<>();
    private final Set<Long> requestedLatest = new HashSet<>();
    private final Set<Long> requestedPopular = new HashSet<>();
    private final Set<Long> requestedFollow = new HashSet<>();
    private final Set<Long> requestedFans = new HashSet<>();
    private boolean relatedRequested = false;
    private int pendingOwnerRequests = 0;
    private boolean likeOn = false;
    private boolean favOn = false;
    private int userCoins = 0;
    private boolean likeRequesting = false;
    private boolean coinRequesting = false;
    private final List<FavoriteFolder> favoriteFolders = new ArrayList<>();
    private FavoriteFolderDrawer favoriteDrawer;
    private long likeCount = 0;
    private long favCount = 0;
    private long coinCount = 0;
    private long detailAid = 0;
    private String detailBvid = "";
    private int quality = 80;
    private boolean danmakuOn = true;
    private boolean loopOn = false;
    private Listener listener;
    private ContentScrollListener scrollListener;
    private java.util.function.IntConsumer swipeListener;
    private float swipeDownX = 0;
    private float swipeDownY = 0;
    private boolean swipeTracking = false;
    private boolean swipeHorizontal = false;
    private boolean destroyed = false;

    PlayerDetailView(Context context, BiliApi api, BiliExtras extras, VideoItem item) {
        super(context);
        this.context = context;
        this.api = api;
        this.extras = extras;
        this.item = item;
        this.detailAid = item.aid;
        this.detailBvid = item.bvid;
        setBackgroundColor(NativeTheme.surface(context));
        FollowStore.addListener(this);

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setFocusable(false);
        scroll.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        scroll.setOnScrollChangeListener((view, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            int dy = scrollY - oldScrollY;
            if (dy != 0 && scrollListener != null) {
                scrollListener.onContentScroll(dy, scrollY);
            }
        });
        scroll.setPadding(0, NativeTheme.dp(context, 56), 0,
            NativeTheme.dp(context, 150));
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        FrostedBackdropView headerBlur = new FrostedBackdropView(context);
        FrameLayout.LayoutParams headerBlurParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 56));
        headerBlurParams.gravity = Gravity.TOP;
        addView(headerBlur, headerBlurParams);

        // Embedded page header mirrors the 56dp frosted strip on iOS.
        FrameLayout headerBar = new FrameLayout(context);
        headerBar.setBackgroundColor(NativeTheme.isDark(context)
            ? 0x94000000 : 0x57FFFFFF);
        FrameLayout.LayoutParams headerParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 56));
        headerParams.gravity = Gravity.TOP;
        addView(headerBar, headerParams);
        TextView headerTitle = new TextView(context);
        headerTitle.setText("详情");
        headerTitle.setTextColor(NativeTheme.foreground(context));
        headerTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        headerTitle.setTypeface(NativeTheme.titleTypeface());
        headerTitle.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout.LayoutParams headerTitleParams = new FrameLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT);
        headerTitleParams.leftMargin = NativeTheme.dp(context, 10);
        headerBar.addView(headerTitle, headerTitleParams);
        View headerLine = new View(context);
        headerLine.setBackgroundColor(NativeTheme.hairline(context));
        FrameLayout.LayoutParams headerLineParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, Math.max(1, NativeTheme.dp(context, 0.5f)));
        headerLineParams.gravity = Gravity.BOTTOM;
        headerLineParams.leftMargin = NativeTheme.dp(context, 10);
        headerLineParams.rightMargin = NativeTheme.dp(context, 10);
        headerBar.addView(headerLine, headerLineParams);

        stack = new LinearLayout(context);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setPadding(NativeTheme.dp(context, 10), NativeTheme.dp(context, 12),
            NativeTheme.dp(context, 10), NativeTheme.dp(context, 32));
        scroll.addView(stack, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout hero = new FrameLayout(context);
        hero.setClipChildren(true);
        GradientDrawable heroBg = NativeTheme.rounded(
            0xFFE4E7EC, NativeTheme.videoCornerRadius(context));
        hero.setBackground(heroBg);
        LinearLayout.LayoutParams heroParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, 0);
        heroParams.height = Math.round((context.getResources().getDisplayMetrics().widthPixels
            - NativeTheme.dp(context, 32)) * 9f / 16f);
        stack.addView(hero, heroParams);
        // The player stage already shows the video; iOS hides the duplicate
        // cover on the embedded detail page.
        hero.setVisibility(View.GONE);

        cover = new ImageView(context);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        hero.addView(cover, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        Glide.with(this).load(item.pic).centerCrop().into(cover);

        durationChip = new TextView(context);
        durationChip.setTextColor(Color.WHITE);
        durationChip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        durationChip.setTypeface(NativeTheme.numberTypeface());
        durationChip.setGravity(Gravity.CENTER);
        durationChip.setPadding(NativeTheme.dp(context, 7), NativeTheme.dp(context, 2),
            NativeTheme.dp(context, 7), NativeTheme.dp(context, 2));
        durationChip.setBackground(NativeTheme.rounded(0xC7000000,
            NativeTheme.dp(context, 4)));
        FrameLayout.LayoutParams durationParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        durationParams.gravity = Gravity.END | Gravity.BOTTOM;
        durationParams.rightMargin = NativeTheme.dp(context, 8);
        durationParams.bottomMargin = NativeTheme.dp(context, 8);
        durationChip.setText(item.duration);
        hero.addView(durationChip, durationParams);

        heroTitle = new TextView(context);
        heroTitle.setText(item.title);
        heroTitle.setTextColor(NativeTheme.foreground(context));
        heroTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        heroTitle.setTypeface(NativeTheme.titleTypeface());
        heroTitle.setLineSpacing(NativeTheme.dp(context, 3), 1.12f);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        stack.addView(heroTitle, titleParams);

        LinearLayout metaRow = new LinearLayout(context);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = NativeTheme.dp(context, 14);
        stack.addView(metaRow, metaParams);

        heroMeta = new TextView(context);
        heroMeta.setText(item.bvid);
        heroMeta.setTextColor(NativeTheme.tertiary(context));
        heroMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        heroMeta.setTypeface(NativeTheme.numberTypeface());
        heroMeta.setSingleLine(true);
        heroMeta.setEllipsize(TextUtils.TruncateAt.END);
        metaRow.addView(heroMeta, new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        TextView copy = new TextView(context);
        copy.setText("⧉");
        copy.setTextColor(NativeTheme.tertiary(context));
        copy.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        copy.setGravity(Gravity.CENTER);
        copy.setPadding(NativeTheme.dp(context, 4), 0, NativeTheme.dp(context, 4), 0);
        copy.setOnClickListener(v -> copyBvid());
        metaRow.addView(copy, new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        View metaSpacer = new View(context);
        metaRow.addView(metaSpacer, new LinearLayout.LayoutParams(0, 1, 1f));

        playLabel = new TextView(context);
        playLabel.setTextColor(NativeTheme.playColor(item.play));
        playLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        playLabel.setTypeface(NativeTheme.numberTypeface());
        metaRow.addView(playLabel, new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        if (item.play > 0) playLabel.setText(NativeTheme.count(item.play) + "播放");

        TextView metaDot = new TextView(context);
        metaDot.setText("·");
        metaDot.setTextColor(NativeTheme.tertiary(context));
        metaDot.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        metaDot.setTypeface(NativeTheme.numberTypeface());
        LinearLayout.LayoutParams dotParams = new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        dotParams.leftMargin = NativeTheme.dp(context, 4);
        dotParams.rightMargin = NativeTheme.dp(context, 4);
        metaRow.addView(metaDot, dotParams);

        dateLabel = new TextView(context);
        dateLabel.setText(dateText(item.pubdate));
        dateLabel.setTextColor(NativeTheme.freshnessColor(item.pubdate));
        dateLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        dateLabel.setTypeface(NativeTheme.numberTypeface());
        metaRow.addView(dateLabel, new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        ownerDeck = new OwnerDeckView(context);
        LinearLayout.LayoutParams deckParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 108));
        deckParams.topMargin = NativeTheme.dp(context, 14);
        stack.addView(ownerDeck, deckParams);
        ownerDeck.setListener(new OwnerDeckView.Listener() {
            @Override public void onOpenProfile(long mid) {
                if (listener != null) listener.onOpenProfile(mid);
            }

            @Override public void onFollow(VideoOwner owner, boolean next) {
                toggleFollow(owner, next);
            }
        });
        if (item.mid > 0) {
            List<VideoOwner> initial = new ArrayList<>();
            VideoOwner single = new VideoOwner();
            single.mid = item.mid;
            single.name = item.owner;
            single.face = item.ownerFace;
            initial.add(single);
            ownerDeck.setOwners(initial);
            owners.add(single);
        }

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setPadding(NativeTheme.dp(context, 10), NativeTheme.dp(context, 7),
            NativeTheme.dp(context, 10), NativeTheme.dp(context, 7));
        actions.setBackground(NativeTheme.rounded(NativeTheme.background(context),
            NativeTheme.dp(context, 10)));
        LinearLayout.LayoutParams actionParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 80));
        actionParams.topMargin = NativeTheme.dp(context, 14);
        stack.addView(actions, actionParams);

        likeIcon = new ImageView(context);
        coinIcon = new CoinStateView(context);
        favIcon = new ImageView(context);
        TextView[] values = new TextView[4];
        likeValue = new TextView(context);
        coinValue = new TextView(context);
        favValue = new TextView(context);
        shareLabel = new TextView(context);
        values[0] = likeValue;
        values[1] = coinValue;
        values[2] = favValue;
        values[3] = shareLabel;

        int[] icons = {R.drawable.ic_heart, R.drawable.ic_coin, R.drawable.ic_star,
            R.drawable.ic_share};
        int[] tints = {0xFFF99FB7, 0xFFFACD72, 0xFFFAB080, 0xFF8BCDEC};
        String[] labels = {"点赞", "投币", "收藏", "分享"};
        ImageView[] iconViews = {likeIcon, null, favIcon, null};
        View.OnClickListener[] clicks = {
            v -> toggleLike(),
            v -> addCoin(),
            v -> toggleFavorite(),
            v -> share()
        };
        for (int i = 0; i < 4; i++) {
            LinearLayout group = new LinearLayout(context);
            group.setOrientation(LinearLayout.VERTICAL);
            group.setGravity(Gravity.CENTER);
            group.setOnClickListener(clicks[i]);
            if (i == 1) {
                group.addView(coinIcon, new LinearLayout.LayoutParams(
                    NativeTheme.dp(context, 24), NativeTheme.dp(context, 24)));
            } else if (iconViews[i] != null) {
                iconViews[i].setImageResource(icons[i]);
                iconViews[i].setColorFilter(tints[i]);
                group.addView(iconViews[i], new LinearLayout.LayoutParams(
                    NativeTheme.dp(context, 24), NativeTheme.dp(context, 24)));
            } else {
                ImageView shareIcon = new ImageView(context);
                shareIcon.setImageResource(icons[i]);
                shareIcon.setColorFilter(tints[i]);
                group.addView(shareIcon, new LinearLayout.LayoutParams(
                    NativeTheme.dp(context, 24), NativeTheme.dp(context, 24)));
            }
            values[i].setTextColor(NativeTheme.secondary(context));
            values[i].setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            values[i].setTypeface(Typeface.create("monospace", Typeface.BOLD));
            values[i].setGravity(Gravity.CENTER);
            values[i].setSingleLine(true);
            values[i].setEllipsize(TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            valueParams.topMargin = NativeTheme.dp(context, 5);
            group.addView(values[i], valueParams);
            actions.addView(group, new LinearLayout.LayoutParams(0,
                LayoutParams.WRAP_CONTENT, 1f));
        }
        shareLabel.setText("分享");
        shareLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        shareLabel.setTypeface(Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD));

        qualityValue = new TextView(context);
        danmakuValue = new TextView(context);
        loopValue = new TextView(context);
        updateSettings();

        LinearLayout descCard = new LinearLayout(context);
        descCard.setOrientation(LinearLayout.VERTICAL);
        descCard.setPadding(NativeTheme.dp(context, 10), NativeTheme.dp(context, 14),
            NativeTheme.dp(context, 10), NativeTheme.dp(context, 14));
        descCard.setBackground(NativeTheme.rounded(NativeTheme.background(context),
            NativeTheme.dp(context, 10)));
        LinearLayout.LayoutParams descParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        descParams.topMargin = NativeTheme.dp(context, 14);
        stack.addView(descCard, descParams);
        descLabel = new TextView(context);
        descLabel.setTextColor(NativeTheme.secondary(context));
        descLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        descLabel.setLineSpacing(NativeTheme.dp(context, 5), 1.1f);
        descCard.addView(descLabel, new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        descLabel.setText(item.desc == null || item.desc.isEmpty() ? "暂无简介" : item.desc);

        LinearLayout latestSectionBox = new LinearLayout(context);
        latestSectionBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams latestParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        latestParams.topMargin = NativeTheme.dp(context, 14);
        stack.addView(latestSectionBox, latestParams);
        TextView latestTitle = sectionTitle("UP最新视频");
        latestSectionBox.addView(latestTitle);
        latestStack = new LinearLayout(context);
        latestStack.setOrientation(LinearLayout.VERTICAL);
        latestSectionBox.addView(latestStack);
        latestSection = latestSectionBox;
        latestSection.setVisibility(View.GONE);

        LinearLayout popularSectionBox = new LinearLayout(context);
        popularSectionBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams popularParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        popularParams.topMargin = NativeTheme.dp(context, 14);
        stack.addView(popularSectionBox, popularParams);
        popularSectionBox.addView(sectionTitle("UP最赞视频"));
        popularStack = new LinearLayout(context);
        popularStack.setOrientation(LinearLayout.VERTICAL);
        popularSectionBox.addView(popularStack);
        popularSection = popularSectionBox;
        popularSection.setVisibility(View.GONE);

        heroMeta.setText(metaLine(item.pubdate, item.bvid, item.duration));
        loadDetail();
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
                    int[] deck = new int[2];
                    ownerDeck.getLocationInWindow(deck);
                    int[] self = new int[2];
                    getLocationInWindow(self);
                    float deckTop = deck[1] - self[1];
                    float deckBottom = deckTop + ownerDeck.getHeight();
                    if (event.getY() < deckTop || event.getY() > deckBottom) {
                        swipeHorizontal = true;
                        return true;
                    }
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

    void setPlaybackState(int quality, boolean danmaku, boolean loop) {
        this.quality = quality;
        this.danmakuOn = danmaku;
        this.loopOn = loop;
        updateSettings();
    }

    private void updateSettings() {
        qualityValue.setText(qualityLabel(quality));
        qualityValue.setTextColor(NativeTheme.navBlue(context));
        danmakuValue.setText(danmakuOn ? "开" : "关");
        danmakuValue.setTextColor(danmakuOn ? NativeTheme.navBlue(context)
            : NativeTheme.tertiary(context));
        loopValue.setText(loopOn ? "开" : "关");
        loopValue.setTextColor(loopOn ? NativeTheme.navBlue(context)
            : NativeTheme.tertiary(context));
    }

    private void cycleQuality() {
        if (quality > 64) quality = 64;
        else if (quality > 32) quality = 32;
        else quality = 80;
        updateSettings();
        if (listener != null) listener.onQuality(quality);
    }

    private static String qualityLabel(int qn) {
        if (qn >= 80) return "1080P";
        if (qn >= 64) return "720P";
        if (qn >= 32) return "480P";
        return "360P";
    }

    private TextView sectionTitle(String text) {
        TextView title = new TextView(context);
        title.setText(text);
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        title.setTypeface(NativeTheme.titleTypeface());
        return title;
    }

    private View settingRow(String title, TextView value, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(NativeTheme.dp(context, 10), 0, NativeTheme.dp(context, 10), 0);
        row.setMinimumHeight(NativeTheme.dp(context, 44));
        row.setOnClickListener(click);
        TextView label = new TextView(context);
        label.setText(title);
        label.setTextColor(NativeTheme.foreground(context));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        row.addView(label, new LinearLayout.LayoutParams(0,
            LayoutParams.WRAP_CONTENT, 1f));
        value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        value.setTypeface(NativeTheme.numberTypeface());
        row.addView(value, new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        ImageView chevron = new ImageView(context);
        chevron.setImageResource(R.drawable.ic_chevron_down);
        chevron.setColorFilter(NativeTheme.tertiary(context));
        chevron.setRotation(-90f);
        LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 16), NativeTheme.dp(context, 16));
        chevronParams.leftMargin = NativeTheme.dp(context, 4);
        row.addView(chevron, chevronParams);
        return row;
    }

    private View settingDivider() {
        View line = new View(context);
        line.setBackgroundColor(NativeTheme.hairline(context));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, Math.max(1, NativeTheme.dp(context, 0.5f)));
        params.leftMargin = NativeTheme.dp(context, 10);
        params.rightMargin = NativeTheme.dp(context, 10);
        line.setLayoutParams(params);
        return line;
    }

    private static String dateText(long pubdate) {
        if (pubdate <= 0) return "";
        long seconds = pubdate > 100_000_000_000L ? pubdate / 1000 : pubdate;
        java.text.SimpleDateFormat format =
            new java.text.SimpleDateFormat("yyyy年M月d日", java.util.Locale.CHINA);
        return format.format(new java.util.Date(seconds * 1000));
    }

    private void copyBvid() {
        String bvid = detailBvid == null || detailBvid.isEmpty() ? item.bvid : detailBvid;
        if (bvid == null || bvid.isEmpty()) return;
        ClipboardManager clipboard =
            (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("bvid", bvid));
        }
        Toast.makeText(context, "已复制 BV 号", Toast.LENGTH_SHORT).show();
    }

    private static String metaLine(long pubdate, String bvid, String duration) {
        StringBuilder text = new StringBuilder();
        long seconds = pubdate > 100_000_000_000L ? pubdate / 1000 : pubdate;
        if (seconds > 0) {
            java.text.SimpleDateFormat format =
                new java.text.SimpleDateFormat("yyyy年M月d日", java.util.Locale.CHINA);
            text.append(format.format(new java.util.Date(seconds * 1000)));
        }
        if (bvid != null && !bvid.isEmpty()) {
            if (text.length() > 0) text.append("  ·  ");
            text.append(bvid);
        }
        if (duration != null && !duration.isEmpty()) {
            if (text.length() > 0) text.append("  ·  ");
            text.append(duration);
        }
        return text.toString();
    }

    private void loadDetail() {
        final String bvid = item.bvid;
        pool.execute(() -> {
            JSONObject value = extras.videoInfo(bvid);
            main.post(() -> {
                if (destroyed) return;
                if (value == null || !value.optBoolean("ok", false)) return;
                applyDetail(value);
            });
        });
    }

    private void applyDetail(JSONObject value) {
        String title = value.optString("title", "");
        if (!title.isEmpty()) {
            heroTitle.setText(title);
            item.title = title;
        }
        String desc = value.optString("desc", "");
        if (!desc.isEmpty()) {
            descLabel.setText(desc);
            item.desc = desc;
        }
        String pic = value.optString("pic", "");
        if (!pic.isEmpty()) {
            Glide.with(this).load(pic).centerCrop().into(cover);
            item.pic = pic;
        }
        detailAid = value.optLong("aid", detailAid);
        detailBvid = value.optString("bvid", detailBvid);
        item.aid = detailAid;
        String duration = value.optString("duration", "");
        if (!duration.isEmpty()) {
            durationChip.setText(duration);
            item.duration = duration;
        }
        long pubdate = value.optLong("pubdate", item.pubdate);
        item.pubdate = pubdate;
        heroMeta.setText(detailBvid);
        dateLabel.setText(dateText(pubdate));
        dateLabel.setTextColor(NativeTheme.freshnessColor(pubdate));
        JSONObject stat = value.optJSONObject("stat");
        if (stat != null) {
            long views = stat.optLong("view", 0);
            item.play = views;
            playLabel.setText(NativeTheme.count(views) + "播放");
            playLabel.setTextColor(NativeTheme.playColor(views));
            likeCount = stat.optLong("like", 0);
            favCount = stat.optLong("favorite", 0);
            coinCount = stat.optLong("coin", 0);
            updateActions();
        }
        likeOn = value.optBoolean("liked", false);
        favOn = value.optBoolean("faved", false);
        userCoins = Math.max(0, Math.min(2, value.optInt("coined", 0)));
        favoriteFolders.clear();
        JSONArray folderRows = value.optJSONArray("favoriteFolders");
        if (folderRows != null) {
            for (int i = 0; i < folderRows.length(); i += 1) {
                JSONObject folder = folderRows.optJSONObject(i);
                if (folder == null) continue;
                FavoriteFolder entry = new FavoriteFolder();
                entry.id = folder.optLong("id", 0);
                entry.title = folder.optString("title", "收藏夹");
                entry.count = folder.optInt("count", 0);
                entry.faved = folder.optBoolean("faved", false);
                if (entry.id > 0) favoriteFolders.add(entry);
            }
        }
        if (favoriteFolders.size() > 0) {
            for (FavoriteFolder folder : favoriteFolders) {
                if (folder.faved) {
                    favOn = true;
                    break;
                }
            }
        }
        updateActions();
        JSONArray ownerRows = value.optJSONArray("owners");
        List<VideoOwner> parsed = new ArrayList<>();
        if (ownerRows != null) {
            for (int i = 0; i < ownerRows.length(); i++) {
                VideoOwner owner = VideoOwner.from(ownerRows.optJSONObject(i));
                if (owner.mid > 0) parsed.add(owner);
            }
        }
        if (parsed.isEmpty() && item.mid > 0) {
            VideoOwner single = new VideoOwner();
            single.mid = item.mid;
            single.name = item.owner;
            single.face = item.ownerFace;
            parsed.add(single);
        }
        if (!parsed.isEmpty()) {
            owners.clear();
            owners.addAll(parsed);
            ownerDeck.setOwners(owners);
            for (VideoOwner owner : owners) {
                Boolean cached = FollowStore.cached(owner.mid);
                if (cached != null) ownerDeck.setFollowState(owner.mid, cached);
                refreshFollow(owner.mid);
                refreshFans(owner.mid);
                loadOwnerVideos(owner.mid, "pubdate", true);
                loadOwnerVideos(owner.mid, "click", false);
            }
            pendingOwnerRequests = owners.size() * 2;
            loadRelatedFallback();
        }
        if (value.has("followed") && item.mid > 0) {
            FollowStore.set(item.mid, value.optBoolean("followed", false));
        }
    }

    private void refreshFollow(long mid) {
        if (mid <= 0 || !requestedFollow.add(mid)) return;
        final int token = FollowStore.beginRefresh(mid);
        pool.execute(() -> {
            JSONObject value = extras.relation(mid);
            main.post(() -> {
                if (destroyed) return;
                if (value != null && value.optBoolean("ok", false)) {
                    FollowStore.applyRemote(mid, value.optBoolean("followed", false), token);
                }
            });
        });
    }

    private void refreshFans(long mid) {
        if (mid <= 0 || !requestedFans.add(mid)) return;
        pool.execute(() -> {
            JSONObject value = extras.fans(mid);
            main.post(() -> {
                if (destroyed) return;
                if (value != null && value.optBoolean("ok", false)) {
                    VideoOwner update = new VideoOwner();
                    update.mid = mid;
                    update.follower = value.optLong("follower", 0);
                    ownerDeck.updateOwner(update);
                }
            });
        });
    }

    /**
     * The space API throttles aggressively. Related videos carry the uploader
     * mid, so they keep both recommendation sections populated even when the
     * UP feed returns -799/-352.
     */
    private void loadRelatedFallback() {
        if (relatedRequested) return;
        relatedRequested = true;
        pool.execute(() -> {
            JSONObject value = extras.related(item.bvid);
            main.post(() -> {
                if (destroyed) return;
                relatedFallback.clear();
                if (value != null && value.optBoolean("ok", false)) {
                    JSONArray array = value.optJSONArray("items");
                    if (array != null) {
                        for (int i = 0; i < array.length(); i++) {
                            JSONObject row = array.optJSONObject(i);
                            if (row == null) continue;
                            VideoItem video = VideoItem.from(row);
                            if (video.bvid.isEmpty() || video.bvid.equals(item.bvid)) continue;
                            relatedFallback.add(video);
                        }
                    }
                }
                for (VideoOwner owner : owners) {
                    List<VideoItem> mine = new ArrayList<>();
                    for (VideoItem video : relatedFallback) {
                        if (video.mid == owner.mid) mine.add(video);
                    }
                    if (mine.isEmpty()) continue;
                    List<VideoItem> latest = new ArrayList<>(mine);
                    latest.sort((a, b) -> Long.compare(b.pubdate, a.pubdate));
                    List<VideoItem> popular = new ArrayList<>(mine);
                    popular.sort((a, b) -> Long.compare(b.play, a.play));
                    List<VideoItem> existingLatest = latestPools.get(owner.mid);
                    List<VideoItem> existingPopular = popularPools.get(owner.mid);
                    if (existingLatest == null || existingLatest.isEmpty()) {
                        latestPools.put(owner.mid, latest);
                    }
                    if (existingPopular == null || existingPopular.isEmpty()) {
                        popularPools.put(owner.mid, popular);
                    }
                }
                renderRecommendations();
            });
        });
    }

    private void loadOwnerVideos(long mid, String order, boolean latest) {
        Set<Long> requested = latest ? requestedLatest : requestedPopular;
        if (mid <= 0 || !requested.add(mid)) return;
        pool.execute(() -> {
            JSONObject value = extras.space(mid, 1, order);
            main.post(() -> {
                if (destroyed) return;
                List<VideoItem> rows = new ArrayList<>();
                if (value != null && value.optBoolean("ok", false)) {
                    if (value.has("follower")) {
                        VideoOwner update = new VideoOwner();
                        update.mid = mid;
                        update.follower = value.optLong("follower", 0);
                        ownerDeck.updateOwner(update);
                    }
                    JSONArray items = value.optJSONArray("items");
                    if (items != null) {
                        for (int i = 0; i < items.length(); i++) {
                            JSONObject row = items.optJSONObject(i);
                            if (row != null) rows.add(VideoItem.from(row));
                        }
                    }
                }
                if (latest) {
                    if (!rows.isEmpty() || !latestPools.containsKey(mid)) {
                        latestPools.put(mid, rows);
                    }
                } else {
                    if (!rows.isEmpty() || !popularPools.containsKey(mid)) {
                        popularPools.put(mid, rows);
                    }
                }
                pendingOwnerRequests = Math.max(0, pendingOwnerRequests - 1);
                renderRecommendations();
            });
        });
    }

    private void renderRecommendations() {
        for (VideoOwner owner : owners) {
            List<VideoItem> latestPool = latestPools.get(owner.mid);
            List<VideoItem> popularPool = popularPools.get(owner.mid);
            if ((latestPool == null || latestPool.isEmpty())
                && popularPool != null && !popularPool.isEmpty()) {
                List<VideoItem> fallback = new ArrayList<>(popularPool);
                fallback.sort((a, b) -> Long.compare(b.pubdate, a.pubdate));
                latestPools.put(owner.mid, fallback);
            }
            latestPool = latestPools.get(owner.mid);
            popularPool = popularPools.get(owner.mid);
            if ((popularPool == null || popularPool.isEmpty())
                && latestPool != null && !latestPool.isEmpty()) {
                List<VideoItem> fallback = new ArrayList<>(latestPool);
                fallback.sort((a, b) -> Long.compare(b.play, a.play));
                popularPools.put(owner.mid, fallback);
            }
        }
        Set<String> seen = new HashSet<>();
        List<VideoItem> latest = pickLatest(seen);
        latest.addAll(pickLatestFill(latest, seen));
        List<VideoItem> popular = pickPopular(latest, seen);
        populate(latestStack, latest);
        populate(popularStack, popular);
        latestSection.setVisibility(latest.isEmpty() ? View.GONE : View.VISIBLE);
        popularSection.setVisibility(popular.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private List<VideoItem> pickLatest(Set<String> seen) {
        List<List<VideoItem>> pools = new ArrayList<>();
        for (VideoOwner owner : owners) {
            List<VideoItem> source = latestPools.get(owner.mid);
            if (source == null) continue;
            List<VideoItem> filtered = new ArrayList<>();
            for (VideoItem video : source) {
                if (recommendable(video)) filtered.add(video);
            }
            filtered.sort((a, b) -> Long.compare(b.pubdate, a.pubdate));
            if (!filtered.isEmpty()) pools.add(filtered);
        }
        List<VideoItem> selected = roundRobin(pools, 5, seen);
        selected.sort((a, b) -> Long.compare(b.pubdate, a.pubdate));
        return selected;
    }

    private List<VideoItem> pickLatestFill(List<VideoItem> selected, Set<String> seen) {
        if (selected.size() >= 5) return new ArrayList<>();
        List<VideoItem> rest = new ArrayList<>();
        for (List<VideoItem> pool : latestPools.values()) rest.addAll(pool);
        rest.sort((a, b) -> Long.compare(b.pubdate, a.pubdate));
        List<VideoItem> fill = new ArrayList<>();
        for (VideoItem video : rest) {
            if (selected.size() + fill.size() >= 5) break;
            if (recommendable(video) && seen.add(video.bvid)) fill.add(video);
        }
        return fill;
    }

    private List<VideoItem> pickPopular(List<VideoItem> latest, Set<String> seen) {
        List<List<VideoItem>> pools = new ArrayList<>();
        for (VideoOwner owner : owners) {
            List<VideoItem> source = popularPools.get(owner.mid);
            if (source == null) source = latestPools.get(owner.mid);
            if (source == null) continue;
            List<VideoItem> filtered = new ArrayList<>();
            boolean usesLikes = false;
            for (VideoItem video : source) {
                if (video.like > 0) usesLikes = true;
                if (recommendable(video)) filtered.add(video);
            }
            final boolean likes = usesLikes;
            filtered.sort((a, b) -> Long.compare(
                likes && a.like > 0 ? a.like : a.play,
                likes && b.like > 0 ? b.like : b.play) * -1);
            if (!filtered.isEmpty()) pools.add(filtered);
        }
        List<VideoItem> selected = roundRobin(pools, 5, seen);
        if (selected.size() < 5) {
            List<VideoItem> rest = new ArrayList<>();
            for (List<VideoItem> pool : pools) rest.addAll(pool);
            rest.sort((a, b) -> Long.compare(
                a.like > 0 ? a.like : a.play,
                b.like > 0 ? b.like : b.play) * -1);
            for (VideoItem video : rest) {
                if (selected.size() >= 5) break;
                if (seen.add(video.bvid)) selected.add(video);
            }
        }
        return selected;
    }

    private boolean recommendable(VideoItem video) {
        return video != null && !video.bvid.isEmpty()
            && !video.bvid.equals(item.bvid);
    }

    private List<VideoItem> roundRobin(List<List<VideoItem>> pools, int limit,
                                       Set<String> seen) {
        List<VideoItem> selected = new ArrayList<>();
        if (pools.isEmpty()) return selected;
        int round = 0;
        int max = 0;
        for (List<VideoItem> pool : pools) max = Math.max(max, pool.size());
        while (selected.size() < limit && round < max) {
            for (List<VideoItem> pool : pools) {
                if (round >= pool.size()) continue;
                VideoItem video = pool.get(round);
                if (seen.add(video.bvid)) {
                    selected.add(video);
                    if (selected.size() == limit) break;
                }
            }
            round += 1;
        }
        return selected;
    }

    private void populate(LinearLayout container, List<VideoItem> videos) {
        container.removeAllViews();
        for (int i = 0; i < videos.size(); i++) {
            VideoItem video = videos.get(i);
            View row = videoRow(video);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            if (i > 0) params.topMargin = 0;
            container.addView(row, params);
        }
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
            NativeTheme.dp(context, 124), NativeTheme.dp(context, 70)));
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
        duration.setPadding(NativeTheme.dp(context, 4), 0,
            NativeTheme.dp(context, 4), 0);
        duration.setBackground(NativeTheme.rounded(0xB3000000,
            NativeTheme.dp(context, 4)));
        FrameLayout.LayoutParams durationParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        durationParams.gravity = Gravity.END | Gravity.BOTTOM;
        durationParams.rightMargin = NativeTheme.dp(context, 4);
        durationParams.bottomMargin = NativeTheme.dp(context, 4);
        thumb.addView(duration, durationParams);

        LinearLayout copy = new LinearLayout(context);
        copy.setOrientation(LinearLayout.VERTICAL);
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
        owner.setText(video.owner);
        owner.setTextColor(NativeTheme.secondary(context));
        owner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        owner.setSingleLine(true);
        owner.setEllipsize(TextUtils.TruncateAt.END);
        owner.setVisibility(video.owner.isEmpty() ? GONE : VISIBLE);
        LinearLayout.LayoutParams ownerParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ownerParams.topMargin = NativeTheme.dp(context, 2);
        copy.addView(owner, ownerParams);

        LinearLayout metaRow = new LinearLayout(context);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = NativeTheme.dp(context, 3);
        copy.addView(metaRow, metaParams);

        TextView play = new TextView(context);
        play.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        play.setSingleLine(true);
        play.setTextColor(NativeTheme.playColor(video.play));
        if (video.play > 0) play.setText(NativeTheme.count(video.play) + "播放");
        else play.setVisibility(GONE);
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

    private void updateActions() {
        updateActions(false);
    }

    private void updateActions(boolean animateCoin) {
        likeValue.setText(NativeTheme.count(likeCount));
        coinValue.setText(NativeTheme.count(coinCount));
        favValue.setText(NativeTheme.count(favCount));
        likeIcon.setColorFilter(likeOn ? 0xFFE9638D : 0xFFF99FB7);
        favIcon.setColorFilter(favOn ? 0xFFE87F4F : 0xFFFAB080);
        coinIcon.setCoins(userCoins, animateCoin);
    }

    private void toggleFollow(VideoOwner owner, boolean next) {
        if (owner == null || owner.mid <= 0) return;
        ownerDeck.setFollowBusy(owner.mid, true);
        pool.execute(() -> {
            JSONObject value = extras.follow(owner.mid, next);
            main.post(() -> {
                if (destroyed) return;
                ownerDeck.setFollowBusy(owner.mid, false);
                boolean ok = value != null && value.optBoolean("ok", false);
                if (ok) FollowStore.set(owner.mid, next);
                else Toast.makeText(context, value == null ? "关注失败"
                    : value.optString("error", "关注失败"), Toast.LENGTH_SHORT).show();
            });
        });
    }

    private void toggleLike() {
        if (likeRequesting) return;
        final long aid = detailAid > 0 ? detailAid : item.aid;
        if (aid <= 0) return;
        final boolean next = !likeOn;
        likeRequesting = true;
        pool.execute(() -> {
            JSONObject value = extras.like(aid, next);
            main.post(() -> {
                likeRequesting = false;
                if (destroyed) return;
                if (value != null && value.optBoolean("ok", false)) {
                    likeOn = next;
                    likeCount = Math.max(0, likeCount + (next ? 1 : -1));
                    updateActions();
                    animateLike(next);
                }
            });
        });
    }

    private void addCoin() {
        if (coinRequesting) return;
        final long aid = detailAid > 0 ? detailAid : item.aid;
        if (aid <= 0) return;
        if (userCoins >= 2) {
            Toast.makeText(context, "最多投 2 个币", Toast.LENGTH_SHORT).show();
            return;
        }
        coinRequesting = true;
        pool.execute(() -> {
            JSONObject value = extras.coin(aid, 1, false);
            main.post(() -> {
                coinRequesting = false;
                if (destroyed) return;
                if (value == null || !value.optBoolean("ok", false)) {
                    Toast.makeText(context, value == null ? "投币失败"
                        : value.optString("error", "投币失败"), Toast.LENGTH_SHORT).show();
                    return;
                }
                userCoins = Math.min(2, userCoins + 1);
                coinCount += 1;
                updateActions(true);
                playCoinAnimation();
            });
        });
    }

    private void toggleFavorite() {
        final long aid = detailAid > 0 ? detailAid : item.aid;
        if (aid <= 0) return;
        if (favoriteDrawer != null && favoriteDrawer.isShowing()) return;
        favoriteDrawer = new FavoriteFolderDrawer(context, this, favoriteFolders);
        favoriteDrawer.show();
    }

    private void animateLike(boolean on) {
        likeIcon.animate().cancel();
        likeIcon.setScaleX(on ? 0.7f : 1.18f);
        likeIcon.setScaleY(on ? 0.7f : 1.18f);
        likeIcon.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(on ? 280 : 180)
            .setInterpolator(new android.view.animation.OvershootInterpolator(3f))
            .start();
        if (on) playLikeRipple();
    }

    private void playLikeRipple() {
        int[] icon = new int[2];
        int[] root = new int[2];
        likeIcon.getLocationInWindow(icon);
        getLocationInWindow(root);
        int centerX = icon[0] - root[0] + likeIcon.getWidth() / 2;
        int centerY = icon[1] - root[1] + likeIcon.getHeight() / 2;
        int size = NativeTheme.dp(context, 26);
        View ripple = new View(context);
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.OVAL);
        ring.setColor(Color.TRANSPARENT);
        ring.setStroke(Math.max(1, NativeTheme.dp(context, 1.5f)), 0xB3E9638D);
        ripple.setBackground(ring);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(size, size);
        params.leftMargin = centerX - size / 2;
        params.topMargin = centerY - size / 2;
        addView(ripple, params);
        ripple.setAlpha(0.9f);
        ripple.animate()
            .scaleX(2.1f)
            .scaleY(2.1f)
            .alpha(0f)
            .setDuration(480)
            .withEndAction(() -> removeView(ripple))
            .start();
    }

    private void playCoinAnimation() {
        coinValue.animate().cancel();
        coinValue.setScaleX(0.72f);
        coinValue.setScaleY(0.72f);
        coinValue.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(300)
            .setInterpolator(new android.view.animation.OvershootInterpolator(2.6f))
            .start();
    }

    @Override public void loadFolders(FavoriteFolderDrawer.LoadCallback done) {
        final long aid = detailAid > 0 ? detailAid : item.aid;
        pool.execute(() -> {
            JSONObject value = extras.favoriteFolders(aid);
            main.post(() -> {
                if (destroyed) {
                    done.done(null, "页面已关闭");
                    return;
                }
                if (value == null || !value.optBoolean("ok", false)) {
                    done.done(null, value == null ? "收藏夹加载失败"
                        : value.optString("error", "收藏夹加载失败"));
                    return;
                }
                List<FavoriteFolder> list = parseFolders(value.optJSONArray("folders"));
                boolean wasFaved = favOn;
                favoriteFolders.clear();
                favoriteFolders.addAll(list);
                favOn = anyFaved();
                if (favOn != wasFaved) {
                    favCount = Math.max(0, favCount + (favOn ? 1 : -1));
                }
                updateActions();
                done.done(list, null);
            });
        });
    }

    @Override public void toggleFolder(FavoriteFolder folder, boolean on,
                                       FavoriteFolderDrawer.ToggleCallback done) {
        final long aid = detailAid > 0 ? detailAid : item.aid;
        if (aid <= 0 || folder == null || folder.id <= 0) {
            done.done(false);
            return;
        }
        pool.execute(() -> {
            JSONObject value = extras.favorite(aid, folder.id, on);
            main.post(() -> {
                if (destroyed) {
                    done.done(false);
                    return;
                }
                if (value == null || !value.optBoolean("ok", false)) {
                    done.done(false);
                    return;
                }
                folder.faved = on;
                ensureFolder(folder);
                boolean wasFaved = favOn;
                favOn = anyFaved();
                if (favOn != wasFaved) {
                    favCount = Math.max(0, favCount + (favOn ? 1 : -1));
                }
                updateActions();
                done.done(true);
            });
        });
    }

    @Override public void createFolder(String name, FavoriteFolderDrawer.CreateCallback done) {
        pool.execute(() -> {
            JSONObject value = extras.createFavoriteFolder(name);
            main.post(() -> {
                if (destroyed) {
                    done.done(null, "页面已关闭");
                    return;
                }
                if (value == null || !value.optBoolean("ok", false)) {
                    done.done(null, value == null ? "新建收藏夹失败"
                        : value.optString("error", "新建收藏夹失败"));
                    return;
                }
                FavoriteFolder folder = new FavoriteFolder();
                folder.id = value.optLong("id", 0);
                folder.title = value.optString("title", name);
                folder.count = value.optInt("count", 0);
                folder.faved = false;
                done.done(folder, null);
            });
        });
    }

    private List<FavoriteFolder> parseFolders(JSONArray rows) {
        List<FavoriteFolder> result = new ArrayList<>();
        if (rows == null) return result;
        for (int i = 0; i < rows.length(); i += 1) {
            JSONObject row = rows.optJSONObject(i);
            if (row == null) continue;
            FavoriteFolder folder = new FavoriteFolder();
            folder.id = row.optLong("id", 0);
            folder.title = row.optString("title", "收藏夹");
            folder.count = row.optInt("count", 0);
            folder.faved = row.optBoolean("faved", false);
            if (folder.id > 0) result.add(folder);
        }
        return result;
    }

    private boolean anyFaved() {
        for (FavoriteFolder folder : favoriteFolders) {
            if (folder.faved) return true;
        }
        return false;
    }

    private void ensureFolder(FavoriteFolder folder) {
        for (FavoriteFolder existing : favoriteFolders) {
            if (existing.id == folder.id) return;
        }
        favoriteFolders.add(folder);
    }

    private void share() {
        if (destroyed) return;
        String bvid = detailBvid.isEmpty() ? item.bvid : detailBvid;
        long aid = detailAid > 0 ? detailAid : item.aid;
        if (bvid.isEmpty() && aid <= 0) return;
        final String title = item.title == null ? "" : item.title.trim();
        final String link = bvid.isEmpty()
            ? "https://www.bilibili.com/video/av" + aid
            : "https://www.bilibili.com/video/" + bvid;
        final String fallback = title.isEmpty()
            ? link : "【" + title + "】 " + link;
        shareLabel.setText("处理中");
        pool.execute(() -> {
            String content = api.shareContent(aid, title);
            final String text = content == null || content.trim().isEmpty()
                ? fallback : content.trim();
            main.post(() -> {
                if (destroyed) return;
                ClipboardManager manager = (ClipboardManager) context.getSystemService(
                    Context.CLIPBOARD_SERVICE);
                if (manager != null) {
                    manager.setPrimaryClip(ClipData.newPlainText("video", text));
                    Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show();
                }
                shareLabel.setText("分享");
            });
        });
    }

    @Override public void onFollowChanged(long mid, boolean followed) {
        ownerDeck.setFollowState(mid, followed);
    }

    void destroy() {
        destroyed = true;
        FollowStore.removeListener(this);
        ownerDeck.destroy();
        if (favoriteDrawer != null) {
            favoriteDrawer.dismiss();
            favoriteDrawer = null;
        }
        pool.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }
}
