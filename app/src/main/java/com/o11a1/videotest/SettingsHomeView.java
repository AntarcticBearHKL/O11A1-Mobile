package com.o11a1.videotest;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.widget.CompoundButton;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Settings tab, mirroring the iOS settings page: no page title, flat
 * small-radius rows, two-line sliders, and bottom drawers for choices.
 */
final class SettingsHomeView extends FrameLayout implements SideLyingMode.Listener {
    interface Host {
        boolean settingsLoggedIn();
        void settingsLogin();
        void settingsLogout();
        void settingsGridChanged(boolean grid);
        void settingsPreviewChanged(boolean enabled);
        void settingsThemeChanged();
        void settingsFeedFilterChanged();
    }

    private interface Picker {
        void onPick(int index);
    }

    private final Context context;
    private final Host host;
    private final LinearLayout list;
    private final String[] themeLabels = {"跟随系统", "浅色", "深色"};
    private final String[] themeValues = {"system", "light", "dark"};
    private final String[] qualityLabels = {"4K", "1080P60", "1080P+", "1080P",
        "720P60", "720P", "480P", "360P"};
    private final int[] qualityValues = {120, 116, 112, 80, 74, 64, 32, 16};
    private final String[] layoutLabels = {"单列大卡", "双列瀑布"};
    private TextView themeValue;
    private TextView qualityValue;
    private TextView layoutValue;
    private TextView timeValue;
    private Switch sideLyingToggle;
    private Dialog drawer;

    SettingsHomeView(Context context, Host host) {
        super(context);
        this.context = context;
        this.host = host;
        SideLyingMode.addListener(this);
        setBackgroundColor(NativeTheme.background(context));

        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT,
            LayoutParams.MATCH_PARENT));
        final boolean[] barHidden = {false};
        scroll.setOnScrollChangeListener((v, sx, sy, oldX, oldY) -> {
            int dy = sy - oldY;
            if (Math.abs(dy) < 3) return;
            boolean hide = dy > 0 && sy > dp(20);
            if (sy <= 8) hide = false;
            if (hide != barHidden[0] || dy < 0) {
                barHidden[0] = hide;
                if (context instanceof MainActivity) {
                    ((MainActivity) context).setBottomBarHidden(hide);
                }
            }
        });

        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(2), statusBar() + dp(8), dp(2),
            dp(118) + navigationBar());
        scroll.addView(list, new ScrollView.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        rebuild();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (list.getChildCount() > 0) rebuild();
    }

    @Override public void onSideLyingChanged(boolean enabled) {
        if (sideLyingToggle != null) {
            sideLyingToggle.setChecked(enabled);
        }
    }

    private void rebuild() {
        list.removeAllViews();

        addSection("外观");
        themeValue = addNavigation("色彩主题", themeLabel(), this::showThemeDrawer);
        sideLyingToggle = addToggle("侧躺模式", SideLyingMode.enabled(context),
            (button, checked) -> SideLyingMode.setEnabled(context, checked));
        addToggle("无摩擦模式", FrictionlessSettings.enabled(context),
            (button, checked) -> FrictionlessSettings.setEnabled(context, checked));
        addSpeedSlider();

        addSection("播放");
        qualityValue = addNavigation("播放", qualityLabel(NativeTheme.quality(context)),
            this::showQualityDrawer);

        addSection("播放列表");
        layoutValue = addNavigation("首页布局",
            NativeTheme.prefs(context).getBoolean("home_grid", false)
                ? layoutLabels[1] : layoutLabels[0], this::showLayoutDrawer);
        addToggle("过滤看过的", FeedFilterSettings.filterWatched(context),
            (button, checked) -> {
                FeedFilterSettings.setFilterWatched(context, checked);
                host.settingsFeedFilterChanged();
            });
        timeValue = addNavigation("时间筛选",
            FeedFilterSettings.timeTitle(context), this::showTimeFilterDrawer);
        addToggle("自动播放预览",
            NativeTheme.prefs(context).getBoolean("feed_preview", true),
            (button, checked) -> {
                NativeTheme.prefs(context).edit()
                    .putBoolean("feed_preview", checked).apply();
                host.settingsPreviewChanged(checked);
            });

        addSection("弹幕");
        addToggle("弹幕显示",
            NativeTheme.prefs(context).getBoolean("danmaku_enabled", true),
            (button, checked) -> NativeTheme.prefs(context).edit()
                .putBoolean("danmaku_enabled", checked).apply());

        addLogout();
    }

    // MARK: - Rows

    private void addSection(String title) {
        TextView header = new TextView(context);
        header.setText(title);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        header.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        header.setTextColor(NativeTheme.tertiary(context));
        header.setPadding(dp(8), dp(12), dp(8), dp(6));
        list.addView(header, new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private TextView addNavigation(String title, String value, Runnable action) {
        LinearLayout row = row();
        TextView titleView = titleView(title);
        row.addView(titleView, new LinearLayout.LayoutParams(0,
            LayoutParams.WRAP_CONTENT, 1f));
        TextView valueView = valueView(value);
        row.addView(valueView, new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        TextView chevron = new TextView(context);
        chevron.setText("\u203A");
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        chevron.setTextColor(NativeTheme.tertiary(context));
        LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        chevronParams.leftMargin = dp(6);
        row.addView(chevron, chevronParams);
        row.setOnClickListener(v -> action.run());
        list.addView(row, rowParams());
        return valueView;
    }

    private Switch addToggle(String title, boolean isOn,
                           CompoundButton.OnCheckedChangeListener listener) {
        LinearLayout row = row();
        TextView titleView = titleView(title);
        row.addView(titleView, new LinearLayout.LayoutParams(0,
            LayoutParams.WRAP_CONTENT, 1f));
        Switch toggle = new Switch(context);
        toggle.setShowText(false);
        toggle.setChecked(isOn);
        ColorStateList track = new ColorStateList(
            new int[][]{{android.R.attr.state_checked}, new int[]{}},
            new int[]{NativeTheme.navBlue(context), 0x33000000});
        toggle.setTrackTintList(track);
        toggle.setThumbTintList(ColorStateList.valueOf(Color.WHITE));
        toggle.setPadding(0, 0, 0, 0);
        toggle.setOnCheckedChangeListener(listener);
        row.setOnClickListener(v -> toggle.toggle());
        row.addView(toggle, new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        list.addView(row, rowParams());
        return toggle;
    }

    private void addSpeedSlider() {
        LinearLayout holder = new LinearLayout(context);
        holder.setOrientation(LinearLayout.VERTICAL);
        holder.setPadding(dp(8), dp(8), dp(8), dp(8));

        LinearLayout titleRow = new LinearLayout(context);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleView = titleView("滚动速度");
        titleRow.addView(titleView, new LinearLayout.LayoutParams(0,
            LayoutParams.WRAP_CONTENT, 1f));
        TextView valueView = valueView(
            speedLabel(FrictionlessSettings.multiplier(context)));
        titleRow.addView(valueView, new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        holder.addView(titleRow, new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        SettingsBarSlider bar = new SettingsBarSlider(context);
        bar.setValue(speedFraction(FrictionlessSettings.multiplier(context)));
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, dp(34));
        barParams.topMargin = dp(2);
        holder.addView(bar, barParams);
        bar.setOnValueChangedListener(value -> {
            valueView.setText(speedLabel(speedValue(value)));
            FrictionlessSettings.setMultiplier(context, speedValue(value));
        });

        LinearLayout.LayoutParams holderParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        holderParams.bottomMargin = dp(4);
        list.addView(holder, holderParams);
    }

    private void addLogout() {
        TextView button = new TextView(context);
        button.setText("退出登录");
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(0xFFFF3B30);
        button.setGravity(Gravity.CENTER);
        GradientDrawable background = new GradientDrawable();
        background.setColor(Color.TRANSPARENT);
        background.setCornerRadius(dp(6));
        background.setStroke(Math.max(1, dp(1.2f)), 0xCCFF3B30);
        button.setBackground(background);
        button.setOnClickListener(v -> {
            if (host.settingsLoggedIn()) host.settingsLogout();
            else host.settingsLogin();
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, dp(54));
        params.topMargin = dp(10);
        params.bottomMargin = dp(24);
        list.addView(button, params);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(8), 0, dp(10), 0);
        row.setClickable(true);
        return row;
    }

    private LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, dp(52));
        params.bottomMargin = dp(4);
        return params;
    }

    private TextView titleView(String text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        view.setTextColor(NativeTheme.foreground(context));
        view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setMaxLines(1);
        return view;
    }

    private TextView valueView(String text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        view.setTextColor(NativeTheme.secondary(context));
        view.setGravity(Gravity.END);
        view.setMaxLines(1);
        return view;
    }

    private int rowColor() {
        return NativeTheme.isDark(context) ? 0x14FFFFFF : 0x0A000000;
    }

    // MARK: - Drawers

    private void showThemeDrawer() {
        int selected = 0;
        String current = NativeTheme.themeMode(context);
        for (int i = 0; i < themeValues.length; i++) {
            if (themeValues[i].equals(current)) selected = i;
        }
        showDrawer(themeLabels, selected, index -> {
            NativeTheme.setThemeMode(context, themeValues[index]);
            if (themeValue != null) themeValue.setText(themeLabels[index]);
            host.settingsThemeChanged();
        });
    }

    private void showQualityDrawer() {
        int selected = 3;
        int current = NativeTheme.quality(context);
        for (int i = 0; i < qualityValues.length; i++) {
            if (qualityValues[i] == current) selected = i;
        }
        showDrawer(qualityLabels, selected, index -> {
            NativeTheme.setQuality(context, qualityValues[index]);
            if (qualityValue != null) qualityValue.setText(qualityLabels[index]);
            Toast.makeText(context, "已设为 " + qualityLabels[index],
                Toast.LENGTH_SHORT).show();
        });
    }

    private void showLayoutDrawer() {
        boolean grid = NativeTheme.prefs(context).getBoolean("home_grid", false);
        showDrawer(layoutLabels, grid ? 1 : 0, index -> {
            boolean next = index == 1;
            NativeTheme.prefs(context).edit().putBoolean("home_grid", next).apply();
            if (layoutValue != null) layoutValue.setText(layoutLabels[index]);
            host.settingsGridChanged(next);
        });
    }

    private void showTimeFilterDrawer() {
        showDrawer(FeedFilterSettings.timeLabels,
            FeedFilterSettings.timeIndex(context), index -> {
                FeedFilterSettings.setTimeIndex(context, index);
                if (timeValue != null) {
                    timeValue.setText(FeedFilterSettings.timeLabels[index]);
                }
                host.settingsFeedFilterChanged();
            });
    }

    private void showDrawer(String[] labels, int selected, final Picker picker) {
        if (drawer != null && drawer.isShowing()) drawer.dismiss();
        final Dialog dialog = new SideLyingDialog(context,
            android.R.style.Theme_Translucent_NoTitleBar);
        drawer = dialog;

        final LinearLayout sheet = new LinearLayout(context);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setClickable(true);
        sheet.setPadding(dp(12), dp(12), dp(12), dp(12) + navigationBar());
        GradientDrawable background = new GradientDrawable();
        background.setColor(NativeTheme.isDark(context) ? 0xFF141416 : 0xFFF7F7FA);
        float radius = dp(8);
        background.setCornerRadii(new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
        sheet.setBackground(background);

        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView button = new TextView(context);
            button.setText(labels[i]);
            button.setGravity(Gravity.CENTER);
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            boolean active = index == selected;
            button.setTextColor(active ? NativeTheme.navBlue(context)
                : NativeTheme.foreground(context));
            button.setBackground(NativeTheme.rounded(
                active ? NativeTheme.navSoft(context) : rowColor(), dp(6)));
            button.setOnClickListener(v -> {
                dialog.dismiss();
                picker.onPick(index);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, dp(50));
            params.bottomMargin = dp(6);
            sheet.addView(button, params);
        }

        final DrawerRoot root = new DrawerRoot(context, sheet, dialog::dismiss);
        root.setBackgroundColor(0x6B000000);
        root.setOnClickListener(v -> dialog.dismiss());
        FrameLayout.LayoutParams sheetParams = new FrameLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        sheetParams.gravity = Gravity.BOTTOM;
        root.addView(sheet, sheetParams);
        sheet.setTranslationY(getResources().getDisplayMetrics().heightPixels);
        dialog.setContentView(root);

        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setDimAmount(0f);
            window.setLayout(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        }
        dialog.show();
        if (window != null) {
            window.setLayout(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        }
        sheet.post(() -> sheet.animate().translationY(0).setDuration(220).start());
    }

    private static final class DrawerRoot extends FrameLayout {
        private final View sheet;
        private final Runnable dismiss;
        private float downY;
        private float downX;
        private boolean dragging;

        DrawerRoot(Context context, View sheet, Runnable dismiss) {
            super(context);
            this.sheet = sheet;
            this.dismiss = dismiss;
            setClickable(true);
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downY = event.getY();
                    downX = event.getX();
                    dragging = false;
                    break;
                case MotionEvent.ACTION_MOVE: {
                    float dy = event.getY() - downY;
                    float dx = event.getX() - downX;
                    if (dy > NativeTheme.dp(getContext(), 12)
                            && dy > Math.abs(dx)) {
                        dragging = true;
                        return true;
                    }
                    break;
                }
                default:
                    break;
            }
            return super.onInterceptTouchEvent(event);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (!dragging) return super.onTouchEvent(event);
            float dy = Math.max(0, event.getY() - downY);
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_MOVE) {
                sheet.setTranslationY(dy);
                return true;
            }
            if (action == MotionEvent.ACTION_UP
                    || action == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                if (dy > NativeTheme.dp(getContext(), 80)) {
                    dismiss.run();
                } else {
                    sheet.animate().translationY(0).setDuration(160).start();
                }
                return true;
            }
            return true;
        }
    }

    // MARK: - Values

    private android.content.SharedPreferences prefs() {
        return NativeTheme.prefs(context);
    }

    private String themeLabel() {
        String current = NativeTheme.themeMode(context);
        for (int i = 0; i < themeValues.length; i++) {
            if (themeValues[i].equals(current)) return themeLabels[i];
        }
        return themeLabels[0];
    }

    private static String qualityLabel(int qn) {
        if (qn >= 120) return "4K";
        if (qn >= 116) return "1080P60";
        if (qn >= 112) return "1080P+";
        if (qn >= 80) return "1080P";
        if (qn >= 74) return "720P60";
        if (qn >= 64) return "720P";
        if (qn >= 32) return "480P";
        return "360P";
    }

    private static float speedFraction(float speed) {
        float value = Math.max(FrictionlessSettings.SPEED_MIN,
            Math.min(FrictionlessSettings.SPEED_MAX, speed));
        if (value <= 1f) {
            return (value - FrictionlessSettings.SPEED_MIN)
                / (1f - FrictionlessSettings.SPEED_MIN) * 0.5f;
        }
        return 0.5f + (value - 1f)
            / (FrictionlessSettings.SPEED_MAX - 1f) * 0.5f;
    }

    private static float speedValue(float fraction) {
        float value = Math.max(0f, Math.min(1f, fraction));
        if (value <= 0.5f) {
            return FrictionlessSettings.SPEED_MIN
                + value / 0.5f * (1f - FrictionlessSettings.SPEED_MIN);
        }
        return 1f + (value - 0.5f) / 0.5f
            * (FrictionlessSettings.SPEED_MAX - 1f);
    }

    private static String speedLabel(float value) {
        return String.format(java.util.Locale.CHINA, "%.1fx", value);
    }

    private int dp(float value) {
        return NativeTheme.dp(context, value);
    }

    private int statusBar() {
        int id = getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id)
            : dp(24);
    }

    private int navigationBar() {
        int id = getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? getResources().getDimensionPixelSize(id) : 0;
    }
}
