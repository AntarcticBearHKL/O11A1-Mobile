package com.o11a1.videotest;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Home feed matching the original web layout: a vertical list of 16:9 cards
 * with a glass information row below each cover, followed by pagination.
 */
final class FeedView extends FrameLayout {
    interface Host {
        void onOpenPlayer(VideoItem item, View source, ImmersiveFeedView.Handoff handoff);
        void onOpenProfile(long mid);
        void onToolbarHidden(boolean hidden);
        void onImmersiveChanged(boolean immersive);
        void onSearchVisibility(boolean visible);
        void onOpenSidebar();
        void onFeedReady();
    }

    private final Context context;
    private final BiliApi api;
    private final BiliExtras extras;
    private final CookieStore cookies;
    private final Host host;
    private final RecyclerView list;
    private FrostedBackdropView topBlur;
    private View topFade;
    private LinearLayoutManager layoutManager;
    private final CardAdapter adapter;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private VideoEngine previewEngine;
    private final List<VideoItem> deferredRows = new ArrayList<>();
    private final List<VideoItem> items = new ArrayList<>();
    private ImmersiveFeedView immersive;
    private boolean immersiveMode = false;
    private String previewKey = "";
    private int previewPosition = -1;
    private int previewToken = 0;
    private boolean previewEnabled;
    private int nextPage = 1;
    private int fresh = 1;
    private int loadVersion = 0;
    private boolean loading = false;
    private boolean hasMore = true;
    private boolean initialReadyReported = false;
    private int filterFillPasses = 0;
    private boolean filterFilling = false;
    private int filterFillBase = 0;
    private SearchView searchView;
    private boolean searchOpen = false;
    private float gestureDownX;
    private float gestureDownY;
    private long gestureStartAt;
    private boolean searchDragging = false;
    private boolean searchFromLeft = false;
    private boolean sidebarGesture = false;
    private boolean toolbarHidden = false;
    private boolean grid = false;
    private boolean feedMovingAtTouch = false;
    private boolean suppressCardTapForTouch = false;
    private long suppressCardTapUntil = 0;
    private boolean touching = false;
    private boolean frictionlessPending = false;
    private boolean frictionlessMonitoring = false;
    private boolean frictionlessActive = false;
    private boolean frictionlessLocked = false;
    private long frictionlessStartAt = 0;
    private long frictionlessLastAt = 0;
    private int frictionlessLastOffset = 0;
    private float frictionlessSpeed = 0;
    private int frictionlessLoadAttempts = 0;
    private float frictionlessRemainder = 0f;
    private long frameLastNs = 0;
    private VelocityTracker velocityTracker;
    private final int frictionlessSlop;
    private final Choreographer.FrameCallback driveFrame = this::driveFrictionless;
    private final Runnable monitorTick = this::monitorFrictionless;

    FeedView(Context context, BiliApi api, BiliExtras extras, CookieStore cookies, Host host) {
        super(context);
        this.context = context;
        this.api = api;
        this.extras = extras;
        this.cookies = cookies;
        this.host = host;
        fresh = storedFresh();
        frictionlessSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        int initialLayout = HomeFeedLayout.mode(context);
        grid = initialLayout == HomeFeedLayout.GRID;
        immersiveMode = initialLayout == HomeFeedLayout.IMMERSIVE;
        previewEnabled = NativeTheme.prefs(context).getBoolean("feed_preview", true);
        setBackgroundColor(NativeTheme.background(context));
        setClipChildren(true);

        list = new RecyclerView(context) {
            private VelocityTracker touchTracker;

            @Override public boolean dispatchTouchEvent(MotionEvent event) {
                if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                    // Any touch that lands on a moving feed is a stop gesture.
                    // Cancel frictionless and suppress this touch's card tap,
                    // even when frictionless browsing is disabled and only the
                    // native RecyclerView fling is running. The next touch,
                    // starting from rest, clears the flag and taps normally.
                    touching = true;
                    suppressCardTapForTouch = isFeedMoving();
                    stopFrictionless(false);
                }
                if (FrictionlessSettings.enabled(context)) {
                    switch (event.getActionMasked()) {
                        case MotionEvent.ACTION_DOWN:
                            if (touchTracker != null) touchTracker.recycle();
                            touchTracker = VelocityTracker.obtain();
                            touchTracker.addMovement(event);
                            break;
                        case MotionEvent.ACTION_MOVE:
                            if (touchTracker != null) touchTracker.addMovement(event);
                            break;
                        case MotionEvent.ACTION_UP:
                            if (touchTracker != null) {
                                touchTracker.addMovement(event);
                                touchTracker.computeCurrentVelocity(1000);
                                float vy = touchTracker.getYVelocity();
                                if (vy < -900f * context.getResources()
                                    .getDisplayMetrics().density
                                    && canScrollVertically(1)) {
                                    frictionlessPending = true;
                                }
                                touchTracker.recycle();
                                touchTracker = null;
                            }
                            break;
                        case MotionEvent.ACTION_CANCEL:
                            if (touchTracker != null) {
                                touchTracker.recycle();
                                touchTracker = null;
                            }
                            break;
                        default:
                            break;
                    }
                }
                if (event.getActionMasked() == MotionEvent.ACTION_UP
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                    touching = false;
                    if (!isFeedMoving()) schedulePreview();
                    if (!deferredRows.isEmpty()) {
                        main.postDelayed(FeedView.this::flushDeferredRows, 120);
                    }
                }
                return super.dispatchTouchEvent(event);
            }
        };
        layoutManager = grid ? new GridLayoutManager(context, 2)
            : new LinearLayoutManager(context);
        list.setLayoutManager(layoutManager);
        list.setBackgroundColor(NativeTheme.background(context));
        list.setClipToPadding(false);
        list.setPadding(grid ? NativeTheme.dp(context, 10) : 0, statusBar(),
            grid ? NativeTheme.dp(context, 10) : 0,
            NativeTheme.dp(context, 104) + bottomInset());
        adapter = new CardAdapter();
        list.setAdapter(adapter);
        addView(list, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        list.setVisibility(immersiveMode ? GONE : VISIBLE);

        immersive = new ImmersiveFeedView(context, api, cookies, new ImmersiveFeedView.Listener() {
            @Override public void onOpen(VideoItem item, View source,
                                         ImmersiveFeedView.Handoff handoff) {
                if (host != null) host.onOpenPlayer(item, source, handoff);
            }

            @Override public void onProfile(long mid) {
                if (host != null) host.onOpenProfile(mid);
            }

            @Override public void onNeedMore() {
                load(false);
            }

            @Override public void onToolbarHidden(boolean hidden) {
                toolbarHidden = hidden;
                if (host != null) host.onToolbarHidden(hidden);
            }
        });
        immersive.setVisibility(immersiveMode ? VISIBLE : GONE);
        addView(immersive, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        if (immersiveMode) immersive.start();

        // iOS uses a real material blur behind the status bar; the old opaque
        // gradient looked like a flat white/black strip.
        int topHeight = statusBar() + NativeTheme.dp(context, 18);
        topBlur = new FrostedBackdropView(context);
        topBlur.setClickable(false);
        addView(topBlur, new LayoutParams(LayoutParams.MATCH_PARENT, topHeight));
        topFade = new View(context);
        android.graphics.drawable.GradientDrawable fadeDrawable =
            new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x00FFFFFF & NativeTheme.background(context),
                    NativeTheme.background(context)});
        topFade.setBackground(fadeDrawable);
        topFade.setClickable(false);
        addView(topFade, new LayoutParams(LayoutParams.MATCH_PARENT, topHeight));
        topBlur.setVisibility(immersiveMode ? GONE : VISIBLE);
        topFade.setVisibility(immersiveMode ? GONE : VISIBLE);

        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            private int lastDy = 0;

            @Override public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                // Douyin mode owns a fixed toolbar; this hidden list must not
                // hide or show it while the immersive feed is active.
                if (immersiveMode) return;
                if (isFrictionless()) {
                    if (!toolbarHidden) {
                        toolbarHidden = true;
                        host.onToolbarHidden(true);
                    }
                } else if (dy > 4 && !toolbarHidden
                    && layoutManager.findFirstVisibleItemPosition() > 0) {
                    toolbarHidden = true;
                    host.onToolbarHidden(true);
                } else if (dy < -4 && toolbarHidden) {
                    toolbarHidden = false;
                    host.onToolbarHidden(false);
                }
                pausePreviewIfOffscreen();
                if (!isFrictionless()) maybeLoadMore();
            }

            @Override public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int state) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) {
                    stopFrictionless(false);
                    previewHidden(true);
                    if (previewEngine != null) previewEngine.pause();
                } else if (state == RecyclerView.SCROLL_STATE_SETTLING) {
                    if (frictionlessPending && FrictionlessSettings.enabled(context)) {
                        frictionlessPending = false;
                        beginFrictionlessMonitor();
                    }
                } else if (state == RecyclerView.SCROLL_STATE_IDLE) {
                    frictionlessPending = false;
                    if (frictionlessActive || frictionlessMonitoring) return;
                    schedulePreview();
                    flushDeferredRows();
                    maybeLoadMore();
                }
            }
        });

        post(this::loadInitial);
    }

    private int bottomInset() {
        int id = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : NativeTheme.dp(context, 24);
    }

    private int statusBar() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : NativeTheme.dp(context, 24);
    }

    private int storedFresh() {
        SharedPreferences prefs = context.getSharedPreferences(
            "o11a1_feed_seed", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis() / 1000L;
        long last = prefs.getLong("fresh_at", 0L);
        if (last <= 0L || now - last > 6L * 60L * 60L) return 1;
        int value = prefs.getInt("fresh_next", 1);
        return value > 0 ? Math.min(value, 10000) : 1;
    }

    private void storeFresh(int value) {
        SharedPreferences prefs = context.getSharedPreferences(
            "o11a1_feed_seed", Context.MODE_PRIVATE);
        prefs.edit()
            .putInt("fresh_next", Math.min(Math.max(1, value), 10000))
            .putLong("fresh_at", System.currentTimeMillis() / 1000L)
            .apply();
    }

    private void loadInitial() {
        load(true);
    }

    void reloadWithFilters() {
        load(true);
    }

    private void load(boolean reset) {
        load(reset, false);
    }

    private void load(boolean reset, boolean allowCruise) {
        if (loading || (!hasMore && !reset)) return;
        if (!reset && isFrictionless() && !allowCruise) return;
        if (reset) {
            loadVersion += 1;
            nextPage = 1;
            fresh = storedFresh();
            hasMore = true;
            filterFillPasses = 0;
            filterFilling = false;
            filterFillBase = 0;
        }
        loading = true;
        final int version = loadVersion;
        final int page = nextPage;
        final int freshIndex = fresh;
        final int fetchRow = 1 + (Math.max(1, page) - 1) * 5;
        pool.execute(() -> {
            JSONObject result = api.recommend(page, 20, freshIndex, fetchRow);
            if (result == null || !result.optBoolean("ok", false)) {
                result = api.popular(page, 20);
            }
            final JSONObject value = result;
            main.post(() -> {
                if (version != loadVersion) return;
                loading = false;
                if (value == null || !value.optBoolean("ok", false)) {
                    if (reset || adapter.getItemCount() == 0) reportInitialReady();
                    return;
                }
                List<VideoItem> rawRows = parseItems(value);
                List<VideoItem> rows = FeedFilterSettings.filter(context, rawRows);
                hasMore = !rawRows.isEmpty();
                nextPage += 1;
                fresh += 1;
                storeFresh(fresh);
                if (reset) {
                    deferredRows.clear();
                    items.clear();
                    items.addAll(rows);
                    adapter.setItems(rows);
                    list.scrollToPosition(0);
                    syncImmersive();
                    if (!FeedFilterSettings.isActive(context) || !rows.isEmpty()) {
                        reportInitialReady();
                    }
                    fillFilteredFeed(0);
                } else {
                    if (isFrictionless() && !allowCruise) {
                        deferredRows.addAll(rows);
                        return;
                    }
                    int appendStart = adapter.getItemCount();
                    adapter.append(rows);
                    items.addAll(rows);
                    syncImmersive();
                    if (allowCruise) frictionlessLoadAttempts = 0;
                    fillFilteredFeed(appendStart);
                }
                if (!immersiveMode) schedulePreview();
            });
        });
    }

    private void reportInitialReady() {
        if (initialReadyReported) return;
        initialReadyReported = true;
        host.onFeedReady();
    }

    private void fillFilteredFeed(int appendStart) {
        if (!FeedFilterSettings.isActive(context)) {
            filterFilling = false;
            reportInitialReady();
            return;
        }
        if (adapter.getItemCount() > 0) {
            reportInitialReady();
        }
        if (!filterFilling) {
            filterFillBase = appendStart;
        }
        int added = adapter.getItemCount() - filterFillBase;
        if (added >= 20 || !hasMore || filterFillPasses >= 8) {
            filterFilling = false;
            filterFillPasses = 0;
            reportInitialReady();
            return;
        }
        filterFilling = true;
        filterFillPasses += 1;
        main.postDelayed(() -> {
            if (hasMore && !loading) load(false, true);
        }, 120);
    }

    private List<VideoItem> parseItems(JSONObject json) {
        List<VideoItem> rows = new ArrayList<>();
        JSONArray array = json.optJSONArray("items");
        if (array == null) return rows;
        for (int i = 0; i < array.length(); i++) {
            JSONObject row = array.optJSONObject(i);
            if (row != null) rows.add(VideoItem.from(row));
        }
        return rows;
    }

    private void schedulePreview() {
        if (!previewEnabled || immersiveMode) return;
        main.removeCallbacks(previewRunnable);
        main.postDelayed(previewRunnable, 180);
    }

    void setPreviewEnabled(boolean value) {
        previewEnabled = value;
        NativeTheme.prefs(context).edit().putBoolean("feed_preview", value).apply();
        if (!value) {
            main.removeCallbacks(previewRunnable);
            previewToken += 1;
            previewPosition = -1;
            if (previewEngine != null) {
                previewEngine.pause();
                previewHidden(true);
            }
        } else {
            schedulePreview();
        }
    }

    private final Runnable previewRunnable = this::startPreview;

    private void startPreview() {
        if (!previewEnabled || immersiveMode) return;
        if (searchOpen || grid || touching || isFeedMoving()
            || adapter.getItemCount() == 0) return;
        int first = layoutManager.findFirstVisibleItemPosition();
        int last = layoutManager.findLastVisibleItemPosition();
        if (first < 0) return;
        int viewportCenter = getHeight() / 2 + list.getPaddingTop() - list.getPaddingBottom();
        int best = -1;
        int bestDistance = Integer.MAX_VALUE;
        for (int index = first; index <= last; index++) {
            View child = layoutManager.findViewByPosition(index);
            if (child == null) continue;
            int center = child.getTop() + child.getHeight() / 2;
            int distance = Math.abs(center - viewportCenter);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = index;
            }
        }
        if (best < 0) return;
        previewPosition = best;
        final int previewIndex = best;
        View child = layoutManager.findViewByPosition(previewIndex);
        if (!(child instanceof HomeCardView)) return;
        HomeCardView card = (HomeCardView) child;
        VideoItem item = card.item();
        if (item == null || item.bvid.isEmpty()) return;
        String key = item.bvid + ":" + item.cid;
        if (previewEngine != null && key.equals(previewKey)
            && previewEngine.player().getCurrentMediaItem() != null) {
            previewHidden(false);
            previewEngine.play();
            return;
        }
        previewKey = key;
        previewToken += 1;
        final int token = previewToken;
        if (previewEngine == null) {
            previewEngine = new VideoEngine(context, cookies, true);
            previewEngine.setListener(new VideoEngine.Listener() {
                @Override public void onProgress(long positionMs, long durationMs, boolean playing) {}
                @Override public void onReady() {}
                @Override public void onFirstFrame() {
                    if (previewEngine != null) {
                        previewEngine.view().setAlpha(1f);
                        previewEngine.view().setVisibility(View.VISIBLE);
                    }
                }
                @Override public void onError(String message) {
                    if (previewEngine != null) {
                        previewEngine.view().setAlpha(0f);
                        previewEngine.view().setVisibility(View.INVISIBLE);
                    }
                }
            });
        }
        previewHidden(true);
        if (previewEngine.view().getParent() instanceof ViewGroup) {
            ((ViewGroup) previewEngine.view().getParent()).removeView(previewEngine.view());
        }
        card.mediaHost().addView(previewEngine.view(), new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        previewEngine.view().setAlpha(0f);
        previewEngine.view().setVisibility(View.INVISIBLE);
        pool.execute(() -> {
            JSONObject result = api.playQuality(item.bvid, item.cid,
                NativeTheme.previewQuality(context));
            final JSONObject value = result;
            main.post(() -> {
                if (token != previewToken || value == null || !value.optBoolean("ok", false)) return;
                View current = layoutManager.findViewByPosition(previewIndex);
                if (current != card) return;
                String url = value.optString("url", value.optString("remote", ""));
                String backup = value.optString("backup", value.optString("backupRemote", ""));
                if (url.isEmpty()) return;
                String audio = value.optString("audio", "");
                String audioBackup = value.optString("audioBackup", "");
                previewEngine.load(url, backup, audio, audioBackup, true, true, true, 0);
            });
        });
    }

    private void pausePreviewIfOffscreen() {
        if (previewEngine == null || previewPosition < 0) return;
        View child = layoutManager.findViewByPosition(previewPosition);
        int top = list.getPaddingTop();
        int bottom = list.getHeight() - list.getPaddingBottom();
        boolean visible = child != null
            && child.getBottom() > top && child.getTop() < bottom;
        if (!visible) {
            previewHidden(true);
            previewEngine.pause();
        }
    }

    private void previewHidden(boolean hidden) {
        if (previewEngine == null) return;
        previewEngine.view().setVisibility(hidden ? View.INVISIBLE : View.VISIBLE);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        if (searchOpen) return false;
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                gestureDownX = event.getX();
                gestureDownY = event.getY();
                gestureStartAt = System.currentTimeMillis();
                searchDragging = false;
                sidebarGesture = false;
                feedMovingAtTouch = isFeedMoving();
                return false;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getX() - gestureDownX;
                float dy = event.getY() - gestureDownY;
                float width = Math.max(1, getWidth());
                boolean leftZone = gestureDownX < width / 6f;
                boolean rightZone = gestureDownX > width * 5f / 6f;
                if (!searchDragging && !sidebarGesture && !feedMovingAtTouch
                    && Math.abs(dx) > NativeTheme.dp(context, 28)
                    && Math.abs(dx) > Math.abs(dy) * 1.3f) {
                    if (rightZone && dx < 0) {
                        beginSearchDrag(false);
                        searchDragging = true;
                        return true;
                    }
                    if (leftZone && dx > 0) {
                        beginSearchDrag(true);
                        searchDragging = true;
                        return true;
                    }
                    if (dx > 0) {
                        sidebarGesture = true;
                        return true;
                    }
                    return false;
                }
                return false;
            default:
                return false;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (sidebarGesture) {
            if (event.getActionMasked() == MotionEvent.ACTION_UP
                || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                float dx = event.getX() - gestureDownX;
                if (dx > getWidth() * 0.12f) host.onOpenSidebar();
                sidebarGesture = false;
            }
            return true;
        }
        if (!searchDragging) return super.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                updateSearchDrag(searchFromLeft
                    ? Math.max(0, event.getX() - gestureDownX)
                    : Math.max(0, gestureDownX - event.getX()));
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float translation = searchFromLeft
                    ? Math.max(0, event.getX() - gestureDownX)
                    : Math.max(0, gestureDownX - event.getX());
                long elapsed = Math.max(1, System.currentTimeMillis() - gestureStartAt);
                float velocity = translation / (elapsed / 1000f);
                searchDragging = false;
                if (translation > getWidth() * 0.26f || velocity > 350f) {
                    openSearch();
                } else {
                    closeSearch(true);
                }
                return true;
            default:
                return true;
        }
    }

    private void beginSearchDrag(boolean fromLeft) {
        ensureSearch();
        searchOpen = false;
        searchFromLeft = fromLeft;
        suppressCardTapUntil = System.currentTimeMillis() + 600;
        searchView.setVisibility(View.VISIBLE);
        searchView.setTranslationX(fromLeft ? -getWidth() : getWidth());
        list.setTranslationX(0);
        previewHidden(true);
        if (previewEngine != null) previewEngine.pause();
    }

    private void updateSearchDrag(float translation) {
        if (searchView == null) return;
        if (searchFromLeft) {
            searchView.setTranslationX(Math.min(0, -getWidth() + translation));
            list.setTranslationX(translation * 0.18f);
        } else {
            searchView.setTranslationX(Math.max(0, getWidth() - translation));
            list.setTranslationX(-translation * 0.18f);
        }
    }

    private void ensureSearch() {
        if (searchView != null) return;
        searchView = new SearchView(context, api, item -> {
            if (searchOpen) closeSearch(false);
            host.onOpenPlayer(item, null, null);
        }, this::closeSearchFromButton);
        addView(searchView, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        searchView.setVisibility(View.GONE);
    }

    void openSearchFromHost() {
        ensureSearch();
        openSearch();
    }

    private void openSearch() {
        searchOpen = true;
        searchView.setVisibility(View.VISIBLE);
        searchView.setTranslationX(0);
        list.setTranslationX(0);
        host.onSearchVisibility(true);
        searchView.focus();
    }

    private void closeSearchFromButton() {
        closeSearch(true);
    }

    private void closeSearch(boolean animate) {
        if (searchView == null) return;
        searchOpen = false;
        host.onSearchVisibility(false);
        float target = searchFromLeft ? -getWidth() : getWidth();
        if (animate) {
            searchView.animate().translationX(target).setDuration(220).withEndAction(() -> {
                searchView.setVisibility(View.GONE);
                list.setTranslationX(0);
                schedulePreview();
            }).start();
        } else {
            searchView.setVisibility(View.GONE);
            searchView.setTranslationX(target);
            list.setTranslationX(0);
            schedulePreview();
        }
    }

    private void beginFrictionlessMonitor() {
        if (frictionlessActive || frictionlessMonitoring) return;
        if (!FrictionlessSettings.enabled(context)) return;
        frictionlessMonitoring = true;
        frictionlessLocked = false;
        long now = System.currentTimeMillis();
        frictionlessStartAt = now;
        frictionlessLastAt = now;
        frictionlessLastOffset = list.computeVerticalScrollOffset();
        frictionlessSpeed = 0;
        frictionlessLoadAttempts = 0;
        previewHidden(true);
        if (previewEngine != null) previewEngine.pause();
        main.removeCallbacks(monitorTick);
        main.postDelayed(monitorTick, 40);
    }

    private void monitorFrictionless() {
        if (!frictionlessMonitoring) return;
        if (!FrictionlessSettings.enabled(context)) {
            stopFrictionless(true);
            return;
        }
        long now = System.currentTimeMillis();
        long elapsed = now - frictionlessLastAt;
        int offset = list.computeVerticalScrollOffset();
        if (elapsed >= 40) {
            float speed = (offset - frictionlessLastOffset) * 1000f / elapsed;
            frictionlessSpeed = speed;
            frictionlessLastOffset = offset;
            frictionlessLastAt = now;
            float target = FrictionlessSettings.cruisePxPerSecond(context);
            if (speed > 0 && speed <= target) {
                lockFrictionless();
                return;
            }
        }
        if (list.getScrollState() == RecyclerView.SCROLL_STATE_IDLE
            || !list.canScrollVertically(1)
            || now - frictionlessStartAt > 2500) {
            stopFrictionless(true);
            return;
        }
        main.postDelayed(monitorTick, 40);
    }

    private void lockFrictionless() {
        frictionlessMonitoring = false;
        frictionlessLocked = true;
        frictionlessActive = true;
        frictionlessLoadAttempts = 0;
        frictionlessRemainder = 0f;
        list.stopScroll();
        frameLastNs = 0;
        Choreographer.getInstance().removeFrameCallback(driveFrame);
        Choreographer.getInstance().postFrameCallback(driveFrame);
    }

    private void driveFrictionless(long frameTimeNanos) {
        if (!frictionlessActive) return;
        if (!FrictionlessSettings.enabled(context)) {
            stopFrictionless(true);
            return;
        }
        if (frameLastNs == 0) {
            frameLastNs = frameTimeNanos;
            Choreographer.getInstance().postFrameCallback(driveFrame);
            return;
        }
        float dt = Math.min(0.1f,
            Math.max(0f, (frameTimeNanos - frameLastNs) / 1_000_000_000f));
        frameLastNs = frameTimeNanos;
        if (dt <= 0) {
            Choreographer.getInstance().postFrameCallback(driveFrame);
            return;
        }
        if (!list.canScrollVertically(1)) {
            frictionlessRemainder = 0f;
            if (!deferredRows.isEmpty()) {
                List<VideoItem> rows = new ArrayList<>(deferredRows);
                deferredRows.clear();
                adapter.append(rows);
                frictionlessLoadAttempts = 0;
                Choreographer.getInstance().postFrameCallback(driveFrame);
                return;
            }
            if (hasMore) {
                if (!loading) {
                    if (frictionlessLoadAttempts < 2) {
                        frictionlessLoadAttempts += 1;
                        load(false, true);
                    } else {
                        stopFrictionless(true);
                        return;
                    }
                }
                // Keep cruising while the next page is in flight. The new
                // rows extend the feed and the same frame callback continues.
                Choreographer.getInstance().postFrameCallback(driveFrame);
                return;
            }
            stopFrictionless(true);
            return;
        }
        frictionlessLoadAttempts = 0;
        frictionlessRemainder += FrictionlessSettings.cruisePxPerSecond(context) * dt;
        int delta = (int) frictionlessRemainder;
        if (delta > 0) {
            frictionlessRemainder -= delta;
            list.scrollBy(0, delta);
        }
        Choreographer.getInstance().postFrameCallback(driveFrame);
    }

    private void stopFrictionless(boolean restartPreview) {
        boolean wasActive = frictionlessActive || frictionlessMonitoring
            || frictionlessPending;
        frictionlessActive = false;
        frictionlessMonitoring = false;
        frictionlessPending = false;
        frictionlessLocked = false;
        frictionlessSpeed = 0;
        frictionlessLoadAttempts = 0;
        frictionlessRemainder = 0f;
        main.removeCallbacks(monitorTick);
        Choreographer.getInstance().removeFrameCallback(driveFrame);
        if (wasActive) {
            main.postDelayed(this::flushDeferredRows, 180);
            if (restartPreview) main.postDelayed(this::maybeLoadMore, 260);
        }
        if (wasActive && restartPreview) schedulePreview();
    }

    private boolean isFrictionless() {
        return frictionlessActive || frictionlessMonitoring || frictionlessPending;
    }

    private void maybeLoadMore() {
        if (immersiveMode) return;
        if (adapter == null || layoutManager == null) return;
        if (touching || isFeedMoving() || !deferredRows.isEmpty()) return;
        if (layoutManager.findLastVisibleItemPosition() >= adapter.getItemCount() - 3) {
            load(false);
        }
    }

    private void flushDeferredRows() {
        if (deferredRows.isEmpty()) return;
        if (touching || isFeedMoving()) {
            main.postDelayed(this::flushDeferredRows, 220);
            return;
        }
        List<VideoItem> rows = new ArrayList<>(deferredRows);
        deferredRows.clear();
        adapter.append(rows);
        items.addAll(rows);
        syncImmersive();
        if (!immersiveMode) schedulePreview();
        maybeLoadMore();
    }

    private void syncImmersive() {
        if (immersive != null) immersive.setItems(new ArrayList<>(items));
    }

    boolean isImmersiveMode() {
        return immersiveMode;
    }

    boolean canAdoptImmersiveHandback(String bvid) {
        return immersiveMode && immersive != null && immersive.isCurrentBvid(bvid);
    }

    void adoptImmersiveHandback(ImmersiveFeedView.Handoff handoff) {
        if (immersive != null) immersive.adoptPlayerHandback(handoff);
        else if (handoff != null && handoff.engine != null) handoff.engine.release();
    }

    private boolean isFeedMoving() {
        return frictionlessActive || frictionlessMonitoring || frictionlessPending
            || (list != null && list.getScrollState() != RecyclerView.SCROLL_STATE_IDLE);
    }

    boolean canOpenCard() {
        return !suppressCardTapForTouch && !isFeedMoving()
            && System.currentTimeMillis() >= suppressCardTapUntil;
    }

    void onResumeFeed() {
        if (immersiveMode) {
            if (immersive != null) immersive.resume();
            return;
        }
        schedulePreview();
    }

    void onPauseFeed() {
        if (immersiveMode && immersive != null) {
            immersive.pause();
            return;
        }
        if (previewEngine != null) previewEngine.pause();
    }

    void destroy() {
        stopFrictionless(false);
        deferredRows.clear();
        previewToken += 1;
        previewPosition = -1;
        main.removeCallbacksAndMessages(null);
        pool.shutdownNow();
        if (previewEngine != null) {
            previewEngine.release();
            previewEngine = null;
        }
        if (searchView != null) {
            searchView.destroy();
        }
        if (immersive != null) {
            immersive.destroy();
            immersive = null;
        }
    }

    boolean isSearchOpen() {
        return searchOpen;
    }

    boolean isGrid() {
        return grid;
    }

    void applyFeedLayoutMode(int mode) {
        int safe = Math.max(HomeFeedLayout.LIST,
            Math.min(HomeFeedLayout.IMMERSIVE, mode));
        boolean nextGrid = safe == HomeFeedLayout.GRID;
        boolean nextImmersive = safe == HomeFeedLayout.IMMERSIVE;
        HomeFeedLayout.setMode(context, safe);
        if (grid == nextGrid && immersiveMode == nextImmersive) return;
        grid = nextGrid;
        immersiveMode = nextImmersive;
        if (host != null) host.onImmersiveChanged(nextImmersive);

        stopFrictionless(false);
        previewHidden(true);
        previewPosition = -1;
        if (previewEngine != null) previewEngine.pause();
        if (previewEngine != null && previewEngine.view().getParent() instanceof ViewGroup) {
            ((ViewGroup) previewEngine.view().getParent()).removeView(previewEngine.view());
        }

        // Switching the home presentation is a fresh feed: drop the old list,
        // reset paging, and load page one again from the top.
        items.clear();
        deferredRows.clear();
        adapter.setItems(new ArrayList<>());
        if (immersive != null) immersive.stop();

        if (immersiveMode) {
            // Douyin mode owns a fixed chrome: the bottom toolbar never follows
            // the vertical swipe, so show it whenever this layout opens.
            if (toolbarHidden) {
                toolbarHidden = false;
                if (host != null) host.onToolbarHidden(false);
            }
            list.setVisibility(GONE);
            topBlur.setVisibility(GONE);
            topFade.setVisibility(GONE);
            if (immersive != null) {
                immersive.setVisibility(VISIBLE);
                immersive.setItems(new ArrayList<>());
                immersive.start();
            }
        } else {
            if (immersive != null) immersive.setVisibility(GONE);
            if (toolbarHidden) {
                toolbarHidden = false;
                if (host != null) host.onToolbarHidden(false);
            }
            list.setVisibility(VISIBLE);
            topBlur.setVisibility(VISIBLE);
            topFade.setVisibility(VISIBLE);
            layoutManager = grid ? new GridLayoutManager(context, 2)
                : new LinearLayoutManager(context);
            list.setLayoutManager(layoutManager);
            list.setPadding(grid ? NativeTheme.dp(context, 10) : 0, statusBar(),
                grid ? NativeTheme.dp(context, 10) : 0,
                NativeTheme.dp(context, 104) + bottomInset());
            list.scrollToPosition(0);
        }
        loading = false;
        load(true);
    }

    void setGrid(boolean value) {
        applyFeedLayoutMode(value ? HomeFeedLayout.GRID : HomeFeedLayout.LIST);
    }

    void closeSearchFromHost() {
        closeSearch(true);
    }

    private final class CardAdapter extends RecyclerView.Adapter<CardHolder> {
        private final List<VideoItem> items = new ArrayList<>();

        void setItems(List<VideoItem> values) {
            items.clear();
            if (values != null) items.addAll(values);
            notifyDataSetChanged();
        }

        void append(List<VideoItem> values) {
            if (values == null || values.isEmpty()) return;
            int start = items.size();
            items.addAll(values);
            notifyItemRangeInserted(start, values.size());
        }

        @NonNull
        @Override
        public CardHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (grid) {
                HomeGridCardView card = new HomeGridCardView(context);
                int margin = NativeTheme.dp(context, 4);
                RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
                params.setMargins(margin, 0, margin, NativeTheme.dp(context, 8));
                card.setLayoutParams(params);
                return new CardHolder(null, card);
            }
            HomeCardView card = new HomeCardView(context);
            RecyclerView.LayoutParams params = new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = NativeTheme.dp(context, 14);
            card.setLayoutParams(params);
            return new CardHolder(card, null);
        }

        @Override
        public void onBindViewHolder(@NonNull CardHolder holder, int position) {
            VideoItem item = items.get(position);
            if (grid && holder.gridCard != null) {
                holder.gridCard.setItem(item, () -> {
                    if (!canOpenCard()) return;
                    host.onOpenPlayer(item, holder.gridCard.mediaHost(), null);
                });
            } else if (holder.card != null) {
                holder.card.setItem(item,
                    () -> {
                        if (!canOpenCard()) return;
                        host.onOpenProfile(item.mid);
                    },
                    () -> {
                        if (!canOpenCard()) return;
                        host.onOpenPlayer(item, holder.card.mediaHost(), null);
                    });
            }
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        @Override
        public int getItemViewType(int position) {
            return grid ? 1 : 0;
        }
    }

    static final class CardHolder extends RecyclerView.ViewHolder {
        final HomeCardView card;
        final HomeGridCardView gridCard;

        CardHolder(HomeCardView card, HomeGridCardView gridCard) {
            super(card != null ? card : gridCard);
            this.card = card;
            this.gridCard = gridCard;
        }
    }
}
