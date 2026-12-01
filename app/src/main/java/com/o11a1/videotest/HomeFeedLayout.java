package com.o11a1.videotest;

import android.content.Context;

/** Home feed presentation: flat list, two-column grid, or full-page immersive. */
final class HomeFeedLayout {
    static final int LIST = 0;
    static final int GRID = 1;
    static final int IMMERSIVE = 2;

    static final int[] displayModes = {IMMERSIVE, GRID, LIST};
    static final String[] labels = {"抖音", "YouTube", "Bilibili"};

    private static final String MODE_KEY = "home_feed_mode";
    private static final String LEGACY_GRID_KEY = "home_grid";

    private HomeFeedLayout() {}

    static int mode(Context context) {
        String raw = NativeTheme.prefs(context).getString(MODE_KEY, "");
        if ("grid".equals(raw)) return GRID;
        if ("immersive".equals(raw)) return IMMERSIVE;
        if ("list".equals(raw)) return LIST;
        return NativeTheme.prefs(context).getBoolean(LEGACY_GRID_KEY, false) ? GRID : LIST;
    }

    static void setMode(Context context, int mode) {
        int safe = Math.max(LIST, Math.min(IMMERSIVE, mode));
        String value = safe == GRID ? "grid" : safe == IMMERSIVE ? "immersive" : "list";
        NativeTheme.prefs(context).edit()
            .putString(MODE_KEY, value)
            .putBoolean(LEGACY_GRID_KEY, safe == GRID)
            .apply();
    }

    static boolean isGrid(Context context) {
        return mode(context) == GRID;
    }

    static boolean isImmersive(Context context) {
        return mode(context) == IMMERSIVE;
    }

    static int displayIndex(Context context) {
        int mode = mode(context);
        for (int i = 0; i < displayModes.length; i += 1) {
            if (displayModes[i] == mode) return i;
        }
        return displayModes.length - 1;
    }

    static int modeAtDisplayIndex(int index) {
        if (index < 0 || index >= displayModes.length) return LIST;
        return displayModes[index];
    }

    static String title(Context context) {
        return labels[displayIndex(context)];
    }
}
