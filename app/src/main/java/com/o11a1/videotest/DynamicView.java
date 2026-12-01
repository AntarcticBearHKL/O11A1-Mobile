package com.o11a1.videotest;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Followed creators' latest videos and posts, matching the iOS dynamic tab. */
final class DynamicView extends FrameLayout {
    interface OnVideo {
        void open(VideoItem item, View source);
    }

    private static final int ACTION_NONE = 0;
    private static final int ACTION_LOGIN = 1;
    private static final int ACTION_RETRY = 2;
    private static final int ACTION_REFRESH = 3;

    private final BiliExtras extras;
    private final Runnable onLogin;
    private final DynamicPostAdapter adapter;
    private final RecyclerView list;
    private final ImageView refresh;
    private final TextView[] tabs = new TextView[3];
    private final LinearLayout loadingView;
    private final LinearLayout stateView;
    private ImageView stateIcon;
    private TextView stateTitle;
    private TextView stateDetail;
    private TextView stateButton;
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private final String[] filterLabels = {"全部", "视频", "图文"};
    private final String[] filterValues = {"all", "video", "image"};

    private String filter = "all";
    private int page = 1;
    private boolean loading = false;
    private boolean hasMore = true;
    private boolean failed = false;
    private boolean needsLogin = false;
    private int token = 0;
    private int fillPasses = 0;
    private int stateAction = ACTION_NONE;

    DynamicView(Context context, BiliExtras extras, OnVideo onVideo, Runnable onLogin) {
        super(context);
        this.extras = extras;
        this.onLogin = onLogin;
        setBackgroundColor(NativeTheme.background(context));

        LinearLayout filterRow = new LinearLayout(context);
        filterRow.setOrientation(LinearLayout.HORIZONTAL);
        filterRow.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams filterParams = new LayoutParams(
            LayoutParams.WRAP_CONTENT, dp(30));
        filterParams.leftMargin = dp(18);
        filterParams.topMargin = statusBar(context) + dp(12);
        addView(filterRow, filterParams);
        for (int i = 0; i < tabs.length; i += 1) {
            TextView tab = new TextView(context);
            tab.setText(filterLabels[i]);
            tab.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tab.setTypeface(NativeTheme.titleTypeface());
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(14), 0, dp(14), 0);
            final int index = i;
            tab.setOnClickListener(v -> selectFilter(index));
            LinearLayout.LayoutParams tabParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, dp(30));
            if (i > 0) tabParams.leftMargin = dp(6);
            filterRow.addView(tab, tabParams);
            tabs[i] = tab;
        }

        refresh = new ImageView(context);
        refresh.setImageResource(R.drawable.ic_refresh);
        refresh.setScaleType(ImageView.ScaleType.FIT_CENTER);
        refresh.setPadding(dp(7), dp(7), dp(7), dp(7));
        refresh.setColorFilter(NativeTheme.tertiary(context));
        refresh.setOnClickListener(v -> refreshNow());
        LayoutParams refreshParams = new LayoutParams(dp(30), dp(30));
        refreshParams.gravity = Gravity.TOP | Gravity.END;
        refreshParams.rightMargin = dp(18);
        refreshParams.topMargin = statusBar(context) + dp(12);
        addView(refresh, refreshParams);

        list = new RecyclerView(context);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setClipToPadding(false);
        list.setBackgroundColor(Color.TRANSPARENT);
        adapter = new DynamicPostAdapter((item, source) -> {
            if (onVideo != null) onVideo.open(item, source);
        });
        list.setAdapter(adapter);
        list.setPadding(0, 0, 0, dp(112) + navigationBar(context));
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(RecyclerView view, int dx, int dy) {
                if (!loading && hasMore && adapter.size() > 0
                    && !view.canScrollVertically(1)) {
                    load(false);
                }
            }
        });
        LayoutParams listParams = new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        listParams.topMargin = statusBar(context) + dp(50);
        addView(list, listParams);

        loadingView = buildLoading(context);
        addView(loadingView, centeredParams());

        stateView = buildState(context);
        stateView.setVisibility(GONE);
        addView(stateView, centeredParams());

        applyTabStyles();
        showLoading();
        load(true);
    }

    private LinearLayout buildLoading(Context context) {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setGravity(Gravity.CENTER_HORIZONTAL);
        ProgressBar spinner = new ProgressBar(context);
        spinner.setIndeterminateTintList(
            ColorStateList.valueOf(NativeTheme.secondary(context)));
        view.addView(spinner, new LinearLayout.LayoutParams(dp(24), dp(24)));
        TextView label = new TextView(context);
        label.setText("正在同步关注动态…");
        label.setTextColor(NativeTheme.secondary(context));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = dp(10);
        view.addView(label, labelParams);
        return view;
    }

    private LinearLayout buildState(Context context) {
        LinearLayout view = new LinearLayout(context);
        view.setOrientation(LinearLayout.VERTICAL);
        view.setGravity(Gravity.CENTER_HORIZONTAL);
        view.setPadding(dp(40), 0, dp(40), 0);

        FrameLayout iconWrap = new FrameLayout(context);
        GradientDrawable iconBg = NativeTheme.rounded(NativeTheme.navSoft(context), dp(28));
        iconWrap.setBackground(iconBg);
        view.addView(iconWrap, new LinearLayout.LayoutParams(dp(56), dp(56)));

        stateIcon = new ImageView(context);
        stateIcon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams iconParams = new FrameLayout.LayoutParams(dp(24), dp(24));
        iconParams.gravity = Gravity.CENTER;
        iconWrap.addView(stateIcon, iconParams);

        stateTitle = new TextView(context);
        stateTitle.setTextColor(NativeTheme.foreground(context));
        stateTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        stateTitle.setTypeface(NativeTheme.titleTypeface());
        stateTitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        titleParams.topMargin = dp(16);
        view.addView(stateTitle, titleParams);

        stateDetail = new TextView(context);
        stateDetail.setTextColor(NativeTheme.secondary(context));
        stateDetail.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        stateDetail.setGravity(Gravity.CENTER);
        stateDetail.setMaxLines(4);
        stateDetail.setMaxWidth(dp(260));
        LinearLayout.LayoutParams detailParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        detailParams.topMargin = dp(6);
        view.addView(stateDetail, detailParams);

        stateButton = new TextView(context);
        stateButton.setTextColor(NativeTheme.navBlue(context));
        stateButton.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        stateButton.setTypeface(NativeTheme.titleTypeface());
        stateButton.setGravity(Gravity.CENTER);
        stateButton.setPadding(dp(18), 0, dp(18), 0);
        stateButton.setBackground(NativeTheme.rounded(NativeTheme.navSoft(context), dp(10)));
        stateButton.setOnClickListener(v -> handleStateAction());
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, dp(36));
        buttonParams.topMargin = dp(18);
        view.addView(stateButton, buttonParams);
        return view;
    }

    private LayoutParams centeredParams() {
        LayoutParams params = new LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.CENTER;
        return params;
    }

    private void applyTabStyles() {
        for (int i = 0; i < tabs.length; i += 1) {
            boolean active = filterValues[i].equals(filter);
            tabs[i].setTextColor(active
                ? NativeTheme.navBlue(getContext())
                : NativeTheme.secondary(getContext()));
            if (active) {
                tabs[i].setBackground(NativeTheme.rounded(
                    NativeTheme.navSoft(getContext()), dp(10)));
            } else {
                tabs[i].setBackground(null);
            }
        }
    }

    private void selectFilter(int index) {
        if (index < 0 || index >= filterValues.length) return;
        if (filterValues[index].equals(filter)) return;
        filter = filterValues[index];
        applyTabStyles();
        token += 1;
        loading = false;
        page = 1;
        hasMore = true;
        fillPasses = 0;
        failed = false;
        needsLogin = false;
        adapter.setItems(new ArrayList<>());
        list.scrollToPosition(0);
        showLoading();
        updateRefresh();
        load(true);
    }

    private void refreshNow() {
        if (loading) return;
        token += 1;
        loading = false;
        page = 1;
        hasMore = true;
        fillPasses = 0;
        failed = false;
        needsLogin = false;
        if (adapter.size() == 0) showLoading();
        updateRefresh();
        load(true);
    }

    void destroy() {
        token += 1;
        pool.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }

    void reload() {
        token += 1;
        loading = false;
        page = 1;
        hasMore = true;
        fillPasses = 0;
        failed = false;
        needsLogin = false;
        adapter.setItems(new ArrayList<>());
        showLoading();
        updateRefresh();
        load(true);
    }

    private void load(final boolean reset) {
        if (loading) return;
        if (!hasMore && !reset) return;
        final int requestToken = token;
        if (reset) {
            page = 1;
            hasMore = true;
        }
        loading = true;
        updateRefresh();
        final int requestPage = page;
        final String requestFilter = filter;
        pool.execute(() -> {
            JSONObject value = extras.dynamicFeed(requestPage, requestFilter);
            main.post(() -> apply(value, reset, requestToken, requestPage));
        });
    }

    private void apply(JSONObject value, boolean reset, int requestToken, int requestPage) {
        if (requestToken != token) return;
        loading = false;
        updateRefresh();

        if (value == null || !value.optBoolean("ok", false)) {
            failed = true;
            if (adapter.size() == 0) {
                needsLogin = value != null && value.optBoolean("needLogin", false);
                String message = value == null ? "加载失败"
                    : value.optString("error", "加载失败");
                if (needsLogin) {
                    showState("登录后查看关注动态",
                        "登录后同步关注 UP 主的新视频和动态。",
                        "去登录", R.drawable.ic_nav_my, ACTION_LOGIN);
                } else {
                    showState("动态加载失败", message, "重试",
                        R.drawable.ic_refresh, ACTION_RETRY);
                }
            }
            return;
        }

        failed = false;
        needsLogin = false;
        List<DynamicItem> rows = new ArrayList<>();
        JSONArray items = value.optJSONArray("items");
        if (items != null) {
            for (int i = 0; i < items.length(); i += 1) {
                JSONObject row = items.optJSONObject(i);
                if (row != null) rows.add(DynamicItem.from(row));
            }
        }
        if (reset) {
            adapter.setItems(rows);
        } else {
            adapter.append(rows);
        }
        hasMore = value.optBoolean("hasMore", rows.size() >= 20);
        page = requestPage + 1;

        if (adapter.size() == 0) {
            if (fillNextPage()) {
                showLoading();
            } else {
                showState("还没有新动态",
                    "关注 UP 主更新后，新视频和动态会按时间出现在这里。",
                    "刷新", R.drawable.ic_nav_dynamic, ACTION_REFRESH);
            }
        } else {
            hideTransient();
            fillNextPage();
        }
    }

    private boolean fillNextPage() {
        if ("all".equals(filter) || adapter.size() >= 8 || !hasMore || fillPasses >= 6) {
            return false;
        }
        fillPasses += 1;
        final int scheduledToken = token;
        list.postDelayed(() -> {
            if (scheduledToken == token && !loading && hasMore) load(false);
        }, 120);
        return true;
    }

    private void showLoading() {
        loadingView.setVisibility(VISIBLE);
        stateView.setVisibility(GONE);
        list.setVisibility(INVISIBLE);
    }

    private void hideTransient() {
        loadingView.setVisibility(GONE);
        stateView.setVisibility(GONE);
        list.setVisibility(VISIBLE);
    }

    private void showState(String title, String detail, String action,
                           int iconRes, int actionKind) {
        stateTitle.setText(title);
        stateDetail.setText(detail);
        stateButton.setText(action);
        stateButton.setVisibility(action == null || action.isEmpty() ? GONE : VISIBLE);
        stateIcon.setImageResource(iconRes);
        stateIcon.setColorFilter(NativeTheme.navBlue(getContext()));
        stateAction = actionKind;
        stateView.setVisibility(VISIBLE);
        loadingView.setVisibility(GONE);
        list.setVisibility(INVISIBLE);
    }

    private void handleStateAction() {
        if (stateAction == ACTION_LOGIN) {
            if (onLogin != null) onLogin.run();
        } else if (stateAction == ACTION_RETRY) {
            reload();
        } else if (stateAction == ACTION_REFRESH) {
            refreshNow();
        }
    }

    private void updateRefresh() {
        refresh.setEnabled(!loading);
        refresh.setAlpha(loading ? 0.35f : 1f);
    }

    private int dp(float value) {
        return NativeTheme.dp(getContext(), value);
    }

    private static int statusBar(Context context) {
        int id = context.getResources().getIdentifier(
            "status_bar_height", "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id)
            : NativeTheme.dp(context, 24);
    }

    private static int navigationBar(Context context) {
        int id = context.getResources().getIdentifier(
            "navigation_bar_height", "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id) : 0;
    }
}
