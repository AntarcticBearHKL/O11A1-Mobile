package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Color;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class DanmakuView extends FrameLayout {
    interface ErrorListener {
        void onError(String message);
    }

    interface TraceListener {
        void onTrace(String message);
    }

    private static final int MAX_ACTIVE = 36;

    private static final class Item {
        double time;
        String text;
        int color;
        boolean spawned;
    }

    private static final class Active {
        TextView view;
        long startedAt;
        float laneY;
        float speed;
    }

    private final Context context;
    private final BiliApi api;
    private final BiliExtras extras;
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final List<Item> items = new ArrayList<>();
    private final List<Active> active = new ArrayList<>();
    private long cid = 0;
    private long loadingCid = 0;
    private long positionMs = 0;
    private long lastPositionMs = 0;
    private int spawnIndex = 0;
    private final List<Long> laneFreeAt = new ArrayList<>();
    private int loadToken = 0;
    private long loadStartedAt = 0;
    private int failureCount = 0;
    private boolean requestInFlight = false;
    private boolean errorShowing = false;
    private String errorMessage = "";
    private Runnable retryRunnable;
    private boolean enabled = true;
    private boolean loaded = false;
    private boolean playing = false;
    private boolean ticking = false;
    private boolean destroyed = false;
    private ErrorListener onError;
    private Runnable onRecover;
    private Runnable onEmpty;
    private TraceListener onTrace;
    private boolean loggedSpawn = false;
    private final Runnable loadWatchdog = () -> {
        if (destroyed() || loaded || cid <= 0 || !enabled || errorShowing) return;
        errorShowing = true;
        errorMessage = "弹幕加载超时：12 秒内没有收到任何数据";
        trace("等待 12 秒仍无响应");
        if (onError != null) onError.onError(errorMessage);
    };
    private final Runnable ticker = this::tick;

    DanmakuView(Context context, BiliApi api, BiliExtras extras) {
        super(context);
        this.context = context;
        this.api = api;
        this.extras = extras;
        setClipChildren(true);
        setClickable(false);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!loaded && cid > 0 && !requestInFlight && retryRunnable == null) retry();
        if (loaded && enabled && playing) startTicker();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(ticker);
        ticking = false;
        if (retryRunnable != null) {
            removeCallbacks(retryRunnable);
            retryRunnable = null;
        }
        removeCallbacks(loadWatchdog);
        super.onDetachedFromWindow();
    }

    void setOnError(ErrorListener value) {
        onError = value;
    }

    void setOnRecover(Runnable value) {
        onRecover = value;
    }

    /** Called only when the server confirms the video genuinely has no danmaku. */
    void setOnEmpty(Runnable value) {
        onEmpty = value;
    }

    void setOnTrace(TraceListener value) {
        onTrace = value;
    }

    private void trace(String message) {
        if (onTrace != null) onTrace.onTrace(message);
    }

    void retry() {
        if (cid <= 0) return;
        if (retryRunnable != null) {
            removeCallbacks(retryRunnable);
            retryRunnable = null;
        }
        requestInFlight = false;
        loaded = false;
        loadingCid = 0;
        errorShowing = false;
        load(cid);
    }

    void load(long cid) {
        if (cid <= 0) {
            this.cid = 0;
            loadingCid = 0;
            loadToken += 1;
            loaded = false;
            items.clear();
            reset();
            removeCallbacks(ticker);
            ticking = false;
            if (retryRunnable != null) {
                removeCallbacks(retryRunnable);
                retryRunnable = null;
            }
            failureCount = 0;
            errorShowing = false;
            removeCallbacks(loadWatchdog);
            if (onRecover != null) onRecover.run();
            android.util.Log.i("O11A1", "danmaku cleared");
            return;
        }
        if (cid == this.cid && (loaded || loadingCid == cid)) return;
        this.cid = cid;
        loadingCid = cid;
        loadToken += 1;
        loaded = false;
        items.clear();
        reset();
        removeCallbacks(ticker);
        ticking = false;
        if (retryRunnable != null) {
            removeCallbacks(retryRunnable);
            retryRunnable = null;
        }
        failureCount = 0;
        loadStartedAt = System.currentTimeMillis();
        errorShowing = false;
        requestInFlight = false;
        loggedSpawn = false;
        removeCallbacks(loadWatchdog);
        postDelayed(loadWatchdog, 12000L);
        if (onRecover != null) onRecover.run();
        android.util.Log.i("O11A1", "danmaku load cid=" + cid + " token=" + loadToken);
        trace("开始加载弹幕 CID=" + cid);
        loadAttempt(cid, loadToken, 0);
    }

    private void loadAttempt(long targetCid, int token, int attempt) {
        requestInFlight = true;
        trace("发送弹幕请求（第 " + (attempt + 1) + " 次）");
        pool.execute(() -> {
            JSONObject result = api.danmaku(targetCid);
            post(() -> {
                if (cid != targetCid || loadToken != token || destroyed()) return;
                requestInFlight = false;
                boolean requestOk = result != null && result.optBoolean("ok", false);
                JSONArray array = requestOk ? result.optJSONArray("items") : null;
                int count = 0;
                if (array != null) {
                    List<Item> parsed = new ArrayList<>();
                    for (int i = 0; i < array.length(); i++) {
                        JSONObject row = array.optJSONObject(i);
                        if (row == null) continue;
                        Item item = new Item();
                        item.time = row.optDouble("t", 0);
                        item.text = row.optString("text", "");
                        item.color = row.optInt("color", 0xFFFFFF);
                        if (item.text.isEmpty()) continue;
                        parsed.add(item);
                        count += 1;
                    }
                    if (count > 0) {
                        items.clear();
                        items.addAll(parsed);
                        items.sort((a, b) -> Double.compare(a.time, b.time));
                    }
                }
                removeCallbacks(loadWatchdog);
                if (requestOk) {
                    int rawCount = array == null ? 0 : array.length();
                    trace("服务器返回原始弹幕 " + rawCount + " 条");
                    trace("解析后可用弹幕 " + count + " 条");
                    if (count == 0 && attempt == 0
                        && (array == null || array.length() == 0)) {
                        // The CDN occasionally answers with a transient empty
                        // stub; verify once before treating it as "no danmaku".
                        android.util.Log.i("O11A1",
                            "danmaku cid=" + targetCid + " empty, retrying");
                        trace("返回空数据，正在二次确认");
                        scheduleRetry(targetCid, token, attempt + 1);
                        return;
                    }
                    android.util.Log.i("O11A1", "danmaku cid=" + targetCid + " items=" + count);
                    loaded = true;
                    loadingCid = 0;
                    failureCount = 0;
                    if (retryRunnable != null) {
                        removeCallbacks(retryRunnable);
                        retryRunnable = null;
                    }
                    reset();
                    spawnIndex = lowerBound(positionMs);
                    if (count == 0) {
                        errorShowing = false;
                        errorMessage = null;
                        if (onRecover != null) onRecover.run();
                        if (array != null && array.length() == 0) {
                            trace("弹幕加载完成：该视频没有弹幕");
                            if (onEmpty != null) onEmpty.run();
                        } else {
                            // Successful response, but the rows could not be
                            // parsed into any usable comment.
                            errorShowing = true;
                            errorMessage = "弹幕未显示：接口返回成功，但弹幕数据解析失败";
                            trace(errorMessage);
                            if (enabled && onError != null) onError.onError(errorMessage);
                        }
                    } else {
                        errorShowing = false;
                        if (onRecover != null) onRecover.run();
                    }
                    trace("弹幕加载完成，共 " + count + " 条");
                    if (enabled && playing) startTicker();
                    return;
                }
                failureCount += 1;
                android.util.Log.i("O11A1", "danmaku cid=" + targetCid
                    + " failed attempt=" + attempt + " tries=" + failureCount);
                long elapsed = System.currentTimeMillis() - loadStartedAt;
                String detail = result == null ? "unknown"
                    : result.optString("error", "接口请求失败");
                trace("请求失败：" + detail);
                // Retries usually recover from a cold CDN or a short network
                // hiccup. Never flash the error dialog on the first miss.
                if (enabled && !errorShowing && failureCount >= 2
                    && elapsed >= 6000L && isAttachedToWindow()) {
                    errorShowing = true;
                    errorMessage = "弹幕加载失败：" + detail;
                    if (onError != null) onError.onError(errorMessage);
                }
                scheduleRetry(targetCid, token, attempt + 1);
            });
        });
    }

    private void scheduleRetry(long targetCid, int token, int attempt) {
        if (retryRunnable != null) removeCallbacks(retryRunnable);
        long delay = retryDelay();
        trace("等待 " + (delay / 1000f) + " 秒后重试");
        retryRunnable = () -> {
            if (cid != targetCid || loadToken != token || destroyed() || !enabled) return;
            retryRunnable = null;
            loadAttempt(targetCid, token, attempt);
        };
        postDelayed(retryRunnable, delay);
    }

    private long retryDelay() {
        switch (failureCount) {
            case 0:
            case 1: return 600L;
            case 2: return 1200L;
            case 3: return 2500L;
            case 4: return 4000L;
            default: return 8000L;
        }
    }

    private boolean destroyed() {
        return destroyed;
    }

    void setPosition(long ms) {
        if (ms < 0) ms = 0;
        if (Math.abs(ms - lastPositionMs) > 3000) {
            // A real jump (seek, loop restart, resume from background) must not
            // replay every comment from the old position over the new frame.
            seekTo(ms);
            return;
        }
        positionMs = ms;
        lastPositionMs = ms;
        if (loaded && enabled && playing) startTicker();
    }

    /** Align the overlay to a new playback position and drop all old labels. */
    void seekTo(long ms) {
        if (ms < 0) ms = 0;
        positionMs = ms;
        lastPositionMs = ms;
        clearActive();
        spawnIndex = lowerBound(ms - 100);
        if (loaded && enabled && playing && isAttachedToWindow()) startTicker();
    }

    /** Whether the video frame is actually advancing. */
    void setPlaying(boolean value, long ms) {
        if (ms < 0) ms = 0;
        if (value) {
            if (!playing) {
                playing = true;
                positionMs = ms;
                lastPositionMs = ms;
                clearActive();
                spawnIndex = lowerBound(ms - 100);
            } else {
                setPosition(ms);
                return;
            }
        } else {
            if (playing) {
                playing = false;
                clearActive();
                removeCallbacks(ticker);
                ticking = false;
            }
            positionMs = ms;
            lastPositionMs = ms;
            spawnIndex = lowerBound(ms);
            return;
        }
        if (loaded && enabled && isAttachedToWindow()) startTicker();
    }

    private int lowerBound(double timeMs) {
        int low = 0;
        int high = items.size();
        while (low < high) {
            int mid = (low + high) >>> 1;
            if (items.get(mid).time * 1000.0 < timeMs) low = mid + 1;
            else high = mid;
        }
        return low;
    }

    void setDanmakuEnabled(boolean value) {
        enabled = value;
        setVisibility(value ? View.VISIBLE : View.GONE);
        if (!value) {
            clearActive();
            removeCallbacks(ticker);
            ticking = false;
            if (retryRunnable != null) {
                removeCallbacks(retryRunnable);
                retryRunnable = null;
            }
            removeCallbacks(loadWatchdog);
            errorShowing = false;
            if (onRecover != null) onRecover.run();
        } else if (!loaded && cid > 0) {
            retry();
        } else if (loaded && playing && isAttachedToWindow()) {
            if (onRecover != null) onRecover.run();
            spawnIndex = lowerBound(positionMs);
            startTicker();
        }
    }

    boolean isDanmakuEnabled() {
        return enabled;
    }

    private void reset() {
        spawnIndex = 0;
        for (Item item : items) item.spawned = false;
        clearActive();
    }

    private void clearActive() {
        for (Active item : active) removeView(item.view);
        active.clear();
        laneFreeAt.clear();
    }

    private void tick() {
        ticking = false;
        if (!enabled || !playing || !isAttachedToWindow() || !loaded) return;
        long now = System.currentTimeMillis();
        while (spawnIndex < items.size()) {
            Item item = items.get(spawnIndex);
            if (item.time * 1000.0 > positionMs + 40) break;
            if (item.time * 1000.0 < positionMs - 900) {
                spawnIndex += 1;
                continue;
            }
            if (!spawn(item, now)) break;
            spawnIndex += 1;
        }
        float width = getWidth();
        for (int i = active.size() - 1; i >= 0; i--) {
            Active item = active.get(i);
            float elapsed = (now - item.startedAt) / 1000f;
            float x = width - item.speed * elapsed;
            item.view.setTranslationX(x);
            if (x < -item.view.getWidth() - 20) {
                removeView(item.view);
                active.remove(i);
            }
        }
        startTicker();
    }

    private void startTicker() {
        if (ticking || !enabled || !playing || !loaded || !isAttachedToWindow() || destroyed()) return;
        ticking = true;
        postOnAnimation(ticker);
    }

    private boolean spawn(Item item, long now) {
        float laneHeight = NativeTheme.dp(context, 24);
        int lanes = Math.max(1, (int) ((getHeight() * 0.55f) / laneHeight));
        while (laneFreeAt.size() < lanes) laneFreeAt.add(0L);
        while (laneFreeAt.size() > lanes) laneFreeAt.remove(laneFreeAt.size() - 1);
        int chosen = -1;
        // Fill the highest free lane first instead of round-robining across
        // the whole area.
        for (int i = 0; i < lanes; i += 1) {
            if (laneFreeAt.get(i) <= now) {
                chosen = i;
                break;
            }
        }
        if (chosen < 0) return false;
        if (active.size() >= MAX_ACTIVE) {
            Active oldest = active.remove(0);
            removeView(oldest.view);
        }
        TextView view = new TextView(context);
        view.setText(item.text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        view.setTextColor(item.color == 0 ? Color.WHITE : (0xFF000000 | item.color));
        view.setShadowLayer(2, 1, 1, 0xCC000000);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setGravity(Gravity.CENTER_VERTICAL);
        int maxWidth = Math.max(NativeTheme.dp(context, 120), getWidth() - NativeTheme.dp(context, 32));
        view.setMaxWidth(maxWidth);
        addView(view, new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        float y = NativeTheme.dp(context, 12) + chosen * laneHeight;
        view.setY(y);
        view.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        float speed = Math.max(NativeTheme.dp(context, 80), getWidth() * 0.18f);
        view.setTranslationX(getWidth());
        laneFreeAt.set(chosen, now + Math.round(
            (view.getMeasuredWidth() + NativeTheme.dp(context, 18)) / speed * 1000f));
        Active entry = new Active();
        entry.view = view;
        entry.startedAt = now;
        entry.laneY = y;
        entry.speed = speed;
        active.add(entry);
        if (!loggedSpawn) {
            loggedSpawn = true;
            trace("首条弹幕已显示（视频 "
                + String.format(java.util.Locale.CHINA, "%.1f", item.time) + " 秒）");
        }
        return true;
    }

    void send(String text, long progressMs) {
        if (cid <= 0 || text == null || text.trim().isEmpty()) return;
        String value = text.trim();
        Item item = new Item();
        item.time = progressMs / 1000.0;
        item.text = value;
        item.color = 0xFFFFFF;
        item.spawned = true;
        items.add(item);
        spawn(item, System.currentTimeMillis());
        pool.execute(() -> {
            // Sending is best-effort; failure is reported by the caller if needed.
            try {
                extras.sendDanmaku(cid, value, progressMs);
            } catch (Throwable ignored) {}
        });
    }

    void destroy() {
        destroyed = true;
        loaded = false;
        playing = false;
        if (retryRunnable != null) {
            removeCallbacks(retryRunnable);
            retryRunnable = null;
        }
        errorShowing = false;
        removeCallbacks(loadWatchdog);
        pool.shutdownNow();
        removeCallbacks(ticker);
        ticking = false;
        clearActive();
    }
}
