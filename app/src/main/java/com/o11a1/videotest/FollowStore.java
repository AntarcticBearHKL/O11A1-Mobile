package com.o11a1.videotest;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared follow-state ledger, mirroring iOS FollowStateStore. Every page reads
 * the cached value immediately, then refreshes it from the relation endpoint
 * and publishes the result to the other pages.
 */
final class FollowStore {
    interface Listener {
        void onFollowChanged(long mid, boolean followed);
    }

    private static final String KEY = "o11a1_follow_state_v1";
    private static final Map<Long, Boolean> states = new HashMap<>();
    private static final Map<Long, Integer> generation = new HashMap<>();
    private static final List<Listener> listeners = new ArrayList<>();
    private static SharedPreferences prefs;
    private static int epoch = 0;

    private FollowStore() {}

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
                try {
                    states.put(Long.parseLong(key), json.optBoolean(key, false));
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
    }

    static synchronized Boolean cached(long mid) {
        if (mid <= 0) return null;
        return states.get(mid);
    }

    static synchronized int beginRefresh(long mid) {
        if (mid <= 0) return 0;
        Integer value = generation.get(mid);
        return epoch * 1_000_000 + (value == null ? 0 : value);
    }

    static synchronized boolean applyRemote(long mid, boolean followed, int token) {
        if (mid <= 0) return false;
        int current = epoch * 1_000_000 + (generation.containsKey(mid)
            ? generation.get(mid) : 0);
        if (token != current) return false;
        states.put(mid, followed);
        persistLocked();
        boolean applied = true;
        if (applied) notifyListeners(mid, followed);
        return applied;
    }

    static synchronized void set(long mid, boolean followed) {
        if (mid <= 0) return;
        states.put(mid, followed);
        Integer value = generation.get(mid);
        generation.put(mid, (value == null ? 0 : value) + 1);
        persistLocked();
        notifyListeners(mid, followed);
    }

    static synchronized void clear() {
        states.clear();
        generation.clear();
        epoch += 1;
        if (prefs != null) prefs.edit().remove(KEY).apply();
    }

    static void addListener(Listener listener) {
        if (listener == null) return;
        synchronized (listeners) {
            if (!listeners.contains(listener)) listeners.add(listener);
        }
    }

    static void removeListener(Listener listener) {
        synchronized (listeners) {
            listeners.remove(listener);
        }
    }

    private static void notifyListeners(long mid, boolean followed) {
        List<Listener> copy;
        synchronized (listeners) {
            copy = new ArrayList<>(listeners);
        }
        for (Listener listener : copy) listener.onFollowChanged(mid, followed);
    }

    private static void persistLocked() {
        if (prefs == null) return;
        JSONObject json = new JSONObject();
        try {
            for (Map.Entry<Long, Boolean> entry : states.entrySet()) {
                json.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        } catch (Throwable ignored) {}
        prefs.edit().putString(KEY, json.toString()).apply();
    }
}
