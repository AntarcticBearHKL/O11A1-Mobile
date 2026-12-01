package com.o11a1.videotest;

import android.content.Context;
import android.content.res.ColorStateList;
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
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Flat followed-creator timeline with no top chrome, matching iOS. */
final class DynamicView extends FrameLayout {
    interface OnVideo {
        void open(VideoItem item, View source);
    }

    interface OnComments {
        void open(DynamicItem item);
    }

    private static final int ACTION_NONE = 0;
    private static final int ACTION_LOGIN = 1;
    private static final int ACTION_RETRY = 2;
    private static final int ACTION_REFRESH = 3;

    private final BiliExtras extras;
    private final Runnable onLogin;
    private final OnVideo onVideo;
    private final OnComments onComments;
    private final DynamicPostRow.OnProfile onProfile;
    private final DynamicPostRow.OnArticle onArticle;
    private final DynamicPostRow.OnLink onLink;
    private final ScrollView scroll;
    private final LinearLayout rowsView;
    private final List<DynamicItem> items = new ArrayList<>();
    private final LinearLayout loadingView;
    private final LinearLayout stateView;
    private ImageView stateIcon;
    private TextView stateTitle;
    private TextView stateDetail;
    private TextView stateButton;
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    private String offset = "";
    private boolean loading = false;
    private boolean hasMore = true;
    private boolean failed = false;
    private boolean needsLogin = false;
    private int token = 0;
    private int stateAction = ACTION_NONE;

    DynamicView(Context context, BiliExtras extras, OnVideo onVideo,
                OnComments onComments, DynamicPostRow.OnProfile onProfile,
                DynamicPostRow.OnArticle onArticle, DynamicPostRow.OnLink onLink,
                Runnable onLogin) {
        super(context);
        this.extras = extras;
        this.onVideo = onVideo;
        this.onComments = onComments;
        this.onProfile = onProfile;
        this.onArticle = onArticle;
        this.onLink = onLink;
        this.onLogin = onLogin;
        setBackgroundColor(NativeTheme.background(context));

        scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        rowsView = new LinearLayout(context);
        rowsView.setOrientation(LinearLayout.VERTICAL);
        rowsView.setPadding(0, statusBar(context) + dp(12), 0,
            dp(112) + navigationBar(context));
        scroll.addView(rowsView, new ScrollView.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        scroll.setOnScrollChangeListener((v, sx, sy, oldX, oldY) -> {
            if (loading || !hasMore || items.isEmpty()) return;
            int remaining = rowsView.getHeight() - (sy + scroll.getHeight());
            if (remaining < dp(600)) load(false);
        });
        addView(scroll, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        int topHeight = statusBar(context) + dp(18);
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

        loadingView = buildLoading(context);
        addView(loadingView, centeredParams());

        stateView = buildState(context);
        stateView.setVisibility(GONE);
        addView(stateView, centeredParams());

        showLoading();
        load(true);
    }

    private void addRow(DynamicItem item) {
        DynamicPostRow row = new DynamicPostRow(
            getContext(), this::openPost,
            (video, source) -> {
                if (onVideo != null) onVideo.open(video, source);
            },
            onProfile, onArticle, onLink);
        row.bind(item, rowsView.getChildCount() != 0);
        rowsView.addView(row, new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        items.add(item);
    }

    private void openPost(DynamicItem item, View source) {
        if (item == null) return;
        if (item.video != null && onVideo != null) {
            onVideo.open(item.video, source);
        } else if (onComments != null) {
            onComments.open(item);
        }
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
        iconWrap.setBackground(NativeTheme.rounded(
            NativeTheme.navSoft(context), dp(28)));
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
        stateButton.setBackground(NativeTheme.rounded(
            NativeTheme.navSoft(context), dp(10)));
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

    void destroy() {
        token += 1;
        pool.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }

    void reload() {
        token += 1;
        loading = false;
        offset = "";
        hasMore = true;
        failed = false;
        needsLogin = false;
        items.clear();
        rowsView.removeAllViews();
        showLoading();
        load(true);
    }

    void refreshFromTop() {
        scroll.scrollTo(0, 0);
        reload();
    }

    private void load(final boolean reset) {
        if (loading) return;
        if (!hasMore && !reset) return;
        final int requestToken = token;
        if (reset) {
            offset = "";
            hasMore = true;
        }
        loading = true;
        final String requestOffset = offset;
        pool.execute(() -> {
            JSONObject value = extras.dynamicFeed(requestOffset, "all");
            main.post(() -> apply(value, reset, requestToken));
        });
    }

    private void apply(JSONObject value, boolean reset, int requestToken) {
        if (requestToken != token) return;
        loading = false;

        if (value == null || !value.optBoolean("ok", false)) {
            failed = true;
            if (items.isEmpty()) {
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
        Set<String> seen = new HashSet<>();
        if (!reset) {
            for (DynamicItem existing : items) {
                if (existing.id != null && !existing.id.isEmpty()) seen.add(existing.id);
            }
        } else {
            items.clear();
            rowsView.removeAllViews();
        }
        JSONArray itemsArray = value.optJSONArray("items");
        if (itemsArray != null) {
            for (int i = 0; i < itemsArray.length(); i += 1) {
                JSONObject row = itemsArray.optJSONObject(i);
                if (row == null) continue;
                DynamicItem next = DynamicItem.from(row);
                if (next.id == null || next.id.isEmpty() || seen.contains(next.id)) {
                    continue;
                }
                seen.add(next.id);
                addRow(next);
            }
        }
        String nextOffset = value.optString("offset", "");
        hasMore = value.optBoolean("hasMore", false)
            && !nextOffset.isEmpty() && !nextOffset.equals(offset);
        offset = nextOffset;

        if (items.isEmpty()) {
            showState("还没有新动态",
                "关注 UP 主更新后，新视频和动态会按时间出现在这里。",
                "刷新", R.drawable.ic_nav_dynamic, ACTION_REFRESH);
        } else {
            hideTransient();
        }
    }

    private void showLoading() {
        loadingView.setVisibility(VISIBLE);
        stateView.setVisibility(GONE);
        scroll.setVisibility(INVISIBLE);
    }

    private void hideTransient() {
        loadingView.setVisibility(GONE);
        stateView.setVisibility(GONE);
        scroll.setVisibility(VISIBLE);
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
        scroll.setVisibility(INVISIBLE);
    }

    private void handleStateAction() {
        if (stateAction == ACTION_LOGIN) {
            if (onLogin != null) onLogin.run();
        } else if (stateAction == ACTION_RETRY) {
            reload();
        } else if (stateAction == ACTION_REFRESH) {
            reload();
        }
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
