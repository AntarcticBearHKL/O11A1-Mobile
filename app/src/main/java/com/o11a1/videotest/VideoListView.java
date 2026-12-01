package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CircleCrop;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class VideoListView extends FrameLayout {
    enum Mode { FOLLOWING, DYNAMIC, SPACE }

    interface OnOpen {
        void open(VideoItem item, View source);
    }

    private final BiliExtras extras;
    private final Mode mode;
    private final long mid;
    private final OnOpen onOpen;
    private final Runnable onLogin;
    private final VideoRowAdapter adapter;
    private final RecyclerView list;
    private final LayoutParams listParams;
    private final TextView status;
    private final FrameLayout spaceHeader;
    private final ImageView spaceAvatar;
    private final TextView spaceName;
    private final TextView spaceMeta;
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private int page = 1;
    private int generation = 0;
    private String order = "pubdate";
    private String dynamicOffset = "";
    private boolean dynamicDone = false;
    private boolean loading = false;
    private boolean spaceHeaderShown = false;
    private LinearLayout sortDock;
    private TextView latestSort;
    private TextView playSort;

    VideoListView(Context context, BiliExtras extras, Mode mode, long mid, OnOpen onOpen, Runnable onLogin) {
        super(context);
        this.extras = extras;
        this.mode = mode;
        this.mid = mid;
        this.onOpen = onOpen;
        this.onLogin = onLogin;
        setBackgroundColor(NativeTheme.background(context));

        LinearLayout top = new LinearLayout(context);
        top.setOrientation(LinearLayout.VERTICAL);
        top.setPadding(NativeTheme.dp(context, 20), statusBar(context) + NativeTheme.dp(context, 14),
            0, NativeTheme.dp(context, 8));
        addView(top, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(context);
        title.setText(mode == Mode.FOLLOWING ? "关注" : mode == Mode.DYNAMIC ? "动态" : "UP 主页");
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 24);
        title.setTypeface(NativeTheme.titleTypeface());
        top.addView(title);

        if (mode == Mode.SPACE) {
            spaceHeader = new FrameLayout(context);
            spaceHeader.setBackground(NativeTheme.ownerGradient(
                context, 0, NativeTheme.dp(context, 18)));
            LayoutParams headerParams = new LayoutParams(
                LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 96));
            headerParams.leftMargin = NativeTheme.dp(context, 16);
            headerParams.rightMargin = NativeTheme.dp(context, 16);
            headerParams.topMargin = statusBar(context) + NativeTheme.dp(context, 56);
            spaceHeader.setVisibility(GONE);
            addView(spaceHeader, headerParams);

            spaceAvatar = new ImageView(context);
            spaceAvatar.setBackgroundColor(NativeTheme.tertiary(context));
            LayoutParams avatarParams = new LayoutParams(
                NativeTheme.dp(context, 56), NativeTheme.dp(context, 56));
            avatarParams.leftMargin = NativeTheme.dp(context, 16);
            avatarParams.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
            spaceHeader.addView(spaceAvatar, avatarParams);

            LinearLayout info = new LinearLayout(context);
            info.setOrientation(LinearLayout.VERTICAL);
            LayoutParams infoParams = new LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            infoParams.leftMargin = NativeTheme.dp(context, 88);
            infoParams.rightMargin = NativeTheme.dp(context, 16);
            infoParams.gravity = Gravity.START | Gravity.CENTER_VERTICAL;
            spaceHeader.addView(info, infoParams);

            spaceName = new TextView(context);
            spaceName.setTextColor(NativeTheme.foreground(context));
            spaceName.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18);
            spaceName.setTypeface(NativeTheme.titleTypeface());
            spaceName.setSingleLine(true);
            spaceName.setEllipsize(android.text.TextUtils.TruncateAt.END);
            info.addView(spaceName, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            spaceMeta = new TextView(context);
            spaceMeta.setTextColor(NativeTheme.secondary(context));
            spaceMeta.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 10.5f);
            spaceMeta.setTypeface(NativeTheme.numberTypeface());
            spaceMeta.setSingleLine(true);
            spaceMeta.setEllipsize(android.text.TextUtils.TruncateAt.END);
            LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            metaParams.topMargin = NativeTheme.dp(context, 4);
            info.addView(spaceMeta, metaParams);
        } else {
            spaceHeader = null;
            spaceAvatar = null;
            spaceName = null;
            spaceMeta = null;
        }

        list = new RecyclerView(context);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setClipToPadding(false);
        adapter = new VideoRowAdapter(context, (item, source) -> {
            if (onOpen != null) onOpen.open(item, source);
        });
        list.setAdapter(adapter);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
                if (!recyclerView.canScrollVertically(1)) load();
            }
        });
        listParams = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
        listParams.topMargin = NativeTheme.dp(context, 76) + statusBar(context);
        addView(list, listParams);

        status = new TextView(context);
        status.setTextColor(NativeTheme.secondary(context));
        status.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14);
        status.setGravity(Gravity.CENTER);
        status.setVisibility(GONE);
        status.setOnClickListener(v -> {
            if (onLogin != null) onLogin.run();
        });
        LayoutParams statusParams = new LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        statusParams.gravity = Gravity.CENTER;
        addView(status, statusParams);

        if (mode == Mode.SPACE) {
            list.setPadding(0, 0, 0,
                NativeTheme.dp(context, 96) + navigationBar(context));
            buildSortDock();
        }

        load();
    }

    private void buildSortDock() {
        Context context = getContext();
        int softPink = 0xFFF6C9D5;
        int deepPink = 0xFFB65D78;
        int softBlue = 0xFFCFE8F7;
        int deepBlue = 0xFF4B7F9C;
        int[] soft = {softPink, softBlue};
        int[] deep = {deepPink, deepBlue};

        sortDock = new LinearLayout(context);
        sortDock.setOrientation(LinearLayout.HORIZONTAL);
        sortDock.setGravity(Gravity.CENTER);
        sortDock.setPadding(NativeTheme.dp(context, 5), 0,
            NativeTheme.dp(context, 5), 0);
        sortDock.setBackground(NativeTheme.glassPanel(
            context, NativeTheme.dp(context, 18)));
        sortDock.setElevation(NativeTheme.dp(context, 12));
        sortDock.setClipToOutline(true);
        LayoutParams dockParams = new LayoutParams(
            NativeTheme.dp(context, 304), NativeTheme.dp(context, 66));
        dockParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        dockParams.bottomMargin = NativeTheme.dp(context, 28) + navigationBar(context);
        addView(sortDock, dockParams);

        latestSort = sortButton("新发布", soft[0], deep[0]);
        playSort = sortButton("播放量", soft[1], deep[1]);
        latestSort.setOnClickListener(v -> setOrder("pubdate"));
        playSort.setOnClickListener(v -> setOrder("click"));
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(
            0, NativeTheme.dp(context, 52), 1f);
        first.leftMargin = NativeTheme.dp(context, 5);
        first.rightMargin = NativeTheme.dp(context, 2);
        LinearLayout.LayoutParams second = new LinearLayout.LayoutParams(
            0, NativeTheme.dp(context, 52), 1f);
        second.leftMargin = NativeTheme.dp(context, 2);
        second.rightMargin = NativeTheme.dp(context, 5);
        sortDock.addView(latestSort, first);
        sortDock.addView(playSort, second);
        updateSortButtons();
    }

    private TextView sortButton(String label, int soft, int deep) {
        TextView button = new TextView(getContext());
        button.setText(label);
        button.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16);
        button.setTypeface(NativeTheme.titleTypeface());
        button.setGravity(Gravity.CENTER);
        button.setClickable(true);
        button.setFocusable(true);
        button.setTag(new int[]{soft, deep});
        return button;
    }

    private void updateSortButtons() {
        if (latestSort == null || playSort == null) return;
        TextView[] buttons = {latestSort, playSort};
        String[] values = {"pubdate", "click"};
        boolean dark = NativeTheme.isDark(getContext());
        for (int i = 0; i < buttons.length; i += 1) {
            TextView button = buttons[i];
            int[] colors = (int[]) button.getTag();
            if (colors == null || colors.length < 2) continue;
            boolean on = order.equals(values[i]);
            button.setTextColor(on ? colors[1] : (dark ? colors[0] : colors[1]));
            if (on) {
                button.setBackground(NativeTheme.rounded(
                    colors[0], NativeTheme.dp(getContext(), 18)));
            } else {
                button.setBackground(null);
            }
        }
    }

    private void setOrder(String next) {
        if (next.equals(order)) return;
        order = next;
        generation += 1;
        loading = false;
        page = 1;
        adapter.setItems(new ArrayList<>());
        list.scrollToPosition(0);
        status.setVisibility(GONE);
        updateSortButtons();
        performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
        load();
    }

    private static int statusBar(Context context) {
        int id = context.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id) : NativeTheme.dp(context, 24);
    }

    private static int navigationBar(Context context) {
        int id = context.getResources().getIdentifier("navigation_bar_height", "dimen", "android");
        return id > 0 ? context.getResources().getDimensionPixelSize(id) : 0;
    }

    private void load() {
        if (loading || (mode == Mode.DYNAMIC && dynamicDone)) return;
        loading = true;
        if (adapter.getItemCount() == 0) {
            status.setText("正在加载…");
            status.setVisibility(VISIBLE);
        }
        final int request = page;
        final int requestGeneration = generation;
        final String requestDynamicOffset = dynamicOffset;
        final String requestOrder = order;
        pool.execute(() -> {
            JSONObject result;
            if (mode == Mode.DYNAMIC) {
                result = extras.dynamicFeed(requestDynamicOffset, "all");
            } else if (mode == Mode.SPACE) {
                result = extras.space(mid, request, requestOrder);
            } else {
                result = extras.following(request);
            }
            final JSONObject value = result;
            main.post(() -> {
                if (requestGeneration != generation) return;
                loading = false;
                if (value == null || !value.optBoolean("ok", false)) {
                    if (adapter.getItemCount() == 0) {
                        status.setText(value == null ? "加载失败" : value.optString("error", "加载失败"));
                        status.setVisibility(VISIBLE);
                    }
                    return;
                }
                List<VideoItem> rows = new ArrayList<>();
                JSONArray array = value.optJSONArray("items");
                if (array != null) {
                    for (int i = 0; i < array.length(); i++) {
                        JSONObject row = array.optJSONObject(i);
                        if (row != null) rows.add(VideoItem.from(row));
                    }
                }
                if (mode == Mode.SPACE && !spaceHeaderShown) {
                    updateSpaceHeader(value);
                }
                adapter.append(rows);
                page += 1;
                if (mode == Mode.DYNAMIC) {
                    String nextOffset = value.optString("offset", "");
                    dynamicDone = nextOffset.isEmpty()
                        || !value.optBoolean("hasMore", false)
                        || nextOffset.equals(dynamicOffset);
                    dynamicOffset = nextOffset;
                }
                status.setVisibility(rows.isEmpty() && adapter.getItemCount() == 0 ? VISIBLE : GONE);
            });
        });
    }

    private void updateSpaceHeader(JSONObject value) {
        if (spaceHeader == null) return;
        String name = value.optString("name", "");
        String face = value.optString("face", "");
        String sign = value.optString("sign", "");
        long follower = value.optLong("follower", 0);
        if (name.isEmpty() && face.isEmpty() && sign.isEmpty() && follower <= 0) return;
        spaceName.setText(name.isEmpty() ? "UP 主" : name);
        StringBuilder meta = new StringBuilder();
        if (follower > 0) meta.append(NativeTheme.count(follower)).append(" 粉丝");
        if (!sign.isEmpty()) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(sign);
        }
        spaceMeta.setText(meta.toString());
        if (!face.isEmpty()) {
            Glide.with(getContext()).load(face).transform(new CircleCrop()).into(spaceAvatar);
        }
        spaceHeader.setBackground(NativeTheme.ownerGradient(
            getContext(), follower, NativeTheme.dp(getContext(), 18)));
        spaceHeader.setVisibility(VISIBLE);
        spaceHeaderShown = true;
        listParams.topMargin = statusBar(getContext()) + NativeTheme.dp(getContext(), 160);
        list.setLayoutParams(listParams);
    }

    void reload() {
        generation += 1;
        loading = false;
        adapter.setItems(new ArrayList<>());
        page = 1;
        dynamicOffset = "";
        dynamicDone = false;
        load();
    }

    void destroy() {
        pool.shutdownNow();
    }
}
