package com.o11a1.videotest;

import android.content.Context;

/** Frictionless feed settings, mirroring iOS FrictionlessSettings. */
final class FrictionlessSettings {
    private static final String ENABLED = "frictionless_feed";
    private static final String SPEED = "frictionless_speed";
    static final float BASE_CRUISE_DP = 150f;
    static final float SPEED_MIN = 0.5f;
    static final float SPEED_MAX = 3.0f;

    private FrictionlessSettings() {}

    static boolean enabled(Context context) {
        return NativeTheme.prefs(context).getBoolean(ENABLED, false);
    }

    static void setEnabled(Context context, boolean value) {
        NativeTheme.prefs(context).edit().putBoolean(ENABLED, value).apply();
    }

    static float multiplier(Context context) {
        float value = NativeTheme.prefs(context).getFloat(SPEED, 1f);
        return Math.max(SPEED_MIN, Math.min(SPEED_MAX, value));
    }

    static void setMultiplier(Context context, float value) {
        float clamped = Math.max(SPEED_MIN, Math.min(SPEED_MAX, value));
        NativeTheme.prefs(context).edit().putFloat(SPEED, clamped).apply();
    }

    static float cruiseDpPerSecond(Context context) {
        return BASE_CRUISE_DP * multiplier(context);
    }

    static float cruisePxPerSecond(Context context) {
        return cruiseDpPerSecond(context)
            * context.getResources().getDisplayMetrics().density;
    }
}
