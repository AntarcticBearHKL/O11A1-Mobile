package com.o11a1.videotest;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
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
    private final ScrollView scroll;
    private final String[] themeLabels = {"跟随系统", "浅色", "深色"};
    private final String[] themeValues = {"system", "light", "dark"};
    private final String[] qualityLabels = {"4K", "1080P60", "1080P+", "1080P",
        "720P60", "720P", "480P", "360P"};
    private final int[] qualityValues = {120, 116, 112, 80, 74, 64, 32, 16};
    private final String[] layoutLabels = {"单列大卡", "双列瀑布"};
    private final int[] macaronAccents = {
        0xFFDB5472, 0xFFEB8A4C, 0xFFC29A24,
        0xFF339966, 0xFF3D80D1, 0xFF8066C7
    };
    private final int[] macaronSoft = {
        0xFFFFDDE5, 0xFFFFE8D9, 0xFFFFF2CE,
        0xFFDCF3E7, 0xFFDCEAFF, 0xFFEDE7FF
    };
    private int sectionIndex = 0;
    private int sectionAccent = macaronAccents[0];
    private int sectionSoft = macaronSoft[0];
    private TextView themeValue;
    private TextView qualityValue;
    private TextView layoutValue;
    private TextView timeValue;
    private SettingsToggle sideLyingToggle;
    private Dialog drawer;

    SettingsHomeView(Context context, Host host) {
        super(context);
        this.context = context;
        this.host = host;
        SideLyingMode.addListener(this);
        setBackgroundColor(NativeTheme.background(context));

        scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT,
            LayoutParams.MATCH_PARENT));

        list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(2), statusBar() + dp(8), dp(2),
            dp(118) + navigationBar());
        scroll.addView(list, new ScrollView.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        int topHeight = statusBar() + dp(18);
        FrostedBackdropView topBlur = new FrostedBackdropView(context);
        topBlur.setClickable(false);
        addView(topBlur, new LayoutParams(LayoutParams.MATCH_PARENT, topHeight));
        View fade = new View(context);
        GradientDrawable fadeDrawable = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x00FFFFFF & NativeTheme.background(context),
                NativeTheme.background(context)});
        fade.setBackground(fadeDrawable);
        fade.setClickable(false);
        addView(fade, new LayoutParams(LayoutParams.MATCH_PARENT, topHeight));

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
        int keepY = scroll.getScrollY();
        sectionIndex = 0;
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
        scroll.post(() -> scroll.scrollTo(0, keepY));
    }

    // MARK: - Rows

    private void addSection(String title) {
        if (list.getChildCount() > 0) {
            addDivider();
        }
        int index = sectionIndex % macaronAccents.length;
        sectionAccent = macaronAccents[index];
        sectionSoft = macaronSoft[index];
        sectionIndex += 1;
        TextView header = new TextView(context);
        header.setText(title);
        header.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        header.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        header.setTextColor(NativeTheme.foreground(context));
        header.setPadding(dp(8), dp(16), dp(8), dp(8));
        list.addView(header, new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private TextView addNavigation(String title, String value, Runnable action) {
        int accent = accentColor();
        LinearLayout row = row();
        TextView titleView = titleView(title);
        titleView.setTextColor(accent);
        row.addView(titleView, new LinearLayout.LayoutParams(0,
            LayoutParams.WRAP_CONTENT, 1f));
        TextView valueView = valueView(value);
        row.addView(valueView, new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
        TextView chevron = new TextView(context);
        chevron.setText("\u203A");
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        chevron.setTextColor(accent);
        LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        chevronParams.leftMargin = dp(6);
        row.addView(chevron, chevronParams);
        row.setOnClickListener(v -> action.run());
        list.addView(row, rowParams());        return valueView;
    }

    private SettingsToggle addToggle(String title, boolean isOn,
                                     SettingsToggle.OnCheckedChangeListener listener) {
        int accent = accentColor();
        int soft = softColor();
        LinearLayout row = row();
        TextView titleView = titleView(title);
        titleView.setTextColor(accent);
        row.addView(titleView, new LinearLayout.LayoutParams(0,
            LayoutParams.WRAP_CONTENT, 1f));
        SettingsToggle toggle = new SettingsToggle(context);
        toggle.setChecked(isOn);
        toggle.setAccentColor(accent, soft);
        toggle.setContentDescription(title);
        toggle.setOnCheckedChangeListener(listener);
        row.setOnClickListener(v -> toggle.toggle());
        row.addView(toggle, new LinearLayout.LayoutParams(dp(76), dp(52)));
        list.addView(row, rowParams());        return toggle;
    }

    private void addSpeedSlider() {
        int accent = accentColor();
        int soft = softColor();
        SettingsBarSlider bar = new SettingsBarSlider(context);
        bar.setAccentColor(accent, soft);
        bar.configure("滚动速度",
            speedLabel(FrictionlessSettings.multiplier(context)),
            speedFraction(FrictionlessSettings.multiplier(context)));
        bar.setOnValueChangedListener(value -> {
            bar.setValueText(speedLabel(speedValue(value)));
            FrictionlessSettings.setMultiplier(context, speedValue(value));
        });
        LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, dp(52));
        barParams.leftMargin = dp(8);
        barParams.rightMargin = dp(10);
        barParams.bottomMargin = dp(4);
        list.addView(bar, barParams);    }

    private void addLogout() {
        if (list.getChildCount() > 0) {
            addDivider();
        }
        TextView button = new TextView(context);
        button.setText("退出登录");
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(0xFFC24762);
        button.setGravity(Gravity.CENTER);
        GradientDrawable background = new GradientDrawable();
        background.setColor(0xFFFFDDE5);
        background.setCornerRadius(dp(6));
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

    private void addDivider() {
        View divider = new View(context);
        divider.setBackgroundColor(NativeTheme.commentSeparator(context));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, Math.max(1, dp(0.5f)));
        params.leftMargin = dp(10);
        params.rightMargin = dp(10);
        params.topMargin = dp(8);
        list.addView(divider, params);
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

    private int accentColor() {
        return sectionAccent;
    }

    private int softColor() {
        return sectionSoft;
    }

    private TextView titleView(String text) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        view.setTextColor(optionTextColor());
        view.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        view.setMaxLines(1);
        return view;
    }

    private int optionTextColor() {
        return (NativeTheme.foreground(context) & 0x00FFFFFF) | 0xC0000000;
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

        final boolean[] closed = {false};
        final Runnable close = () -> {
            if (closed[0]) return;
            closed[0] = true;
            sheet.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            dialog.dismiss();
        };
        dialog.setOnDismissListener(d -> {
            if (closed[0]) return;
            closed[0] = true;
            if (sheet.isAttachedToWindow()) {
                sheet.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            }
        });

        for (int i = 0; i < labels.length; i++) {
            final int index = i;
            TextView button = new TextView(context);
            button.setText(labels[i]);
            button.setGravity(Gravity.CENTER);
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            boolean active = index == selected;
            button.setTextColor(active ? NativeTheme.navBlue(context)
                : NativeTheme.secondary(context));
            GradientDrawable outline = new GradientDrawable();
            outline.setColor(active ? NativeTheme.navSoft(context) : Color.TRANSPARENT);
            outline.setCornerRadius(dp(6));
            int navBlue = NativeTheme.navBlue(context);
            outline.setStroke(Math.max(1, dp(1)), active
                ? ((navBlue & 0x00FFFFFF) | 0x66000000)
                : NativeTheme.hairline(context));
            button.setBackground(outline);
            button.setOnClickListener(v -> {
                close.run();
                picker.onPick(index);
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, dp(50));
            params.bottomMargin = dp(6);
            sheet.addView(button, params);
        }

        final DrawerRoot root = new DrawerRoot(context, sheet, close);
        root.setBackgroundColor(0x6B000000);
        root.setOnClickListener(v -> close.run());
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
        sheet.post(() -> {
            sheet.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
            sheet.animate().translationY(0).setDuration(220).start();
        });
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
