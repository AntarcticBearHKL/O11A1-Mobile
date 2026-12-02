package com.o11a1.videotest;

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
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.PagerSnapHelper;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CircleCrop;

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

    /** The playing page handed to the full player so the animation is seamless. */
    static final class Handoff {
        VideoEngine engine;
        String bvid = "";
        String qualityLabel = "";
        int quality = 16;
        long cid = 0;
        long positionMs = 0;
        long durationMs = 0;
    }

    private final BiliApi api;
    private final CookieStore cookies;
    private final Listener listener;
    private final RecyclerView list;
    private final LinearLayoutManager layoutManager;
    private final Adapter adapter;
    private final List<VideoItem> items = new ArrayList<>();
    private final Map<String, JSONObject> prefetched = new ConcurrentHashMap<>();
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private VideoEngine engine;
    private View playerView;
    private DanmakuView danmaku;
    private long lastProgressSaveAt = 0;
    private String currentQualityLabel = "";
    private int currentQuality = 16;
    private long currentCid = 0;
    private int currentIndex = -1;
    private int token = 0;
    private boolean active = false;
    private boolean suspended = false;
    private boolean moreRequested = false;
    private int lastScrollY = 0;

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
                if (dy > 4 && lastScrollY >= 0) {
                    lastScrollY = 1;
                    if (listener != null) listener.onToolbarHidden(true);
                } else if (dy < -4 && lastScrollY <= 0) {
                    lastScrollY = -1;
                    if (listener != null) listener.onToolbarHidden(false);
                }
                maybeNeedMore();
            }

            @Override public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int state) {
                if (state == RecyclerView.SCROLL_STATE_IDLE) {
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
        page.showLoading();
        prefetch(index + 1, 3);

        String key = key(item);
        JSONObject cached = prefetched.remove(key);
        if (cached != null) {
            play(page, item, cached);
            return;
        }
        pool.execute(() -> {
            JSONObject value = item.bvid.isEmpty() ? null
                : api.playLow(item.bvid, item.cid);
            main.post(() -> {
                if (requestToken != token) return;
                if (value == null || !value.optBoolean("ok", false)
                    || value.optString("url", "").isEmpty()) {
                    page.hideLoading();
                    return;
                }
                play(page, item, value);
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
        page.mediaHost().addView(playerView, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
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
        lastProgressSaveAt = System.currentTimeMillis();
    }

    private void play(ImmersivePageView page, VideoItem item, JSONObject value) {
        String url = value.optString("url", "");
        String backup = value.optString("backup", "");
        if (url.isEmpty()) {
            page.hideLoading();
            return;
        }
        currentQualityLabel = value.optString("qualityLabel", "");
        currentQuality = value.optInt("quality", currentQuality);
        currentCid = value.optLong("cid", item.cid);
        if (currentCid > 0) item.cid = currentCid;
        ensureEngine();
        if (playerView.getParent() instanceof ViewGroup) {
            ((ViewGroup) playerView.getParent()).removeView(playerView);
        }
        page.mediaHost().addView(playerView, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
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
        engine.load(url, backup, true, false, true, resumeStartMs(item));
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
            String key = key(item);
            if (item.bvid.isEmpty() || prefetched.containsKey(key)) continue;
            pool.execute(() -> {
                JSONObject value = api.playLow(item.bvid, item.cid);
                if (value != null && value.optBoolean("ok", false)
                    && !value.optString("url", "").isEmpty()) {
                    prefetched.put(key, value);
                }
            });
        }
    }

    private static String key(VideoItem item) {
        return item.bvid + ":" + item.cid;
    }

    private final class Adapter extends RecyclerView.Adapter<Adapter.Holder> {
        @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ImmersivePageView page = new ImmersivePageView(parent.getContext());
            page.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            return new Holder(page);
        }

        @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
            VideoItem item = items.get(position);
            holder.page.bind(item);
            holder.page.setOnClickListener(v -> {
                if (listener != null) {
                    listener.onOpen(item, holder.page, takeHandoff(holder.page));
                }
            });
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
    static final class ImmersivePageView extends FrameLayout {
        private final ImageView cover;
        private final FrameLayout mediaHost;
        private final ProgressBar loading;
        private final TextView title;
        private final TextView playCount;
        private final ImageView avatar;
        private final TextView owner;
        private final LinearLayout rail;

        ImmersivePageView(Context context) {
            super(context);
            setBackgroundColor(Color.BLACK);
            setClickable(true);
            int nav = navigationBar(context);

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
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            title.setTypeface(NativeTheme.titleTypeface());
            title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);
            title.setLineSpacing(0, 1.08f);
            title.setShadowLayer(NativeTheme.dp(context, 6), 0, 1, 0xB3000000);
            LayoutParams titleParams = new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            titleParams.gravity = Gravity.BOTTOM;
            titleParams.leftMargin = NativeTheme.dp(context, 16);
            titleParams.rightMargin = NativeTheme.dp(context, 94);
            titleParams.bottomMargin = NativeTheme.dp(context, 132) + nav;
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
            metaParams.bottomMargin = NativeTheme.dp(context, 108) + nav;
            addView(playCount, metaParams);

            rail = new LinearLayout(context);
            rail.setOrientation(LinearLayout.VERTICAL);
            rail.setGravity(Gravity.CENTER_HORIZONTAL);
            LayoutParams railParams = new LayoutParams(
                NativeTheme.dp(context, 74), LayoutParams.WRAP_CONTENT);
            railParams.gravity = Gravity.TOP | Gravity.END;
            railParams.rightMargin = NativeTheme.dp(context, 10);
            addView(rail, railParams);

            avatar = new ImageView(context);
            avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
            avatar.setClipToOutline(true);
            avatar.setBackground(NativeTheme.rounded(0x33FFFFFF, NativeTheme.dp(context, 23)));
            rail.addView(avatar, new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 46), NativeTheme.dp(context, 46)));

            owner = new TextView(context);
            owner.setTextColor(Color.WHITE);
            owner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            owner.setTypeface(NativeTheme.titleTypeface());
            owner.setGravity(Gravity.CENTER);
            owner.setSingleLine(true);
            owner.setEllipsize(TextUtils.TruncateAt.END);
            owner.setShadowLayer(NativeTheme.dp(context, 4), 0, 1, 0xB3000000);
            LinearLayout.LayoutParams ownerParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            ownerParams.topMargin = NativeTheme.dp(context, 6);
            rail.addView(owner, ownerParams);
        }

        private static int navigationBar(Context context) {
            int id = context.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
            return id > 0 ? context.getResources().getDimensionPixelSize(id) : 0;
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            LayoutParams params = (LayoutParams) rail.getLayoutParams();
            if (params == null) return;
            params.topMargin = Math.max(0,
                h / 2 - NativeTheme.dp(getContext(), 23));
            rail.setLayoutParams(params);
        }

        FrameLayout mediaHost() {
            return mediaHost;
        }

        ImageView avatarView() {
            return avatar;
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

        void bind(VideoItem item) {
            title.setText(item.title);
            String count = item.playText == null || item.playText.isEmpty()
                ? NativeTheme.count(item.play) : item.playText;
            playCount.setText(count + " 播放");
            owner.setText(item.owner);
            cover.setImageDrawable(null);
            if (!item.pic.isEmpty()) {
                Glide.with(this).load(item.pic).fitCenter().into(cover);
            }
            if (item.ownerFace.isEmpty()) {
                Glide.with(this).clear(avatar);
                avatar.setImageDrawable(null);
            } else {
                Glide.with(this).load(item.ownerFace)
                    .transform(new CircleCrop()).into(avatar);
            }
            rail.removeViews(2, Math.max(0, rail.getChildCount() - 2));
            rail.addView(stat(R.drawable.ic_heart, item.like), statParams());
            rail.addView(stat(R.drawable.ic_coin, item.coin), statParams());
            rail.addView(stat(R.drawable.ic_star, item.favorite), statParams());
        }

        private LinearLayout stat(int iconRes, long count) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.VERTICAL);
            row.setGravity(Gravity.CENTER_HORIZONTAL);
            ImageView icon = new ImageView(getContext());
            icon.setImageResource(iconRes);
            icon.setColorFilter(Color.WHITE);
            row.addView(icon, new LinearLayout.LayoutParams(
                NativeTheme.dp(getContext(), 46), NativeTheme.dp(getContext(), 46)));
            TextView value = new TextView(getContext());
            value.setText(NativeTheme.count(count));
            value.setTextColor(Color.WHITE);
            value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            value.setTypeface(NativeTheme.numberTypeface());
            value.setGravity(Gravity.CENTER);
            value.setShadowLayer(NativeTheme.dp(getContext(), 4), 0, 1, 0xB3000000);
            row.addView(value, new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
            return row;
        }

        private LinearLayout.LayoutParams statParams() {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
            params.topMargin = NativeTheme.dp(getContext(), 18);
            return params;
        }
    }
}
