package com.o11a1.videotest;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsetsController;

final class NativeTheme {
    static final int ACCENT = 0xFFFF5C75;
    static final int ROSE = 0xFFFFD9DE;
    static final int BLUE = 0xFF4C9AFF;
    static final int ORANGE = 0xFFFF9F43;
    static final int PINK = 0xFFFF5C8A;

    private static Context appContext;
    private static Typeface alibabaRegular;
    private static Typeface alibabaBold;

    private NativeTheme() {}

    static void init(Context context) {
        if (context != null) {
            appContext = context.getApplicationContext();
        }
        loadFonts();
    }

    private static void loadFonts() {
        if (alibabaRegular != null || appContext == null) {
            return;
        }
        try {
            alibabaRegular = appContext.getResources().getFont(R.font.alibaba_health_2_regular);
            alibabaBold = appContext.getResources().getFont(R.font.alibaba_health_2_bold);
        } catch (Throwable ignored) {
            alibabaRegular = null;
            alibabaBold = null;
        }
    }

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("o11a1_native_ui", Context.MODE_PRIVATE);
    }

    static String themeMode(Context context) {
        return prefs(context).getString("theme", "system");
    }

    static void setThemeMode(Context context, String mode) {
        prefs(context).edit().putString("theme", mode).apply();
    }

    static int quality(Context context) {
        return prefs(context).getInt("quality", 80);
    }

    static void setQuality(Context context, int qn) {
        prefs(context).edit().putInt("quality", qn).apply();
    }

    private static int effectiveQuality = 0;

    /** The quality the last real playback actually used. */
    static void setEffectiveQuality(int qn) {
        if (qn > 0) effectiveQuality = qn;
    }

    static int previewQuality(Context context) {
        return effectiveQuality > 0 ? effectiveQuality : quality(context);
    }

    static boolean isDark(Context context) {
        String mode = themeMode(context);
        if ("dark".equals(mode)) return true;
        if ("light".equals(mode)) return false;
        int flags = context.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return flags == Configuration.UI_MODE_NIGHT_YES;
    }

    static int background(Context context) {
        return isDark(context) ? Color.BLACK : Color.WHITE;
    }

    static int foreground(Context context) {
        return isDark(context) ? Color.WHITE : Color.BLACK;
    }

    static int secondary(Context context) {
        return isDark(context) ? 0xFF9E9E9E : 0xFF616161;
    }

    static int tertiary(Context context) {
        return isDark(context) ? 0xFF707070 : 0xFF9E9E9E;
    }

    static int hairline(Context context) {
        return isDark(context) ? 0x1AFFFFFF : 0x14000000;
    }

    /** Slightly stronger divider for adjacent comment rows. */
    static int commentSeparator(Context context) {
        return isDark(context) ? 0x3DFFFFFF : 0x2B000000;
    }

    static int glass(Context context) {
        return isDark(context) ? 0xD9141414 : 0xD9FFFFFF;
    }

    static int navBlue(Context context) {
        return isDark(context) ? 0xFF54A7FF : 0xFF005FB8;
    }

    static int tabActive(Context context) {
        return isDark(context) ? 0xFF70C1FF : 0xFF0052A8;
    }

    static int tabInactive(Context context) {
        return isDark(context) ? 0xFFDBDBDB : 0xFF3D3D3D;
    }

    static int navSoft(Context context) {
        return isDark(context) ? 0xFF12253F : 0xFFDCEEFF;
    }

    static int navPill() {
        return 0x1A2F7CF6;
    }

    static int videoCornerRadius(Context context) {
        return dp(context, 6);
    }

    static int playColor(long count) {
        if (count >= 10_000_000L) return 0xFFD3453D;
        if (count >= 1_000_000L) return 0xFFC77700;
        if (count >= 100_000L) return 0xFF2F7CF6;
        if (count >= 10_000L) return 0xFF2F8A5A;
        return 0xFF8A909B;
    }

    /** Compact comment timestamp: 5m / 3h / 2d / 4m, no Chinese unit words. */
    static String commentTime(long pubdate) {
        if (pubdate <= 0) return "";
        long seconds = pubdate > 100_000_000_000L ? pubdate / 1000 : pubdate;
        long age = Math.max(0, System.currentTimeMillis() / 1000 - seconds);
        if (age < 3600) return Math.max(1, age / 60) + "m";
        if (age < 86400) return (age / 3600) + "h";
        if (age < 86400L * 30) return (age / 86400) + "d";
        return Math.max(1, age / (86400L * 30)) + "m";
    }

    static String freshness(long pubdate) {
        if (pubdate <= 0) return "";
        long seconds = pubdate > 100_000_000_000L ? pubdate / 1000 : pubdate;
        long age = Math.max(0, System.currentTimeMillis() / 1000 - seconds);
        if (age < 3600) return "刚刚";
        if (age < 86400) return (age / 3600) + "小时前";
        if (age < 86400L * 7) return (age / 86400) + "天前";
        if (age < 86400L * 30) return (age / (7 * 86400)) + "周前";
        if (age < 86400L * 90) return (age / (30 * 86400)) + "个月前";
        if (age < 86400L * 365) return (age / (90 * 86400)) + "季度前";
        return (age / (365 * 86400)) + "年前";
    }

    static String count(long value) {
        if (value >= 100_000_000L) {
            double n = value / 100_000_000.0;
            return trim(n) + "亿";
        }
        if (value >= 10_000L) {
            double n = value / 10_000.0;
            return trim(n) + "万";
        }
        return String.valueOf(value);
    }

    private static String trim(double value) {
        if (value >= 100) return String.valueOf(Math.round(value));
        if (value >= 10) return String.format(java.util.Locale.CHINA, "%.1f", value)
            .replace(".0", "");
        return String.format(java.util.Locale.CHINA, "%.1f", value)
            .replace(".0", "");
    }

    static int surface(Context context) {
        return isDark(context) ? 0xFF121216 : 0xFFF2F2F7;
    }

    static int card(Context context) {
        return isDark(context) ? 0xFF1A1A1E : 0xFFFFFFFF;
    }

    static int freshnessColor(long pubdate) {
        if (pubdate <= 0) return 0xFF8A909B;
        long seconds = pubdate > 100_000_000_000L ? pubdate / 1000 : pubdate;
        long age = Math.max(0, System.currentTimeMillis() / 1000 - seconds);
        if (age < 86400) return 0xFFD97862;
        if (age < 86400L * 7) return 0xFFC9984F;
        if (age < 86400L * 30) return 0xFF4F9A83;
        if (age < 86400L * 90) return 0xFF5C84C6;
        if (age < 86400L * 365) return 0xFF8A78B8;
        return 0xFF8A909B;
    }

    static int dp(Context context, float value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable rounded(int color, float radiusPx) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radiusPx);
        return drawable;
    }

    private static final long[] OWNER_TIER_MIN = {
        0L, 1_000L, 10_000L, 100_000L, 1_000_000L, 5_000_000L,
        10_000_000L, 30_000_000L
    };

    private static final int[][] OWNER_TIERS = {
        {0xFFF6F7F9, 0xFFE9EDF2, 0xFFA3B0BF},
        {0xFFEDF5EF, 0xFFD8ECDF, 0xFF86B39A},
        {0xFFE9F2FB, 0xFFD5E4F4, 0xFF7F9FC6},
        {0xFFF9EDF0, 0xFFF1D8DF, 0xFFC48697},
        {0xFFFBE9D3, 0xFFF5CDA2, 0xFFD99A52},
        {0xFFFBE0D4, 0xFFF3B7A3, 0xFFD2765C},
        {0xFFF8D8DC, 0xFFEDB2C0, 0xFFC16780},
        {0xFFF4D0CB, 0xFFE39B9C, 0xFFAC4C5B}
    };

    private static int[] ownerTier(long followers) {
        int index = 0;
        for (int i = 0; i < OWNER_TIER_MIN.length; i++) {
            if (followers >= OWNER_TIER_MIN[i]) index = i;
        }
        return OWNER_TIERS[index];
    }

    static int[] ownerGradientColors(Context context, long followers) {
        int[] tier = ownerTier(Math.max(0, followers));
        if (isDark(context)) {
            return new int[]{blend(tier[0], Color.BLACK, 0.80f),
                blend(tier[1], Color.BLACK, 0.86f)};
        }
        return new int[]{tier[0], tier[1]};
    }

    static int ownerAccent(Context context, long followers) {
        int[] tier = ownerTier(Math.max(0, followers));
        return isDark(context) ? blend(tier[2], Color.BLACK, 0.30f) : tier[2];
    }

    static int[] ownerRingColors(Context context, long followers) {
        int[] gradient = ownerGradientColors(context, followers);
        int accent = ownerAccent(context, followers);
        return new int[]{accent, gradient[0], gradient[1], accent};
    }

    static GradientDrawable ownerGradient(Context context, long followers, float radiusPx) {
        GradientDrawable drawable = new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            ownerGradientColors(context, followers));
        drawable.setCornerRadius(radiusPx);
        drawable.setStroke(Math.max(1, dp(context, 0.5f)), hairline(context));
        return drawable;
    }

    static int blend(int from, int to, float amount) {
        float t = Math.max(0f, Math.min(1f, amount));
        int a = Math.round(Color.alpha(from) + (Color.alpha(to) - Color.alpha(from)) * t);
        int r = Math.round(Color.red(from) + (Color.red(to) - Color.red(from)) * t);
        int g = Math.round(Color.green(from) + (Color.green(to) - Color.green(from)) * t);
        int b = Math.round(Color.blue(from) + (Color.blue(to) - Color.blue(from)) * t);
        return Color.argb(a, r, g, b);
    }

    static GradientDrawable glassPanel(Context context, float radiusPx) {
        GradientDrawable drawable = rounded(glass(context), radiusPx);
        drawable.setStroke(Math.max(1, dp(context, 0.5f)), hairline(context));
        return drawable;
    }

    static Typeface titleTypeface() {
        loadFonts();
        return alibabaBold != null ? alibabaBold : Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD);
    }

    static Typeface numberTypeface() {
        loadFonts();
        return alibabaRegular != null ? alibabaRegular : Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL);
    }

    static void applySystemBars(Activity activity) {
        init(activity);
        Window window = activity.getWindow();
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        View decor = window.getDecorView();
        int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
        decor.setSystemUiVisibility(flags);
        boolean dark = isDark(activity);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null) {
                int appearance = dark ? 0 : WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                    | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(appearance,
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS);
            }
        } else if (!dark) {
            decor.setSystemUiVisibility(flags | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        }
    }
}
