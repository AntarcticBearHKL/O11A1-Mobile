package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CircleCrop;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Full-page, autoplaying home feed with a TikTok-style pager. */
final class ImmersiveFeedView extends FrameLayout {
    interface Listener {
        void onOpen(VideoItem item, View source, Handoff handoff);
        void onProfile(long mid);
        void onNeedMore();
        void onToolbarHidden(boolean hidden);
    }

    private static final int MEDIA_PRELOAD_AHEAD = 2;

    /** The playing page handed to the full player so the animation is seamless. */
    static final class Handoff {
        VideoEngine engine;
        String bvid = "";
        String qualityLabel = "";
        int quality = 16;
        long cid = 0;
        int[] availableQn = new int[0];
        long positionMs = 0;
        long durationMs = 0;
    }

    private static final class Preload {
        final VideoEngine engine;
        final JSONObject source;

        Preload(VideoEngine engine, JSONObject source) {
            this.engine = engine;
            this.source = source;
        }
    }

    private final BiliApi api;
    private final CookieStore cookies;
    private final Listener listener;
    private final RecyclerView list;
    private final LinearLayoutManager layoutManager;
    private final Adapter adapter;
    private final List<VideoItem> items = new ArrayList<>();
    private final Map<String, JSONObject> prefetched = new ConcurrentHashMap<>();
    private final Map<String, Preload> preloads = new java.util.LinkedHashMap<>();
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private VideoEngine engine;
    private View playerView;
    private DanmakuView danmaku;
    private long lastProgressSaveAt = 0;
    private String currentQualityLabel = "";
    private int currentQuality = 16;
    private int[] currentAvailableQn = new int[0];
    private long currentCid = 0;
    private int currentIndex = -1;
    private int token = 0;
    private boolean active = false;
    private boolean suspended = false;
    private boolean moreRequested = false;

    ImmersiveFeedView(Context context, BiliApi api, CookieStore cookies,
                      Listener listener) {
        super(context);
        this.api = api;
        this.cookies = cookies;
        this.listener = listener;
        setBackgroundColor(Color.BLACK);
        setClipChildren(true);

        list = new RecyclerView(context);
        list.setLayoutManager(layoutManager = new LinearLayoutManager(context));
        list.setHasFixedSize(true);
        list.setClipToPadding(false);
        list.setOverScrollMode(OVER_SCROLL_NEVER);
        list.setItemViewCacheSize(3);
        adapter = new Adapter();
        list.setAdapter(adapter);
        new PagerSnapHelper().attachToRecyclerView(list);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                // Douyin mode keeps the home toolbar fixed; vertical swipes only
                // change the playing page and never hide/show the toolbar.
                maybeNeedMore();
            }

            @Override public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int state) {
                if (state == RecyclerView.SCROLL_STATE_DRAGGING) {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
                } else if (state == RecyclerView.SCROLL_STATE_IDLE) {
                    activate(currentPosition());
                }
            }
        });
        addView(list, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
    }

    void setItems(List<VideoItem> values) {
        List<VideoItem> next = values == null ? new ArrayList<>() : values;
        int old = items.size();
        boolean reset = old == 0 || next.size() < old || firstChanged(next);
        items.clear();
        items.addAll(next);
        if (reset) {
            token += 1;
            if (engine != null) engine.pause();
            releasePreloads();
            removePlayer();
            currentIndex = -1;
            adapter.notifyDataSetChanged();
            list.scrollToPosition(0);
        } else if (items.size() > old) {
            for (int i = 0; i < old; i += 1) adapter.notifyItemChanged(i);
            adapter.notifyItemRangeInserted(old, items.size() - old);
        } else {
            for (int i = 0; i < old; i += 1) adapter.notifyItemChanged(i);
        }
        moreRequested = false;
        if (active && !items.isEmpty() && currentIndex < 0) {
            post(() -> activate(0));
        }
    }

    private boolean firstChanged(List<VideoItem> next) {
        if (items.isEmpty() || next.isEmpty()) return true;
        return !items.get(0).bvid.equals(next.get(0).bvid);
    }

    void start() {
        active = true;
        suspended = false;
        if (!items.isEmpty()) {
            int index = currentIndex >= 0 ? currentIndex : 0;
            post(() -> activate(index));
        }
    }

    void pause() {
        suspended = true;
        saveCurrentProgress();
        if (engine != null) engine.pause();
        if (danmaku != null) danmaku.setPlaying(false, 0);
    }

    void resume() {
        if (!active) return;
        suspended = false;
        if (engine != null && currentIndex >= 0 && playerView != null
            && playerView.getParent() != null) {
            engine.play();
        } else if (!items.isEmpty()) {
            post(() -> activate(currentIndex >= 0 ? currentIndex : 0));
        }
    }

    void stop() {
        saveCurrentProgress();
        suspended = true;
        currentIndex = -1;
        token += 1;
        if (engine != null) engine.pause();
        releasePreloads();
        removePlayer();
        if (list != null) list.scrollToPosition(0);
    }

    boolean isScrolling() {
        return list != null && list.getScrollState() != RecyclerView.SCROLL_STATE_IDLE;
    }

    void destroy() {
        saveCurrentProgress();
        token += 1;
        main.removeCallbacksAndMessages(null);
        pool.shutdownNow();
        releasePreloads();
        if (engine != null) {
            engine.release();
            engine = null;
        }
        if (danmaku != null) {
            if (danmaku.getParent() instanceof ViewGroup) {
                ((ViewGroup) danmaku.getParent()).removeView(danmaku);
            }
            danmaku.destroy();
            danmaku = null;
        }
        playerView = null;
    }

    private int currentPosition() {
        int first = layoutManager.findFirstVisibleItemPosition();
        if (first == RecyclerView.NO_POSITION) return currentIndex;
        View child = layoutManager.findViewByPosition(first);
        if (child == null) return first;
        int top = child.getTop();
        int height = Math.max(1, child.getHeight());
        if (top < -height / 2) return Math.min(items.size() - 1, first + 1);
        return first;
    }

    private void maybeNeedMore() {
        if (moreRequested || items.isEmpty()) return;
        int index = currentPosition();
        if (index >= items.size() - 3) {
            moreRequested = true;
            if (listener != null) listener.onNeedMore();
        }
    }

    private void togglePlayback() {
        if (engine == null) return;
        if (engine.isPlaying()) engine.pause(); else engine.play();
        if (danmaku != null) {
            danmaku.setPlaying(
                engine.isPlaying(), engine.player().getCurrentPosition());
        }
        View child = layoutManager.findViewByPosition(currentIndex);
        if (child instanceof ImmersivePageView) {
            ((ImmersivePageView) child).setPaused(!engine.isPlaying());
        }
        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
    }

    private void activate(int index) {
        if (!active || suspended || index < 0 || index >= items.size()) return;
        if (index == currentIndex && engine != null && engine.isPlaying()) return;
        saveCurrentProgress();
        currentIndex = index;
        token += 1;
        final int requestToken = token;
        if (engine != null) engine.pause();
        removePlayer();

        View child = layoutManager.findViewByPosition(index);
        if (!(child instanceof ImmersivePageView)) return;
        final ImmersivePageView page = (ImmersivePageView) child;
        final VideoItem item = items.get(index);
        page.setPaused(false);
        page.showLoading();
        page.prepareActions();

        String key = prefetchKey(item);
        JSONObject cached = prefetched.remove(key);
        if (cached != null) {
            play(page, item, cached);
            prefetch(index + 1, 3);
            return;
        }
        pool.execute(() -> {
            JSONObject value = item.bvid.isEmpty() ? null
                : api.playQuality(item.bvid, item.cid,
                    NativeTheme.previewQuality(getContext()));
            main.post(() -> {
                if (requestToken != token) return;
                if (value == null || !value.optBoolean("ok", false)
                    || value.optString("url", "").isEmpty()) {
                    page.hideLoading();
                    return;
                }
                play(page, item, value);
                prefetch(index + 1, 3);
            });
        });
    }

    private Handoff takeHandoff(ImmersivePageView page) {
        if (engine == null || playerView == null) return null;
        if (playerView.getParent() != page.mediaHost()) return null;
        if (currentIndex < 0 || currentIndex >= items.size()) return null;
        saveCurrentProgress();
        Handoff handoff = new Handoff();
        handoff.engine = engine;
        handoff.bvid = items.get(currentIndex).bvid;
        handoff.qualityLabel = currentQualityLabel;
        handoff.quality = currentQuality;
        handoff.availableQn = currentAvailableQn;
        handoff.cid = currentCid > 0 ? currentCid
            : items.get(currentIndex).cid;
        handoff.positionMs = Math.max(0, engine.player().getCurrentPosition());
        handoff.durationMs = Math.max(0, engine.player().getDuration());
        if (playerView.getParent() instanceof ViewGroup) {
            ((ViewGroup) playerView.getParent()).removeView(playerView);
        }
        if (danmaku != null) {
            danmaku.setPlaying(false, 0);
            if (danmaku.getParent() instanceof ViewGroup) {
                ((ViewGroup) danmaku.getParent()).removeView(danmaku);
            }
        }
        engine.setListener(null);
        engine.adoptAsPlayer();
        engine = null;
        playerView = null;
        return handoff;
    }

    boolean isCurrentBvid(String bvid) {
        VideoItem item = currentItem();
        return item != null && item.bvid != null && item.bvid.equals(bvid);
    }

    void adoptPlayerHandback(Handoff handoff) {
        if (handoff == null || handoff.engine == null) return;
        if (!active || !isCurrentBvid(handoff.bvid)) {
            handoff.engine.release();
            return;
        }
        suspended = false;
        engine = handoff.engine;
        VideoItem item = items.get(currentIndex);
        currentCid = handoff.cid > 0 ? handoff.cid : item.cid;
        if (currentCid > 0) item.cid = currentCid;
        currentQualityLabel = handoff.qualityLabel;
        currentQuality = handoff.quality;
        ensureDanmaku();
        playerView = engine.view();
        playerView.setClickable(false);
        playerView.setFocusable(false);
        engine.setFitMode();
        engine.player().setRepeatMode(
            androidx.media3.common.Player.REPEAT_MODE_ONE);
        bindEngine(engine);

        View child = layoutManager.findViewByPosition(currentIndex);
        if (!(child instanceof ImmersivePageView)) {
            engine.release();
            return;
        }
        ImmersivePageView page = (ImmersivePageView) child;
        if (playerView.getParent() instanceof ViewGroup) {
            ((ViewGroup) playerView.getParent()).removeView(playerView);
        }
        page.mediaHost().addView(playerView, feedVideoParams(page));
        playerView.setAlpha(1f);
        playerView.setVisibility(View.VISIBLE);

        if (danmaku.getParent() instanceof ViewGroup) {
            ((ViewGroup) danmaku.getParent()).removeView(danmaku);
        }
        page.mediaHost().addView(danmaku, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        danmaku.bringToFront();
        loadFeedDanmaku(item, currentCid);
        danmaku.setPlaying(true, engine.player().getCurrentPosition());

        engine.play();
        page.hideLoading();
        page.setPaused(false);
        page.prepareActions();
        lastProgressSaveAt = System.currentTimeMillis();
    }

    /** Center the video at its natural 16:9 frame so the blurred poster shows
     *  around it instead of the player's black letterbox. */
    private FrameLayout.LayoutParams feedVideoParams(ImmersivePageView page) {
        int width = page.getWidth();
        if (width <= 0) width = getWidth();
        if (width <= 0) width = getResources().getDisplayMetrics().widthPixels;
        int height = Math.max(1, Math.round(width * 9f / 16f));
        return new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, height, Gravity.CENTER);
    }

    private void play(ImmersivePageView page, VideoItem item, JSONObject value) {
        String url = value.optString("url", "");
        String backup = value.optString("backup", "");
        if (url.isEmpty()) {
            page.hideLoading();
            return;
        }
        String audio = value.optString("audio", "");
        String audioBackup = value.optString("audioBackup", "");
        currentQualityLabel = value.optString("qualityLabel", "");
        currentQuality = value.optInt("quality", currentQuality);
        if (currentQuality > 0) NativeTheme.setEffectiveQuality(currentQuality);
        JSONArray qnRows = value.optJSONArray("availableQn");
        if (qnRows != null && qnRows.length() > 0) {
            currentAvailableQn = new int[qnRows.length()];
            for (int i = 0; i < qnRows.length(); i += 1) {
                currentAvailableQn[i] = qnRows.optInt(i, 0);
            }
        }
        currentCid = value.optLong("cid", item.cid);
        if (currentCid > 0) item.cid = currentCid;
        Preload preloaded = takePreload(item);
        if (preloaded != null) {
            if (engine != null && engine != preloaded.engine) {
                engine.setListener(null);
                engine.pause();
                engine.release();
            }
            engine = preloaded.engine;
            playerView = engine.view();
            engine.setFitMode();
            engine.setMuted(false);
            bindEngine(engine);
        } else {
            ensureEngine();
        }
        if (playerView.getParent() instanceof ViewGroup) {
            ((ViewGroup) playerView.getParent()).removeView(playerView);
        }
        page.mediaHost().addView(playerView, feedVideoParams(page));
        playerView.setAlpha(0f);
        playerView.setVisibility(View.INVISIBLE);
        page.attachPlayer(playerView);
        ensureDanmaku();
        if (danmaku.getParent() instanceof ViewGroup) {
            ((ViewGroup) danmaku.getParent()).removeView(danmaku);
        }
        page.mediaHost().addView(danmaku, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        danmaku.bringToFront();
        loadFeedDanmaku(item, currentCid);
        if (preloaded != null) {
            engine.play();
            // A preloaded player may have rendered its first frame before
            // the listener was attached. Reveal it even without a new
            // onFirstFrame callback.
            final VideoEngine adopted = engine;
            main.postDelayed(() -> {
                if (engine == adopted && playerView != null
                    && playerView.getAlpha() < 1f) {
                    playerView.setAlpha(1f);
                    playerView.setVisibility(View.VISIBLE);
                    page.hideLoading();
                }
            }, 160L);
        } else {
            engine.load(url, backup, audio, audioBackup, true, false, true,
                resumeStartMs(item));
        }
    }

    private void ensureEngine() {
        if (engine != null) return;
        engine = new VideoEngine(getContext(), cookies, true);
        engine.setFitMode();
        playerView = engine.view();
        playerView.setClickable(false);
        playerView.setFocusable(false);
        bindEngine(engine);
    }

    private void bindEngine(VideoEngine value) {
        value.setListener(new VideoEngine.Listener() {
            @Override public void onProgress(long positionMs, long durationMs, boolean playing) {
                if (danmaku != null) danmaku.setPlaying(playing, positionMs);
                if (playing && positionMs >= 3000) {
                    long now = System.currentTimeMillis();
                    if (now - lastProgressSaveAt >= 5000) {
                        lastProgressSaveAt = now;
                        VideoItem item = currentItem();
                        if (item != null && !item.bvid.isEmpty()) {
                            WatchStore.save(item.bvid, positionMs, durationMs);
                        }
                    }
                }
            }

            @Override public void onReady() {}

            @Override public void onFirstFrame() {
                if (playerView == null) return;
                playerView.setAlpha(1f);
                playerView.setVisibility(View.VISIBLE);
                View child = layoutManager.findViewByPosition(currentIndex);
                if (child instanceof ImmersivePageView) {
                    ((ImmersivePageView) child).hideLoading();
                }
            }

            @Override public void onError(String message) {
                if (danmaku != null) danmaku.setPlaying(false, 0);
                if (playerView == null) return;
                playerView.setAlpha(0f);
                playerView.setVisibility(View.INVISIBLE);
                View child = layoutManager.findViewByPosition(currentIndex);
                if (child instanceof ImmersivePageView) {
                    ((ImmersivePageView) child).hideLoading();
                }
            }
        });
    }

    private void removePlayer() {
        if (playerView != null && playerView.getParent() instanceof ViewGroup) {
            ((ViewGroup) playerView.getParent()).removeView(playerView);
        }
        if (danmaku != null) {
            danmaku.setPlaying(false, 0);
            if (danmaku.getParent() instanceof ViewGroup) {
                ((ViewGroup) danmaku.getParent()).removeView(danmaku);
            }
            danmaku.load(0);
        }
    }

    private void ensureDanmaku() {
        if (danmaku != null) return;
        danmaku = new DanmakuView(getContext(), api, new BiliExtras(cookies, api));
    }

    private VideoItem currentItem() {
        return currentIndex >= 0 && currentIndex < items.size()
            ? items.get(currentIndex) : null;
    }

    private long resumeStartMs(VideoItem item) {
        long seconds = Math.max(WatchStore.position(item.bvid), item.progressSec);
        if (item.durationSec > 0 && seconds >= item.durationSec - 3) return 0;
        return Math.max(0, seconds) * 1000L;
    }

    private void saveCurrentProgress() {
        if (engine == null) return;
        VideoItem item = currentItem();
        if (item == null || item.bvid.isEmpty()) return;
        long position = engine.player().getCurrentPosition();
        long duration = engine.player().getDuration();
        if (position >= 3000) WatchStore.save(item.bvid, position, duration);
    }

    private void loadFeedDanmaku(VideoItem item, long cid) {
        ensureDanmaku();
        if (cid > 0) {
            danmaku.load(cid);
            return;
        }
        final String bvid = item.bvid == null ? "" : item.bvid;
        if (bvid.isEmpty()) return;
        final int index = currentIndex;
        pool.execute(() -> {
            long resolved = api.resolveCid(bvid);
            main.post(() -> {
                if (destroyedOrStale(index, bvid) || resolved <= 0) return;
                if (currentIndex >= 0 && currentIndex < items.size()) {
                    items.get(currentIndex).cid = resolved;
                }
                if (danmaku != null) danmaku.load(resolved);
            });
        });
    }

    private boolean destroyedOrStale(int index, String bvid) {
        if (index != currentIndex || currentIndex < 0
            || currentIndex >= items.size()) return true;
        VideoItem item = items.get(currentIndex);
        return item.bvid == null || !item.bvid.equals(bvid);
    }

    private void prefetch(int start, int count) {
        for (int i = start; i < Math.min(items.size(), start + count); i += 1) {
            VideoItem item = items.get(i);
            if (!item.pic.isEmpty()) {
                Glide.with(this).load(item.pic).preload();
            }
            String key = prefetchKey(item);
            if (item.bvid.isEmpty()) continue;
            final boolean media = i - start < MEDIA_PRELOAD_AHEAD;
            JSONObject cached = prefetched.get(key);
            if (cached != null) {
                if (media) main.post(() -> preloadMedia(item, cached));
                continue;
            }
            final int preferredQn = NativeTheme.previewQuality(getContext());
            pool.execute(() -> {
                JSONObject value = api.playQuality(item.bvid, item.cid, preferredQn);
                if (value != null && value.optBoolean("ok", false)
                    && !value.optString("url", "").isEmpty()) {
                    prefetched.put(key, value);
                    if (media) main.post(() -> preloadMedia(item, value));
                }
            });
        }
    }

    /** Prepare the next couple of pages so a swipe starts from a warm player. */
    private void preloadMedia(VideoItem item, JSONObject value) {
        if (!active || suspended || item.bvid.isEmpty()) return;
        int index = items.indexOf(item);
        if (index <= currentIndex || index > currentIndex + MEDIA_PRELOAD_AHEAD) return;
        String key = prefetchKey(item);
        if (preloads.containsKey(key)) return;
        String url = value.optString("url", "");
        if (url.isEmpty()) return;
        VideoEngine preload = new VideoEngine(getContext(), cookies, true);
        preload.setFitMode();
        preload.load(
            url,
            value.optString("backup", ""),
            value.optString("audio", ""),
            value.optString("audioBackup", ""),
            false,
            true,
            true,
            resumeStartMs(item));
        preloads.put(key, new Preload(preload, value));
        trimPreloads();
    }

    private void trimPreloads() {
        if (preloads.size() <= MEDIA_PRELOAD_AHEAD) return;
        java.util.Set<String> keep = new java.util.HashSet<>();
        for (int i = currentIndex + 1;
             i <= currentIndex + MEDIA_PRELOAD_AHEAD && i < items.size(); i += 1) {
            keep.add(prefetchKey(items.get(i)));
        }
        java.util.Iterator<Map.Entry<String, Preload>> iterator =
            preloads.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Preload> entry = iterator.next();
            if (!keep.contains(entry.getKey())) {
                entry.getValue().engine.release();
                iterator.remove();
            }
        }
    }

    private void releasePreloads() {
        for (Preload preload : preloads.values()) {
            preload.engine.release();
        }
        preloads.clear();
    }

    private Preload takePreload(VideoItem item) {
        if (item == null) return null;
        Preload preload = preloads.remove(prefetchKey(item));
        if (preload == null) return null;
        if (preload.engine.player().getPlayerError() != null) {
            preload.engine.release();
            return null;
        }
        return preload;
    }

    private static String key(VideoItem item) {
        return item.bvid + ":" + item.cid;
    }

    private String prefetchKey(VideoItem item) {
        return key(item) + ":" + NativeTheme.previewQuality(getContext());
    }

    private final class Adapter extends RecyclerView.Adapter<Adapter.Holder> {
        @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ImmersivePageView page =
                new ImmersivePageView(parent.getContext(), api, cookies);
            page.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return new Holder(page);
        }

        @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
            VideoItem item = items.get(position);
            holder.page.bind(item);
            holder.page.setPageTapActions(() -> {
                if (listener != null) {
                    listener.onOpen(item, holder.page, takeHandoff(holder.page));
                }
            }, ImmersiveFeedView.this::togglePlayback);
            holder.page.avatarView().setOnClickListener(v -> {
                if (item.mid > 0 && listener != null) listener.onProfile(item.mid);
            });
        }

        @Override public int getItemCount() {
            return items.size();
        }

        final class Holder extends RecyclerView.ViewHolder {
            final ImmersivePageView page;
            Holder(ImmersivePageView page) {
                super(page);
                this.page = page;
            }
        }
    }

    /** One full-screen video page with the right-side creator rail. */
    static final class ImmersivePageView extends FrameLayout
        implements FavoriteFolderDrawer.Host {
        private final BiliApi api;
        private final BiliExtras extras;
        private final Handler main = new Handler(Looper.getMainLooper());
        private final ImageView backdrop;
        private final View backdropScrim;
        private final ImageView cover;
        private final FrameLayout mediaHost;
        private final ProgressBar loading;
        private final TextView title;
        private final TextView playCount;
        private final FrameLayout avatarBox;
        private final ImageView avatar;
        private final TextView owner;
        private final LinearLayout rail;
        private final ImageView likeIcon;
        private final CoinStateView coinIcon;
        private final ImageView favoriteIcon;
        private final TextView likeValue;
        private final TextView coinValue;
        private final TextView favoriteValue;
        private final ImageView pauseGlyph;
        private final GestureDetector pageGestureDetector;
        private Runnable onPageTap;
        private Runnable onPageDoubleTap;
        private LinearLayout likeGroup;
        private LinearLayout coinGroup;
        private LinearLayout favoriteGroup;
        private VideoItem currentItem;
        private long actionAid = 0;
        private boolean liked = false;
        private boolean faved = false;
        private int userCoins = 0;
        private long likeCount = 0;
        private long coinCount = 0;
        private long favoriteCount = 0;
        private boolean likeRequesting = false;
        private boolean coinRequesting = false;
        private boolean actionStateLoading = false;
        private boolean actionStateLoaded = false;
        private int actionRevision = 0;
        private FavoriteFolderDrawer favoriteDrawer;
        private final List<FavoriteFolder> favoriteFolders = new ArrayList<>();

        ImmersivePageView(Context context, BiliApi api, CookieStore cookies) {
            super(context);
            this.api = api;
            this.extras = new BiliExtras(cookies, api);
            setBackgroundColor(Color.BLACK);
            setClickable(true);
            pageGestureDetector = new GestureDetector(context,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onSingleTapConfirmed(MotionEvent e) {
                        if (onPageTap != null) onPageTap.run();
                        return true;
                    }

                    @Override public boolean onDoubleTap(MotionEvent e) {
                        if (onPageDoubleTap != null) onPageDoubleTap.run();
                        return true;
                    }
                });
            setOnTouchListener((v, event) -> {
                pageGestureDetector.onTouchEvent(event);
                return true;
            });
            int nav = navigationBar(context);

            backdrop = new ImageView(context);
            backdrop.setScaleType(ImageView.ScaleType.CENTER_CROP);
            if (Build.VERSION.SDK_INT >= 31) {
                backdrop.setRenderEffect(RenderEffect.createBlurEffect(
                    NativeTheme.dp(context, 28), NativeTheme.dp(context, 28),
                    Shader.TileMode.CLAMP));
            }
            addView(backdrop, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

            backdropScrim = new View(context);
            backdropScrim.setBackgroundColor(0x66000000);
            addView(backdropScrim, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

            cover = new ImageView(context);
            cover.setScaleType(ImageView.ScaleType.FIT_CENTER);
            addView(cover, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

            mediaHost = new FrameLayout(context);
            addView(mediaHost, new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

            View topShade = new View(context);
            topShade.setBackground(new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x66000000, 0x00000000}));
            addView(topShade, new LayoutParams(
                LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 160)));

            View bottomShade = new View(context);
            GradientDrawable shade = new GradientDrawable(
                GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0xD9000000, 0x00000000});
            bottomShade.setBackground(shade);
            LayoutParams shadeParams = new LayoutParams(
                LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 360));
            shadeParams.gravity = Gravity.BOTTOM;
            addView(bottomShade, shadeParams);

            loading = new ProgressBar(context);
            loading.setIndeterminate(true);
            LayoutParams loadingParams = new LayoutParams(
                NativeTheme.dp(context, 36), NativeTheme.dp(context, 36));
            loadingParams.gravity = Gravity.CENTER;
            addView(loading, loadingParams);

            title = new TextView(context);
            title.setTextColor(Color.WHITE);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
            title.setTypeface(NativeTheme.titleTypeface());
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setLineSpacing(0, 1.08f);
            title.setShadowLayer(NativeTheme.dp(context, 6), 0, 1, 0xB3000000);
            LayoutParams titleParams = new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            titleParams.gravity = Gravity.BOTTOM;
            titleParams.leftMargin = NativeTheme.dp(context, 16);
            titleParams.rightMargin = NativeTheme.dp(context, 16);
            titleParams.bottomMargin = NativeTheme.dp(context, 146) + nav;
            addView(title, titleParams);

            playCount = new TextView(context);
            playCount.setTextColor(0xE6FFFFFF);
            playCount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            playCount.setTypeface(NativeTheme.numberTypeface());
            playCount.setShadowLayer(NativeTheme.dp(context, 4), 0, 1, 0xB3000000);
            LayoutParams metaParams = new LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            metaParams.gravity = Gravity.BOTTOM;
            metaParams.leftMargin = NativeTheme.dp(context, 16);
            metaParams.bottomMargin = NativeTheme.dp(context, 122) + nav;
            addView(playCount, metaParams);

            owner = new TextView(context);
            owner.setTextColor(Color.WHITE);
            owner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            owner.setTypeface(NativeTheme.titleTypeface());
            owner.setGravity(Gravity.START);
            owner.setSingleLine(true);
            owner.setEllipsize(TextUtils.TruncateAt.END);
            owner.setShadowLayer(NativeTheme.dp(context, 4), 0, 1, 0xB3000000);
            LayoutParams ownerPageParams = new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            ownerPageParams.gravity = Gravity.BOTTOM;
            ownerPageParams.leftMargin = NativeTheme.dp(context, 16);
            ownerPageParams.rightMargin = NativeTheme.dp(context, 94);
            ownerPageParams.bottomMargin = NativeTheme.dp(context, 146) + nav;
            addView(owner, ownerPageParams);

            rail = new LinearLayout(context);
            rail.setOrientation(LinearLayout.VERTICAL);
            rail.setGravity(Gravity.CENTER_HORIZONTAL);
            LayoutParams railParams = new LayoutParams(
                NativeTheme.dp(context, 74), LayoutParams.MATCH_PARENT);
            railParams.gravity = Gravity.TOP | Gravity.END;
            railParams.rightMargin = NativeTheme.dp(context, 10);
            addView(rail, railParams);

            avatarBox = new FrameLayout(context);
            rail.addView(avatarBox, new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 50), NativeTheme.dp(context, 50)));

            avatar = new ImageView(context);
            avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
            avatar.setClipToOutline(true);
            avatar.setBackground(NativeTheme.rounded(0x33FFFFFF, NativeTheme.dp(context, 23)));
            avatarBox.addView(avatar, new FrameLayout.LayoutParams(
                NativeTheme.dp(context, 46), NativeTheme.dp(context, 46), Gravity.CENTER));

            View avatarRing = new View(context);
            GradientDrawable ringBg = new GradientDrawable();
            ringBg.setShape(GradientDrawable.OVAL);
            ringBg.setColor(Color.TRANSPARENT);
            ringBg.setStroke(Math.max(1, Math.round(NativeTheme.dp(context, 1.5f))),
                0xE6FFFFFF);
            avatarRing.setBackground(ringBg);
            avatarRing.setClickable(false);
            avatarBox.addView(avatarRing, new FrameLayout.LayoutParams(
                NativeTheme.dp(context, 50), NativeTheme.dp(context, 50)));

            likeIcon = actionIcon(R.drawable.ic_heart, 0xFFF99FB7);
            coinIcon = new CoinStateView(context);
            favoriteIcon = actionIcon(R.drawable.ic_star, 0xFFFAB080);
            likeValue = actionValue();
            coinValue = actionValue();
            favoriteValue = actionValue();
            LinearLayout likeGroup = actionGroup(likeIcon, likeValue, 30);
            LinearLayout coinGroup = actionGroup(coinIcon, coinValue, 24);
            LinearLayout favGroup = actionGroup(favoriteIcon, favoriteValue, 30);
            this.likeGroup = likeGroup;
            this.coinGroup = coinGroup;
            this.favoriteGroup = favGroup;
            likeGroup.setOnClickListener(v -> toggleLike());
            coinGroup.setOnClickListener(v -> addCoin());
            favGroup.setOnClickListener(v -> toggleFavorite());
            rail.addView(likeGroup, statParams());
            rail.addView(coinGroup, statParams());
            rail.addView(favGroup, statParams());

            pauseGlyph = new ImageView(context);
            pauseGlyph.setImageResource(R.drawable.ic_pause_filled);
            pauseGlyph.setColorFilter(Color.WHITE);
            pauseGlyph.setBackground(NativeTheme.rounded(0x4D000000,
                NativeTheme.dp(context, 32)));
            pauseGlyph.setPadding(NativeTheme.dp(context, 18), NativeTheme.dp(context, 18),
                NativeTheme.dp(context, 18), NativeTheme.dp(context, 18));
            pauseGlyph.setVisibility(GONE);
            LayoutParams glyphParams = new LayoutParams(
                NativeTheme.dp(context, 64), NativeTheme.dp(context, 64));
            glyphParams.gravity = Gravity.CENTER;
            addView(pauseGlyph, glyphParams);
        }

        private ImageView actionIcon(int resource, int tint) {
            ImageView icon = new ImageView(getContext());
            icon.setImageResource(resource);
            icon.setColorFilter(tint);
            icon.setLayoutParams(new LinearLayout.LayoutParams(
                NativeTheme.dp(getContext(), 30), NativeTheme.dp(getContext(), 30)));
            return icon;
        }

        private TextView actionValue() {
            TextView value = new TextView(getContext());
            value.setTextColor(Color.WHITE);
            value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            value.setTypeface(NativeTheme.numberTypeface());
            value.setGravity(Gravity.CENTER);
            value.setShadowLayer(NativeTheme.dp(getContext(), 4), 0, 1, 0xB3000000);
            return value;
        }

        private LinearLayout actionGroup(View icon, TextView value, int side) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.VERTICAL);
            row.setGravity(Gravity.CENTER_HORIZONTAL);
            row.setClickable(true);
            row.addView(icon, new LinearLayout.LayoutParams(
                NativeTheme.dp(getContext(), side), NativeTheme.dp(getContext(), side)));
            row.addView(value, new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            return row;
        }

        private static int navigationBar(Context context) {
            int id = context.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
            return id > 0 ? context.getResources().getDimensionPixelSize(id) : 0;
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            rail.post(this::positionRail);
        }

        private void positionRail() {
            int height = getHeight();
            if (height <= 0) return;
            int lift = Math.round(height * 0.06f);
            // Slightly wider gaps: only the avatar moves up, while the
            // favorite button stays anchored above the title.
            int spacingBoost = Math.round(height * 0.03f);
            int avatarCenterY = height / 2 - lift - spacingBoost;
            int titleTop = title.getTop();
            int titleHeight = title.getHeight();
            if (titleHeight <= 0) {
                titleHeight = Math.max(NativeTheme.dp(getContext(), 24),
                    title.getMeasuredHeight());
                titleTop = height - navigationBar(getContext())
                    - NativeTheme.dp(getContext(), 146) - titleHeight;
            }

            // The rail sits above the full-width title instead of covering its
            // right edge. The whole column is lifted together and every
            // element shares the same horizontal center.
            int favoriteCenterY = titleTop - NativeTheme.dp(getContext(), 10)
                - favoriteGroup.getHeight() / 2 - lift;
            int gap = Math.max(0, (favoriteCenterY - avatarCenterY) / 3);
            placeCenter(avatarBox, avatarCenterY);
            placeCenter(likeGroup, avatarCenterY + gap);
            placeCenter(coinGroup, avatarCenterY + gap * 2);
            placeCenter(favoriteGroup, favoriteCenterY);

            // Username sits just above the title, bottom-left, like Douyin.
            LayoutParams ownerParams = (LayoutParams) owner.getLayoutParams();
            int ownerBottom = height - titleTop + NativeTheme.dp(getContext(), 4);
            if (ownerParams.bottomMargin != ownerBottom) {
                ownerParams.bottomMargin = ownerBottom;
                owner.setLayoutParams(ownerParams);
            }
        }

        private void placeCenter(View child, int centerY) {
            int laidOutCenter = child.getTop() + child.getHeight() / 2;
            child.setTranslationY(centerY - laidOutCenter);
        }

        FrameLayout mediaHost() {
            return mediaHost;
        }

        ImageView avatarView() {
            return avatar;
        }

        void setPageTapActions(Runnable open, Runnable toggle) {
            onPageTap = open;
            onPageDoubleTap = toggle;
        }

        void attachPlayer(View view) {
            view.setAlpha(0f);
            view.setVisibility(View.INVISIBLE);
        }

        void showLoading() {
            loading.setVisibility(VISIBLE);
        }

        void hideLoading() {
            loading.setVisibility(GONE);
        }

        void setPaused(boolean paused) {
            if (pauseGlyph != null) {
                pauseGlyph.setVisibility(paused ? VISIBLE : GONE);
            }
        }

        void bind(VideoItem item) {
            boolean changed = currentItem == null
                || !currentItem.bvid.equals(item.bvid);
            if (changed) {
                currentItem = item;
                actionAid = item.aid;
                liked = false;
                faved = false;
                userCoins = 0;
                likeCount = item.like;
                coinCount = item.coin;
                favoriteCount = item.favorite;
                actionStateLoaded = false;
                actionStateLoading = false;
                actionRevision += 1;
                likeRequesting = false;
                coinRequesting = false;
                favoriteFolders.clear();
            } else if (!actionStateLoaded) {
                likeCount = item.like;
                coinCount = item.coin;
                favoriteCount = item.favorite;
            }
            title.setText(item.title);
            String count = item.playText == null || item.playText.isEmpty()
                ? NativeTheme.count(item.play) : item.playText;
            playCount.setText(count + " 播放");
            owner.setText(item.owner);
            owner.setVisibility(item.owner == null || item.owner.isEmpty()
                ? INVISIBLE : VISIBLE);
            cover.setImageDrawable(null);
            backdrop.setImageDrawable(null);
            if (!item.pic.isEmpty()) {
                Glide.with(this).load(item.pic).fitCenter().into(cover);
                Glide.with(this).load(item.pic).centerCrop().into(backdrop);
            }
            if (item.ownerFace.isEmpty()) {
                Glide.with(this).clear(avatar);
                avatar.setImageDrawable(null);
            } else {
                Glide.with(this).load(item.ownerFace)
                    .transform(new CircleCrop()).into(avatar);
            }
            updateActionUI();
            rail.post(this::positionRail);
        }

        void prepareActions() {
            if (currentItem == null || actionStateLoaded || actionStateLoading
                || currentItem.bvid == null || currentItem.bvid.isEmpty()) return;
            actionStateLoading = true;
            final String bvid = currentItem.bvid;
            final int revision = actionRevision;
            new Thread(() -> {
                JSONObject info = extras.videoInfo(bvid);
                main.post(() -> {
                    actionStateLoading = false;
                    if (currentItem == null || !bvid.equals(currentItem.bvid)
                        || revision != actionRevision) return;
                    if (info == null || !info.optBoolean("ok", false)) return;
                    long aid = info.optLong("aid", 0);
                    if (aid > 0) actionAid = aid;
                    JSONObject stat = info.optJSONObject("stat");
                    if (stat != null) {
                        likeCount = stat.optLong("like", likeCount);
                        coinCount = stat.optLong("coin", coinCount);
                        favoriteCount = stat.optLong("favorite", favoriteCount);
                    }
                    liked = info.optBoolean("liked", false);
                    faved = info.optBoolean("faved", false);
                    userCoins = Math.max(0, Math.min(2, info.optInt("coined", 0)));
                    favoriteFolders.clear();
                    JSONArray rows = info.optJSONArray("favoriteFolders");
                    if (rows != null) {
                        for (int i = 0; i < rows.length(); i += 1) {
                            JSONObject row = rows.optJSONObject(i);
                            if (row == null) continue;
                            FavoriteFolder folder = new FavoriteFolder();
                            folder.id = row.optLong("id", 0);
                            folder.title = row.optString("title", "收藏夹");
                            folder.count = row.optInt("count", 0);
                            folder.faved = row.optBoolean("faved", false);
                            if (folder.id > 0) favoriteFolders.add(folder);
                        }
                        for (FavoriteFolder folder : favoriteFolders) {
                            if (folder.faved) faved = true;
                        }
                    }
                    actionStateLoaded = true;
                    updateActionUI();
                });
            }, "immersive-actions").start();
        }

        private void updateActionUI() {
            updateActionUI(false);
        }

        private void updateActionUI(boolean animatedCoin) {
            likeIcon.setColorFilter(liked ? 0xFFE9638D : 0xFFF99FB7);
            coinIcon.setCoins(userCoins, animatedCoin);
            favoriteIcon.setColorFilter(faved ? 0xFFE87F4F : 0xFFFAB080);
            likeValue.setText(NativeTheme.count(likeCount));
            coinValue.setText(NativeTheme.count(coinCount));
            favoriteValue.setText(NativeTheme.count(favoriteCount));
        }

        private void toggleLike() {
            if (likeRequesting || actionAid <= 0 || currentItem == null) return;
            final boolean next = !liked;
            final long aid = actionAid;
            final String bvid = currentItem.bvid;
            likeRequesting = true;
            new Thread(() -> {
                JSONObject value = extras.like(aid, next);
                main.post(() -> {
                    likeRequesting = false;
                    if (currentItem == null || !bvid.equals(currentItem.bvid)) return;
                    if (value != null && value.optBoolean("ok", false)) {
                        liked = next;
                        likeCount = Math.max(0, likeCount + (next ? 1 : -1));
                        actionRevision += 1;
                        updateActionUI();
                        animateLike(next);
                    }
                });
            }, "immersive-like").start();
        }

        private void addCoin() {
            if (coinRequesting || actionAid <= 0 || currentItem == null) return;
            if (userCoins >= 2) {
                Toast.makeText(getContext(), "最多投 2 个币", Toast.LENGTH_SHORT).show();
                shake(coinIcon);
                return;
            }
            final long aid = actionAid;
            final String bvid = currentItem.bvid;
            coinRequesting = true;
            new Thread(() -> {
                JSONObject value = extras.coin(aid, 1, false);
                main.post(() -> {
                    coinRequesting = false;
                    if (currentItem == null || !bvid.equals(currentItem.bvid)) return;
                    if (value == null || !value.optBoolean("ok", false)) {
                        Toast.makeText(getContext(), value == null ? "投币失败"
                            : value.optString("error", "投币失败"),
                            Toast.LENGTH_SHORT).show();
                        return;
                    }
                    userCoins = Math.min(2, userCoins + 1);
                    coinCount += 1;
                    actionRevision += 1;
                    updateActionUI(true);
                    playCoinAnimation();
                });
            }, "immersive-coin").start();
        }

        private void toggleFavorite() {
            if (actionAid <= 0) return;
            if (favoriteDrawer != null && favoriteDrawer.isShowing()) return;
            favoriteDrawer = new FavoriteFolderDrawer(getContext(), this, favoriteFolders);
            favoriteDrawer.show();
        }

        private void animateLike(boolean on) {
            likeIcon.animate().cancel();
            likeIcon.setScaleX(on ? 0.7f : 1.18f);
            likeIcon.setScaleY(on ? 0.7f : 1.18f);
            likeIcon.animate().scaleX(1f).scaleY(1f)
                .setDuration(on ? 280 : 180)
                .setInterpolator(new android.view.animation.OvershootInterpolator(3f))
                .start();
            if (on) {
                int[] icon = new int[2];
                int[] root = new int[2];
                likeIcon.getLocationInWindow(icon);
                getLocationInWindow(root);
                int centerX = icon[0] - root[0] + likeIcon.getWidth() / 2;
                int centerY = icon[1] - root[1] + likeIcon.getHeight() / 2;
                int size = NativeTheme.dp(getContext(), 24);
                View ripple = new View(getContext());
                GradientDrawable ring = new GradientDrawable();
                ring.setShape(GradientDrawable.OVAL);
                ring.setColor(Color.TRANSPARENT);
                ring.setStroke(Math.max(1, NativeTheme.dp(getContext(), 1.5f)), 0xB3E9638D);
                ripple.setBackground(ring);
                LayoutParams params = new LayoutParams(size, size);
                params.leftMargin = centerX - size / 2;
                params.topMargin = centerY - size / 2;
                addView(ripple, params);
                ripple.animate().scaleX(1.9f).scaleY(1.9f).alpha(0f)
                    .setDuration(420).withEndAction(() -> removeView(ripple)).start();
            }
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

        private void shake(View view) {
            android.animation.ObjectAnimator animator = android.animation.ObjectAnimator.ofFloat(
                view, "translationX", 0f, -4f, 4f, -3f, 3f, 0f);
            animator.setDuration(250);
            animator.start();
        }

        @Override public void loadFolders(FavoriteFolderDrawer.LoadCallback done) {
            if (actionAid <= 0) {
                done.done(null, "视频信息未加载");
                return;
            }
            new Thread(() -> {
                JSONObject value = extras.favoriteFolders(actionAid);
                main.post(() -> {
                    if (value == null || !value.optBoolean("ok", false)) {
                        done.done(null, value == null ? "收藏夹加载失败"
                            : value.optString("error", "收藏夹加载失败"));
                        return;
                    }
                    List<FavoriteFolder> list = parseFolders(value.optJSONArray("folders"));
                    boolean wasFaved = faved;
                    favoriteFolders.clear();
                    favoriteFolders.addAll(list);
                    faved = anyFaved();
                    if (faved != wasFaved) {
                        favoriteCount = Math.max(0, favoriteCount + (faved ? 1 : -1));
                    }
                    updateActionUI();
                    done.done(list, null);
                });
            }, "immersive-folders").start();
        }

        @Override public void toggleFolder(FavoriteFolder folder, boolean on,
                                           FavoriteFolderDrawer.ToggleCallback done) {
            if (actionAid <= 0 || folder == null || folder.id <= 0) {
                done.done(false);
                return;
            }
            new Thread(() -> {
                JSONObject value = extras.favorite(actionAid, folder.id, on);
                main.post(() -> {
                    boolean ok = value != null && value.optBoolean("ok", false);
                    if (ok) {
                        int index = -1;
                        for (int i = 0; i < favoriteFolders.size(); i += 1) {
                            if (favoriteFolders.get(i).id == folder.id) {
                                index = i;
                                break;
                            }
                        }
                        if (index >= 0) {
                            FavoriteFolder existing = favoriteFolders.get(index);
                            existing.faved = on;
                            existing.count = Math.max(0, existing.count + (on ? 1 : -1));
                        } else if (on) {
                            FavoriteFolder created = new FavoriteFolder();
                            created.id = folder.id;
                            created.title = folder.title;
                            created.count = Math.max(1, folder.count);
                            created.faved = true;
                            favoriteFolders.add(created);
                        }
                        boolean wasFaved = faved;
                        faved = anyFaved();
                        if (faved != wasFaved) {
                            favoriteCount = Math.max(0,
                                favoriteCount + (faved ? 1 : -1));
                        }
                        actionRevision += 1;
                        updateActionUI();
                        animateFavorite();
                    }
                    done.done(ok);
                });
            }, "immersive-favorite").start();
        }

        @Override public void createFolder(String name, FavoriteFolderDrawer.CreateCallback done) {
            new Thread(() -> {
                JSONObject value = extras.createFavoriteFolder(name);
                main.post(() -> {
                    if (value == null || !value.optBoolean("ok", false)) {
                        done.done(null, value == null ? "创建失败"
                            : value.optString("error", "创建失败"));
                        return;
                    }
                    FavoriteFolder folder = new FavoriteFolder();
                    folder.id = value.optLong("id", 0);
                    folder.title = value.optString("title", name);
                    folder.count = value.optInt("count", 0);
                    folder.faved = false;
                    // Drawer adds newly created folders itself.
                    done.done(folder, null);
                });
            }, "immersive-folder-create").start();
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

        private void animateFavorite() {
            favoriteIcon.animate().cancel();
            favoriteIcon.setScaleX(0.72f);
            favoriteIcon.setScaleY(0.72f);
            favoriteIcon.animate().scaleX(1f).scaleY(1f).setDuration(280)
                .setInterpolator(new android.view.animation.OvershootInterpolator(3f))
                .start();
        }

        private LinearLayout.LayoutParams statParams() {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                NativeTheme.dp(getContext(), 46), LayoutParams.WRAP_CONTENT);
            params.topMargin = NativeTheme.dp(getContext(), 20);
            return params;
        }
    }
}
