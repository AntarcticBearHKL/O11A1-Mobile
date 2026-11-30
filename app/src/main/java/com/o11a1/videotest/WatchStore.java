package com.o11a1.videotest;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.HashMap;
import java.util.Map;

/** Local watch-progress ledger, mirroring iOS WatchProgressStore. */
final class WatchStore {
    private static final String KEY = "o11a1_watch_progress_v1";
    private static final Map<String, Long> progress = new HashMap<>();
    private static SharedPreferences prefs;

    private WatchStore() {}

    static synchronized void init(Context context) {
        if (prefs != null) return;
        prefs = context.getApplicationContext()
            .getSharedPreferences("o11a1_native_ui", Context.MODE_PRIVATE);
        String raw = prefs.getString(KEY, "");
        if (raw == null || raw.isEmpty()) return;
        try {
            JSONObject json = new JSONObject(raw);
            java.util.Iterator<String> keys = json.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                progress.put(key, json.optLong(key, 0));
            }
        } catch (Throwable ignored) {}
    }

    /** Saved position in seconds. */
    static synchronized long position(String bvid) {
        if (bvid == null || bvid.isEmpty()) return 0;
        Long value = progress.get(bvid);
        return value == null ? 0 : Math.max(0, value);
    }

    /** True for any video in the ledger, including finished ones (stored as 0). */
    static synchronized boolean hasWatched(String bvid) {
        return bvid != null && !bvid.isEmpty() && progress.containsKey(bvid);
    }

    static synchronized void save(String bvid, long positionMs, long durationMs) {
        if (bvid == null || bvid.isEmpty() || positionMs <= 0) return;
        long seconds = positionMs / 1000;
        if (durationMs > 0 && durationMs - positionMs <= 3000) {
            progress.put(bvid, 0L);
        } else {
            progress.put(bvid, seconds);
        }
        persistLocked();
    }

    static synchronized void clear(String bvid) {
        if (bvid == null || bvid.isEmpty()) return;
        progress.remove(bvid);
        persistLocked();
    }

    private static void persistLocked() {
        if (prefs == null) return;
        JSONObject json = new JSONObject();
        try {
            for (Map.Entry<String, Long> entry : progress.entrySet()) {
                json.put(entry.getKey(), entry.getValue());
            }
        } catch (Throwable ignored) {}
        prefs.edit().putString(KEY, json.toString()).apply();
    }
}
