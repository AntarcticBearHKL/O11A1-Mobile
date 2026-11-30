package com.o11a1.videotest;

import android.content.Context;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** Home feed filters mirrored from the iOS feed filter settings. */
final class FeedFilterSettings {
    static final String[] timeLabels = {
        "关闭", "当天", "三天内", "本周", "本月", "本年"
    };
    static final String[] timeValues = {
        "off", "today", "three", "week", "month", "year"
    };

    private static final String WATCHED_KEY = "feed_filter_watched";
    private static final String TIME_KEY = "feed_filter_time";

    private FeedFilterSettings() {}

    static boolean filterWatched(Context context) {
        return NativeTheme.prefs(context).getBoolean(WATCHED_KEY, false);
    }

    static void setFilterWatched(Context context, boolean value) {
        NativeTheme.prefs(context).edit().putBoolean(WATCHED_KEY, value).apply();
    }

    static int timeIndex(Context context) {
        String value = NativeTheme.prefs(context).getString(TIME_KEY, "off");
        for (int i = 0; i < timeValues.length; i += 1) {
            if (timeValues[i].equals(value)) return i;
        }
        return 0;
    }

    static void setTimeIndex(Context context, int index) {
        int safe = Math.max(0, Math.min(timeValues.length - 1, index));
        NativeTheme.prefs(context).edit().putString(TIME_KEY, timeValues[safe]).apply();
    }

    static String timeTitle(Context context) {
        return timeLabels[timeIndex(context)];
    }

    static boolean isActive(Context context) {
        return filterWatched(context) || timeIndex(context) != 0;
    }

    static List<VideoItem> filter(Context context, List<VideoItem> items) {
        if (!isActive(context)) return items;
        List<VideoItem> result = new ArrayList<>();
        long start = startMillis(context);
        boolean watched = filterWatched(context);
        for (VideoItem item : items) {
            if (item == null) continue;
            if (watched && WatchStore.hasWatched(item.bvid)) continue;
            if (start > 0) {
                if (item.pubdate <= 0) continue;
                long seconds = item.pubdate > 100_000_000_000L
                    ? item.pubdate / 1000L : item.pubdate;
                if (seconds * 1000L < start) continue;
            }
            result.add(item);
        }
        return result;
    }

    private static long startMillis(Context context) {
        int index = timeIndex(context);
        if (index <= 0) return 0;
        long now = System.currentTimeMillis();
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(now);
        switch (timeValues[index]) {
            case "today":
                calendar.set(Calendar.HOUR_OF_DAY, 0);
                calendar.set(Calendar.MINUTE, 0);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                return calendar.getTimeInMillis();
            case "three":
                return now - 3L * 24L * 60L * 60L * 1000L;
            case "week": {
                int firstDay = calendar.getFirstDayOfWeek();
                calendar.set(Calendar.DAY_OF_WEEK, firstDay);
                calendar.set(Calendar.HOUR_OF_DAY, 0);
                calendar.set(Calendar.MINUTE, 0);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                return calendar.getTimeInMillis();
            }
            case "month":
                calendar.set(Calendar.DAY_OF_MONTH, 1);
                calendar.set(Calendar.HOUR_OF_DAY, 0);
                calendar.set(Calendar.MINUTE, 0);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                return calendar.getTimeInMillis();
            case "year":
                calendar.set(Calendar.DAY_OF_YEAR, 1);
                calendar.set(Calendar.HOUR_OF_DAY, 0);
                calendar.set(Calendar.MINUTE, 0);
                calendar.set(Calendar.SECOND, 0);
                calendar.set(Calendar.MILLISECOND, 0);
                return calendar.getTimeInMillis();
            default:
                return 0;
        }
    }
}
