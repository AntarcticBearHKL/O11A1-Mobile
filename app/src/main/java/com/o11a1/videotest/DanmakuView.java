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
    private int lane = 0;
    private int loadToken = 0;
    private boolean enabled = true;
    private boolean loaded = false;
    private boolean ticking = false;
    private boolean destroyed = false;
    private Runnable onError;
    private Runnable onRecover;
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
        if (loaded && enabled) startTicker();
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(ticker);
        ticking = false;
        super.onDetachedFromWindow();
    }

    void setOnError(Runnable value) {
        onError = value;
    }

    void setOnRecover(Runnable value) {
        onRecover = value;
    }

    void retry() {
        if (cid <= 0) return;
        loaded = false;
        loadingCid = 0;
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
        if (onRecover != null) onRecover.run();
        android.util.Log.i("O11A1", "danmaku load cid=" + cid + " token=" + loadToken);
        loadAttempt(cid, loadToken, 0);
    }

    private void loadAttempt(long targetCid, int token, int attempt) {
        pool.execute(() -> {
            JSONObject result = api.danmaku(targetCid);
            post(() -> {
                if (cid != targetCid || loadToken != token || destroyed()) return;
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
                if (count == 0 && attempt < 3) {
                    android.util.Log.i("O11A1", "danmaku cid=" + targetCid + " empty attempt=" + attempt);
                    postDelayed(() -> loadAttempt(targetCid, token, attempt + 1),
                        500L * (attempt + 1));
                    return;
                }
                android.util.Log.i("O11A1", "danmaku cid=" + targetCid + " items=" + count);
                loaded = true;
                loadingCid = 0;
                reset();
                if (onRecover != null) onRecover.run();
                if (count == 0 && !requestOk && onError != null) onError.run();
                startTicker();
            });
        });
    }

    private boolean destroyed() {
        return destroyed;
    }

    void setPosition(long ms) {
        if (ms < 0) ms = 0;
        if (lastPositionMs - ms > 3000) {
            // A transient backwards sample (seek buffer, live catch-up) must not
            // wipe the screen. Rewind the spawn cursor and keep active items.
            spawnIndex = lowerBound(ms - 500);
            for (Item item : items) item.spawned = item.time * 1000.0 >= ms - 500;
        }
        positionMs = ms;
        lastPositionMs = ms;
        if (loaded && enabled) startTicker();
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
            if (onRecover != null) onRecover.run();
        } else if (!loaded && cid > 0 && loadingCid != cid) {
            retry();
        } else if (loaded && isAttachedToWindow()) {
            if (onRecover != null) onRecover.run();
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
    }

    private void tick() {
        ticking = false;
        if (!enabled || !isAttachedToWindow() || !loaded) return;
        long now = System.currentTimeMillis();
        while (spawnIndex < items.size()) {
            Item item = items.get(spawnIndex);
            if (item.time * 1000.0 > positionMs + 40) break;
            if (item.time * 1000.0 < positionMs - 900) {
                spawnIndex += 1;
                continue;
            }
            spawn(item, now);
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
        if (ticking || !enabled || !loaded || !isAttachedToWindow() || destroyed()) return;
        ticking = true;
        postOnAnimation(ticker);
    }

    private void spawn(Item item, long now) {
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
        float laneHeight = NativeTheme.dp(context, 24);
        int lanes = Math.max(1, (int) ((getHeight() * 0.55f) / laneHeight));
        float y = NativeTheme.dp(context, 12) + (lane % lanes) * laneHeight;
        lane += 1;
        view.setY(y);
        view.measure(MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        float speed = Math.max(NativeTheme.dp(context, 80), getWidth() * 0.18f);
        view.setTranslationX(getWidth());
        Active entry = new Active();
        entry.view = view;
        entry.startedAt = now;
        entry.laneY = y;
        entry.speed = speed;
        active.add(entry);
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
        pool.shutdownNow();
        removeCallbacks(ticker);
        ticking = false;
        clearActive();
    }
}
