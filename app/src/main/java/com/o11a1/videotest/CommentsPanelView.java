package com.o11a1.videotest;

import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;
import androidx.viewpager2.widget.ViewPager2;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CircleCrop;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.IntConsumer;

/**
 * Embedded comments page, ported from iOS CommentsPanelViewController. Rows
 * use the same 50/50 header split, 20dp gutters, 26dp line height, inline
 * replies, comment images and the full-screen zoom pager.
 */
final class CommentsPanelView extends FrameLayout {
    private final Context context;
    private final BiliExtras extras;
    private final long aid;
    private final RecyclerView list;
    private final CommentAdapter adapter = new CommentAdapter();
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<Long, ReplyState> replyStates = new HashMap<>();
    private final TextView status;
    private final LinearLayout sortDock;
    private final TextView latest;
    private final TextView hot;
    private int page = 1;
    private int sort = 1;
    private boolean loading = false;
    private boolean hasMore = true;
    private boolean destroyed = false;
    private IntConsumer swipeListener;
    private ContentScrollListener scrollListener;
    private float swipeStartX = 0;
    private float swipeStartY = 0;
    private boolean swiping = false;
    private float swipeVelocityX = 0;
    private long swipeLastAt = 0;

    CommentsPanelView(Context context, BiliApi api, BiliExtras extras, long aid) {
        super(context);
        this.context = context;
        this.extras = extras;
        this.aid = aid;
        setBackgroundColor(NativeTheme.surface(context));
        setClickable(true);

        FrameLayout headerBar = new FrameLayout(context);
        headerBar.setBackgroundColor(NativeTheme.isDark(context)
            ? 0x94000000 : 0x57FFFFFF);
        LayoutParams headerParams = new LayoutParams(
            LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 56));
        headerParams.gravity = Gravity.TOP;
        addView(headerBar, headerParams);
        View headerLine = new View(context);
        headerLine.setBackgroundColor(NativeTheme.hairline(context));
        LayoutParams headerLineParams = new LayoutParams(
            LayoutParams.MATCH_PARENT, Math.max(1, NativeTheme.dp(context, 0.5f)));
        headerLineParams.gravity = Gravity.BOTTOM;
        headerLineParams.leftMargin = NativeTheme.dp(context, 18);
        headerLineParams.rightMargin = NativeTheme.dp(context, 18);
        headerBar.addView(headerLine, headerLineParams);

        TextView heading = new TextView(context);
        heading.setText("评论");
        heading.setTextColor(NativeTheme.foreground(context));
        heading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        heading.setTypeface(NativeTheme.titleTypeface());
        LayoutParams headingParams = new LayoutParams(LayoutParams.WRAP_CONTENT,
            NativeTheme.dp(context, 36));
        headingParams.leftMargin = NativeTheme.dp(context, 18);
        headingParams.topMargin = NativeTheme.dp(context, 10);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        addView(heading, headingParams);

        // The embedded comments dock matches iOS: no glass plate and no black
        // selected pill, only two compact text choices with a bold active one.
        sortDock = new LinearLayout(context);
        sortDock.setOrientation(LinearLayout.HORIZONTAL);
        sortDock.setGravity(Gravity.CENTER);
        sortDock.setPadding(NativeTheme.dp(context, 5), 0,
            NativeTheme.dp(context, 5), 0);
        sortDock.setBackground(null);
        sortDock.setElevation(0);
        LayoutParams dockParams = new LayoutParams(
            NativeTheme.dp(context, 105), NativeTheme.dp(context, 36));
        dockParams.gravity = Gravity.TOP | Gravity.END;
        dockParams.topMargin = NativeTheme.dp(context, 10);
        dockParams.rightMargin = NativeTheme.dp(context, 14);
        addView(sortDock, dockParams);

        latest = new TextView(context);
        hot = new TextView(context);
        for (TextView button : new TextView[]{latest, hot}) {
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            button.setGravity(Gravity.CENTER);
            button.setClickable(true);
            sortDock.addView(button, new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 46), NativeTheme.dp(context, 30)));
        }
        latest.setText("最新");
        hot.setText("热门");
        LinearLayout.LayoutParams latestParams =
            (LinearLayout.LayoutParams) latest.getLayoutParams();
        latestParams.rightMargin = NativeTheme.dp(context, 3);
        latest.setLayoutParams(latestParams);
        latest.setOnClickListener(v -> switchSort(0));
        hot.setOnClickListener(v -> switchSort(1));

        status = new TextView(context);
        status.setTextColor(NativeTheme.secondary(context));
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        status.setGravity(Gravity.CENTER);
        status.setVisibility(View.GONE);
        LayoutParams statusParams = new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        statusParams.gravity = Gravity.CENTER;
        addView(status, statusParams);

        list = new RecyclerView(context);
        list.setLayoutManager(new LinearLayoutManager(context));
        list.setBackgroundColor(Color.TRANSPARENT);
        // A reply toggle changes one row's height. Cross-fading the changed row
        // makes the list look like it shrinks and grows again, so bind the new
        // state directly and keep the visible anchor below.
        RecyclerView.ItemAnimator animator = list.getItemAnimator();
        if (animator instanceof SimpleItemAnimator) {
            ((SimpleItemAnimator) animator).setSupportsChangeAnimations(false);
        }
        list.setClipToPadding(false);
        list.setPadding(0, NativeTheme.dp(context, 58), 0,
            NativeTheme.dp(context, 120));
        list.setAdapter(adapter);
        list.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView view, int dx, int dy) {
                if (scrollListener != null && dy != 0) {
                    scrollListener.onContentScroll(dy,
                        view.computeVerticalScrollOffset());
                }
                if (!view.canScrollVertically(1)) load(false);
            }
        });
        addView(list, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        FrostedBackdropView headerBlur = new FrostedBackdropView(context);
        headerBlur.setSource(list);
        LayoutParams headerBlurParams = new LayoutParams(
            LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 56));
        headerBlurParams.gravity = Gravity.TOP;
        addView(headerBlur, headerBlurParams);
        // The table fills the page and would otherwise sit above the header
        // and swallow taps on the sort switch.
        headerBar.bringToFront();
        sortDock.bringToFront();
        heading.bringToFront();
        status.bringToFront();
        updateSort();
        load(true);
    }

    void setOnSwipeListener(IntConsumer value) {
        swipeListener = value;
    }

    void setOnContentScrollListener(ContentScrollListener value) {
        scrollListener = value;
    }

    private void switchSort(int next) {
        if (next == sort) return;
        sort = next;
        updateSort();
        load(true);
    }

    private void updateSort() {
        for (int i = 0; i < 2; i++) {
            TextView button = i == 0 ? latest : hot;
            boolean on = (i == 0 && sort == 0) || (i == 1 && sort == 1);
            button.setTextColor(on ? NativeTheme.foreground(context)
                : NativeTheme.secondary(context));
            button.setTypeface(Typeface.create(Typeface.SANS_SERIF,
                on ? Typeface.BOLD : Typeface.NORMAL));
            button.setBackground(null);
        }
    }

    private void load(boolean reset) {
        if (loading || (!hasMore && !reset)) return;
        if (reset) {
            page = 1;
            hasMore = true;
            adapter.clear();
            replyStates.clear();
        }
        loading = true;
        if (adapter.getItemCount() == 0) {
            status.setText("正在加载评论…");
            status.setVisibility(View.VISIBLE);
        }
        final int requestPage = page;
        final int requestSort = sort;
        pool.execute(() -> {
            JSONObject result = extras.comments(aid, requestPage, requestSort);
            final JSONObject value = result;
            main.post(() -> {
                if (destroyed) return;
                loading = false;
                if (value == null || !value.optBoolean("ok", false)) {
                    status.setText(value == null ? "评论加载失败"
                        : value.optString("error", "评论加载失败"));
                    status.setVisibility(View.VISIBLE);
                    return;
                }
                List<CommentItem> rows = new ArrayList<>();
                JSONArray array = value.optJSONArray("items");
                if (array != null) {
                    for (int i = 0; i < array.length(); i++) {
                        JSONObject row = array.optJSONObject(i);
                        if (row != null) rows.add(CommentItem.from(row));
                    }
                }
                if (reset) adapter.setItems(rows);
                else adapter.append(rows);
                page += 1;
                hasMore = value.optBoolean("hasMore", rows.size() >= 20);
                if (adapter.getItemCount() == 0) {
                    status.setText("还没有评论");
                    status.setVisibility(View.VISIBLE);
                } else {
                    status.setVisibility(View.GONE);
                }
            });
        });
    }

    private void toggleReplies(CommentItem item) {
        if (item == null || item.rpid <= 0 || item.rcount <= 0) return;
        ReplyState state = replyStates.get(item.rpid);
        if (state == null) {
            state = new ReplyState();
            state.total = item.rcount;
            replyStates.put(item.rpid, state);
        }
        if (state.expanded) {
            state.expanded = false;
            notifyRow(item.rpid);
            return;
        }
        if (state.pendingExpand) return;
        state.expanded = true;
        if (!state.loadedOnce && !state.loading) {
            state.pendingExpand = true;
            fetchReplyPage(item.rpid, 1, true);
        } else {
            notifyRow(item.rpid);
        }
    }

    private void loadMoreReplies(CommentItem item) {
        if (item == null) return;
        ReplyState state = replyStates.get(item.rpid);
        if (state == null || state.loading) return;
        if (state.loadedOnce && !state.hasMore) return;
        if (!state.loadedOnce) {
            fetchReplyPage(item.rpid, 1, true);
        } else {
            fetchReplyPage(item.rpid, state.nextPage, false);
        }
    }

    private void fetchReplyPage(long rpid, int requestPage, boolean expand) {
        ReplyState state = replyStates.get(rpid);
        if (state == null) return;
        state.loading = true;
        // Expanding a row with cached replies changes its height once. Do not
        // rebind the row when merely fetching more replies: an intermediate
        // "loading" layout makes the whole list flash and shrink.
        if (expand && !state.items.isEmpty()) notifyRow(rpid);
        pool.execute(() -> {
            JSONObject result = extras.commentsReplies(aid, rpid, requestPage);
            final JSONObject value = result;
            main.post(() -> {
                if (destroyed) return;
                ReplyState current = replyStates.get(rpid);
                if (current == null) return;
                current.loading = false;
                current.pendingExpand = false;
                if (value == null || !value.optBoolean("ok", false)) {
                    if (current.items.isEmpty()) {
                        current.hasMore = false;
                        current.expanded = false;
                    } else {
                        current.hasMore = true;
                    }
                    notifyRow(rpid);
                    return;
                }
                JSONArray array = value.optJSONArray("items");
                if (array != null) {
                    for (int i = 0; i < array.length(); i++) {
                        JSONObject row = array.optJSONObject(i);
                        if (row != null) current.items.add(CommentItem.from(row));
                    }
                }
                current.loadedOnce = true;
                current.nextPage = requestPage + 1;
                int total = value.optInt("count", current.total);
                current.total = Math.max(current.total, total);
                int previous = current.visible;
                if (expand) {
                    current.visible = Math.min(5, current.items.size());
                } else {
                    current.visible = Math.min(current.items.size(), previous + 5);
                }
                boolean serverMore = value.optBoolean("hasMore", false);
                current.hasMore = current.visible < current.items.size() || serverMore;
                if (!expand) current.exhausted = !current.hasMore;
                if (current.visible == 0 && !current.items.isEmpty()) {
                    current.visible = Math.min(5, current.items.size());
                }
                notifyRow(rpid);
            });
        });
    }

    private void notifyRow(long rpid) {
        int index = adapter.indexOf(rpid);
        if (index < 0) return;
        LinearLayoutManager manager = (LinearLayoutManager) list.getLayoutManager();
        if (manager == null) {
            adapter.notifyItemChanged(index);
            return;
        }
        // Pin the first visible row. When the toggled comment is at or below
        // it, its own top does not move; when it is above the viewport, the
        // anchor correction keeps the current content from jumping.
        final int anchorPosition = manager.findFirstVisibleItemPosition();
        final View anchorView = anchorPosition == RecyclerView.NO_POSITION
            ? null : manager.findViewByPosition(anchorPosition);
        final int anchorTop = anchorView == null ? 0 : anchorView.getTop();
        adapter.notifyItemChanged(index);
        if (anchorView == null) return;
        list.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int left, int top, int right,
                                                 int bottom, int oldLeft, int oldTop,
                                                 int oldRight, int oldBottom) {
                list.removeOnLayoutChangeListener(this);
                View again = manager.findViewByPosition(anchorPosition);
                if (again == null) return;
                int delta = again.getTop() - anchorTop;
                if (delta != 0) list.scrollBy(0, delta);
            }
        });
    }

    void destroy() {
        destroyed = true;
        pool.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                swipeStartX = event.getX();
                swipeStartY = event.getY();
                swipeVelocityX = 0;
                swipeLastAt = System.currentTimeMillis();
                swiping = false;
                return false;
            case MotionEvent.ACTION_MOVE:
                float dx = event.getX() - swipeStartX;
                float dy = event.getY() - swipeStartY;
                if (!swiping && Math.abs(dx) > NativeTheme.dp(context, 24)
                    && Math.abs(dx) > Math.abs(dy) * 1.4f) {
                    swiping = true;
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (!swiping) return super.onTouchEvent(event);
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_MOVE:
                long now = System.currentTimeMillis();
                float dx = event.getX() - swipeStartX;
                if (now - swipeLastAt > 0) {
                    swipeVelocityX = dx / Math.max(0.001f, (now - swipeLastAt) / 1000f);
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                float upDx = event.getX() - swipeStartX;
                boolean horizontal = Math.abs(upDx) > getWidth() * 0.16f
                    || Math.abs(swipeVelocityX) > 420f;
                swiping = false;
                if (horizontal && swipeListener != null) {
                    swipeListener.accept(upDx < 0 ? 1 : -1);
                }
                return true;
            default:
                return true;
        }
    }

    private final class CommentAdapter extends RecyclerView.Adapter<CommentHolder> {
        private final List<CommentItem> items = new ArrayList<>();

        void clear() {
            items.clear();
            notifyDataSetChanged();
        }

        void setItems(List<CommentItem> values) {
            items.clear();
            if (values != null) items.addAll(values);
            notifyDataSetChanged();
        }

        void append(List<CommentItem> values) {
            if (values == null || values.isEmpty()) return;
            int start = items.size();
            items.addAll(values);
            notifyItemRangeInserted(start, values.size());
        }

        int indexOf(long rpid) {
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).rpid == rpid) return i;
            }
            return -1;
        }

        @NonNull @Override
        public CommentHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            CommentRow row = new CommentRow(context);
            row.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new CommentHolder(row);
        }

        @Override public void onBindViewHolder(@NonNull CommentHolder holder, int position) {
            CommentItem item = items.get(position);
            holder.row.setItem(item, replyStates.get(item.rpid),
                () -> toggleReplies(item),
                () -> loadMoreReplies(item),
                (urls, start) -> CommentImageViewer.show(context, urls, start));
        }

        @Override public int getItemCount() {
            return items.size();
        }
    }

    private static final class CommentHolder extends RecyclerView.ViewHolder {
        final CommentRow row;
        CommentHolder(CommentRow row) {
            super(row);
            this.row = row;
        }
    }

    private static final class ReplyState {
        final List<CommentItem> items = new ArrayList<>();
        int visible = 0;
        int nextPage = 1;
        int total = 0;
        boolean hasMore = true;
        boolean loading = false;
        boolean expanded = false;
        boolean loadedOnce = false;
        boolean pendingExpand = false;
        boolean exhausted = false;
    }

    static final class CommentItem {
        long rpid = 0;
        String user = "";
        String avatar = "";
        String message = "";
        int like = 0;
        int rcount = 0;
        long time = 0;
        String location = "";
        final List<String> images = new ArrayList<>();

        static CommentItem from(JSONObject json) {
            CommentItem item = new CommentItem();
            item.rpid = json.optLong("rpid", 0);
            item.user = json.optString("user", "用户");
            item.avatar = json.optString("avatar", "");
            item.message = json.optString("message", "");
            item.like = json.optInt("like", 0);
            item.rcount = json.optInt("rcount", 0);
            item.time = json.optLong("time", 0);
            item.location = json.optString("location", "");
            JSONArray array = json.optJSONArray("images");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    String url = array.optString(i, "");
                    if (!url.isEmpty()) item.images.add(VideoItem.https(url));
                }
            }
            return item;
        }
    }

    private interface RunnableAction {
        void run();
    }

    private interface ImageAction {
        void open(List<String> urls, int start);
    }

    private static final class CommentRow extends LinearLayout {
        private final ImageView avatar;
        private final TextView name;
        private final TextView location;
        private final TextView likes;
        private final TextView replyCount;
        private final TextView time;
        private final TextView message;
        private final ImageStrip imageStrip;
        private final LinearLayout repliesStack;
        private final View separator;
        private RunnableAction onToggle;
        private RunnableAction onLoadMore;
        private ImageAction onImage;

        CommentRow(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setBackgroundColor(Color.TRANSPARENT);
            setPadding(NativeTheme.dp(context, 14), NativeTheme.dp(context, 20),
                NativeTheme.dp(context, 14), 0);

            LinearLayout titleRow = new LinearLayout(context);
            titleRow.setOrientation(HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            titleRow.setMinimumHeight(NativeTheme.dp(context, 38));
            addView(titleRow, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            avatar = new ImageView(context);
            avatar.setBackgroundColor(NativeTheme.tertiary(context));
            avatar.setClipToOutline(true);
            titleRow.addView(avatar, new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 38), NativeTheme.dp(context, 38)));

            name = new TextView(context);
            name.setTextColor(NativeTheme.foreground(context));
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            name.setTypeface(NativeTheme.titleTypeface());
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setMinWidth(0);
            name.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 1f);
            nameParams.leftMargin = NativeTheme.dp(context, 14);
            titleRow.addView(name, nameParams);

            location = new TextView(context);
            location.setTextColor(NativeTheme.tertiary(context));
            location.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            location.setSingleLine(true);
            location.setEllipsize(TextUtils.TruncateAt.END);
            location.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            location.setCompoundDrawablePadding(NativeTheme.dp(context, 3));
            location.setCompoundDrawablesRelativeWithIntrinsicBounds(
                tinted(context, R.drawable.ic_location, NativeTheme.tertiary(context)),
                null, null, null);
            LinearLayout.LayoutParams locationParams = new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 46), LayoutParams.WRAP_CONTENT);
            locationParams.leftMargin = NativeTheme.dp(context, 2);
            titleRow.addView(location, locationParams);

            likes = metric(context);
            LinearLayout.LayoutParams likeParams = new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 50), LayoutParams.WRAP_CONTENT);
            likeParams.leftMargin = NativeTheme.dp(context, 2);
            titleRow.addView(likes, likeParams);

            replyCount = metric(context);
            LinearLayout.LayoutParams replyParams = new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 40), LayoutParams.WRAP_CONTENT);
            replyParams.leftMargin = NativeTheme.dp(context, 2);
            titleRow.addView(replyCount, replyParams);

            time = metric(context);
            time.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 60), LayoutParams.WRAP_CONTENT);
            timeParams.leftMargin = NativeTheme.dp(context, 2);
            titleRow.addView(time, timeParams);

            LinearLayout body = new LinearLayout(context);
            body.setOrientation(VERTICAL);
            LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            bodyParams.topMargin = NativeTheme.dp(context, 6);
            addView(body, bodyParams);

            message = new TextView(context);
            message.setTextColor((NativeTheme.foreground(context) & 0x00FFFFFF) | 0xE6000000);
            message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
            message.setLineSpacing(0, 1.22f);
            message.setPadding(NativeTheme.dp(context, 6), 0,
                NativeTheme.dp(context, 6), 0);
            body.addView(message, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            imageStrip = new ImageStrip(context);
            LinearLayout.LayoutParams stripParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            stripParams.topMargin = NativeTheme.dp(context, 14);
            body.addView(imageStrip, stripParams);

            repliesStack = new LinearLayout(context);
            repliesStack.setOrientation(VERTICAL);
            repliesStack.setPadding(NativeTheme.dp(context, 40), 0, 0, 0);
            LinearLayout.LayoutParams repliesParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            repliesParams.topMargin = NativeTheme.dp(context, 14);
            body.addView(repliesStack, repliesParams);

            separator = new View(context);
            separator.setBackgroundColor(NativeTheme.commentSeparator(context));
            LinearLayout.LayoutParams separatorParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, Math.max(1, NativeTheme.dp(context, 0.5f)));
            separatorParams.topMargin = NativeTheme.dp(context, 20);
            addView(separator, separatorParams);
        }

        private static TextView metric(Context context) {
            TextView view = new TextView(context);
            view.setTextColor(NativeTheme.tertiary(context));
            view.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            view.setTypeface(NativeTheme.numberTypeface());
            view.setSingleLine(true);
            view.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            view.setEllipsize(TextUtils.TruncateAt.END);
            view.setCompoundDrawablePadding(NativeTheme.dp(context, 4));
            return view;
        }

        void setItem(CommentItem item, ReplyState state, RunnableAction toggle,
                     RunnableAction loadMore, ImageAction image) {
            onToggle = toggle;
            onLoadMore = loadMore;
            onImage = image;
            name.setText(item.user == null || item.user.isEmpty() ? "用户" : item.user);
            location.setText(normalizeLocation(item.location));
            message.setText(item.message == null ? "" : item.message);
            time.setText(NativeTheme.freshness(item.time));
            time.setTextColor(NativeTheme.freshnessColor(item.time));
            time.setCompoundDrawablesRelativeWithIntrinsicBounds(
                tinted(getContext(), R.drawable.ic_clock,
                    NativeTheme.freshnessColor(item.time)), null, null, null);

            likes.setText(" " + NativeTheme.count(item.like));
            likes.setTextColor(NativeTheme.tertiary(getContext()));
            likes.setCompoundDrawablesRelativeWithIntrinsicBounds(
                tinted(getContext(), R.drawable.ic_heart, NativeTheme.ACCENT),
                null, null, null);

            int total = state == null ? item.rcount : Math.max(item.rcount, state.total);
            replyCount.setText(" " + NativeTheme.count(total));
            replyCount.setTextColor(NativeTheme.tertiary(getContext()));
            replyCount.setCompoundDrawablesRelativeWithIntrinsicBounds(
                tinted(getContext(), R.drawable.ic_comment_bubble,
                    NativeTheme.navBlue(getContext())), null, null, null);

            if (item.avatar == null || item.avatar.isEmpty()) {
                avatar.setImageResource(android.R.drawable.sym_def_app_icon);
            } else {
                Glide.with(this).load(item.avatar).transform(new CircleCrop()).into(avatar);
            }

            imageStrip.setImages(item.images, false, image);

            repliesStack.removeAllViews();
            boolean expanded = state != null && state.expanded;
            repliesStack.setVisibility(expanded ? VISIBLE : GONE);
            if (expanded) {
                if (state.loading && state.items.isEmpty()) {
                    TextView loading = new TextView(getContext());
                    loading.setText("正在加载回复…");
                    loading.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                    loading.setTextColor(NativeTheme.tertiary(getContext()));
                    repliesStack.addView(loading);
                } else {
                    int shown = Math.min(state.visible, state.items.size());
                    for (int i = 0; i < shown; i++) {
                        View row = replyRow(getContext(), state.items.get(i), image);
                        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                        if (i > 0) params.topMargin = NativeTheme.dp(getContext(), 22);
                        repliesStack.addView(row, params);
                    }
                    if (state.hasMore || state.exhausted) {
                        boolean showMore = state.hasMore;
                        TextView more = new TextView(getContext());
                        more.setText(showMore
                            ? (state.loading ? "加载中…" : "加载更多回复")
                            : "没有更多回复");
                        more.setTextColor(showMore
                            ? NativeTheme.navBlue(getContext())
                            : NativeTheme.tertiary(getContext()));
                        more.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                        more.setTypeface(NativeTheme.titleTypeface());
                        more.setGravity(Gravity.CENTER);
                        int base = showMore ? NativeTheme.navBlue(getContext())
                            : NativeTheme.tertiary(getContext());
                        int border = (base & 0x00FFFFFF) | 0x8C000000;
                        GradientDrawable outline = new GradientDrawable();
                        outline.setColor(Color.TRANSPARENT);
                        outline.setCornerRadius(NativeTheme.dp(getContext(), 3.5f));
                        outline.setStroke(Math.max(1, NativeTheme.dp(getContext(), 1)), border);
                        more.setBackground(outline);
                        more.setEnabled(true);
                        more.setOnClickListener(v -> {
                            if (!showMore || state.loading) return;
                            if (onLoadMore != null) onLoadMore.run();
                        });
                        LinearLayout.LayoutParams moreParams = new LinearLayout.LayoutParams(
                            LayoutParams.MATCH_PARENT, NativeTheme.dp(getContext(), 48));
                        if (shown > 0) moreParams.topMargin = NativeTheme.dp(getContext(), 18);
                        repliesStack.addView(more, moreParams);
                    }
                }
            }
            setOnClickListener(v -> {
                if (onToggle != null) onToggle.run();
            });
            separator.setVisibility(VISIBLE);
            // The expanded replies change this row's height. Ask the
            // RecyclerView to measure the row again so the replies never draw
            // over the comment below it.
            repliesStack.requestLayout();
            requestLayout();
        }

        private static String normalizeLocation(String raw) {
            String value = raw == null ? "" : raw.trim();
            for (String prefix : new String[]{"IP属地：", "IP属地:", "IP：", "IP:"}) {
                if (value.startsWith(prefix)) {
                    value = value.substring(prefix.length()).trim();
                    break;
                }
            }
            return value.isEmpty() ? "IP未知" : value;
        }

        private static View replyRow(Context context, CommentItem item, ImageAction image) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(VERTICAL);

            LinearLayout header = new LinearLayout(context);
            header.setOrientation(HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(header, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            ImageView avatar = new ImageView(context);
            avatar.setBackgroundColor(NativeTheme.tertiary(context));
            avatar.setClipToOutline(true);
            header.addView(avatar, new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 28), NativeTheme.dp(context, 28)));

            TextView name = new TextView(context);
            name.setText(item.user == null || item.user.isEmpty() ? "用户" : item.user);
            name.setTextColor(NativeTheme.secondary(context));
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setMinWidth(0);
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 1f);
            nameParams.leftMargin = NativeTheme.dp(context, 14);
            header.addView(name, nameParams);

            TextView location = new TextView(context);
            location.setTextColor(NativeTheme.tertiary(context));
            location.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            location.setSingleLine(true);
            location.setEllipsize(TextUtils.TruncateAt.END);
            location.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            location.setCompoundDrawablePadding(NativeTheme.dp(context, 3));
            location.setCompoundDrawablesRelativeWithIntrinsicBounds(
                tinted(context, R.drawable.ic_location, NativeTheme.tertiary(context)),
                null, null, null);
            location.setText(normalizeLocation(item.location));
            LinearLayout.LayoutParams locationParams = new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 46), LayoutParams.WRAP_CONTENT);
            locationParams.leftMargin = NativeTheme.dp(context, 2);
            header.addView(location, locationParams);

            TextView likes = metric(context);
            likes.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            likes.setText(" " + NativeTheme.count(item.like));
            likes.setCompoundDrawablesRelativeWithIntrinsicBounds(
                tinted(context, R.drawable.ic_heart, NativeTheme.ACCENT),
                null, null, null);
            LinearLayout.LayoutParams likeParams = new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 46), LayoutParams.WRAP_CONTENT);
            likeParams.leftMargin = NativeTheme.dp(context, 2);
            header.addView(likes, likeParams);

            TextView time = metric(context);
            time.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            time.setText(NativeTheme.freshness(item.time));
            time.setTextColor(NativeTheme.freshnessColor(item.time));
            time.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            time.setCompoundDrawablesRelativeWithIntrinsicBounds(
                tinted(context, R.drawable.ic_clock,
                    NativeTheme.freshnessColor(item.time)), null, null, null);
            LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 56), LayoutParams.WRAP_CONTENT);
            timeParams.leftMargin = NativeTheme.dp(context, 2);
            header.addView(time, timeParams);

            TextView message = new TextView(context);
            message.setText(item.message == null ? "" : item.message);
            message.setTextColor((NativeTheme.foreground(context) & 0x00FFFFFF) | 0xDB000000);
            message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            message.setLineSpacing(0, 1.22f);
            LinearLayout.LayoutParams messageParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            messageParams.topMargin = NativeTheme.dp(context, 8);
            row.addView(message, messageParams);

            ImageStrip strip = new ImageStrip(context);
            strip.setImages(item.images, true, image);
            LinearLayout.LayoutParams stripParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            stripParams.topMargin = NativeTheme.dp(context, 8);
            row.addView(strip, stripParams);

            if (item.avatar == null || item.avatar.isEmpty()) {
                avatar.setImageResource(android.R.drawable.sym_def_app_icon);
            } else {
                Glide.with(avatar).load(item.avatar).transform(new CircleCrop()).into(avatar);
            }
            return row;
        }
    }

    static android.graphics.drawable.Drawable tinted(Context context, int resource, int color) {
        android.graphics.drawable.Drawable drawable = context.getDrawable(resource);
        if (drawable == null) return null;
        int size = NativeTheme.dp(context, 9.5f);
        drawable = drawable.mutate();
        drawable.setTint(color);
        drawable.setBounds(0, 0, size, size);
        Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
        drawable.draw(canvas);
        return new android.graphics.drawable.BitmapDrawable(context.getResources(), bitmap);
    }

    /** Compact comment picture grid. */
    private static final class ImageStrip extends LinearLayout {
        ImageStrip(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setVisibility(GONE);
        }

        void setImages(List<String> urls, boolean compact, ImageAction action) {
            removeAllViews();
            if (urls == null || urls.isEmpty()) {
                setVisibility(GONE);
                return;
            }
            setVisibility(VISIBLE);
            int columns = urls.size() == 1 ? 1 : (urls.size() == 2 ? 2 : 3);
            int tileHeight = compact
                ? NativeTheme.dp(getContext(), columns == 1 ? 120 : (columns == 2 ? 92 : 76))
                : NativeTheme.dp(getContext(), columns == 1 ? 170 : (columns == 2 ? 136 : 104));
            int rows = (urls.size() + columns - 1) / columns;
            for (int row = 0; row < rows; row++) {
                LinearLayout line = new LinearLayout(getContext());
                line.setOrientation(HORIZONTAL);
                for (int column = 0; column < columns; column++) {
                    int index = row * columns + column;
                    if (index >= urls.size()) {
                        View spacer = new View(getContext());
                        line.addView(spacer, new LinearLayout.LayoutParams(0, tileHeight, 1f));
                    } else {
                        FrameLayout tile = new FrameLayout(getContext());
                        ImageView image = new ImageView(getContext());
                        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        image.setBackgroundColor(NativeTheme.tertiary(getContext()));
                        image.setClipToOutline(true);
                        tile.addView(image, new FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT));
                        GradientDrawable outline = NativeTheme.rounded(0xFFEEEEEE,
                            NativeTheme.dp(getContext(), 9));
                        tile.setBackground(outline);
                        tile.setClipToOutline(true);
                        final int start = index;
                        final List<String> all = urls;
                        tile.setOnClickListener(v -> {
                            if (action != null) action.open(all, start);
                        });
                        Glide.with(tile).load(urls.get(index)).centerCrop().into(image);
                        line.addView(tile, new LinearLayout.LayoutParams(0, tileHeight, 1f));
                    }
                    if (column < columns - 1) {
                        View gap = new View(getContext());
                        line.addView(gap, new LinearLayout.LayoutParams(
                            NativeTheme.dp(getContext(), 6), 1));
                    }
                }
                LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(
                    LayoutParams.MATCH_PARENT, tileHeight);
                if (row > 0) lineParams.topMargin = NativeTheme.dp(getContext(), 6);
                addView(line, lineParams);
            }
        }
    }

    /** Full-screen zoomable pager for comment pictures. */
    static final class CommentImageViewer {
        static void show(Context context, List<String> urls, int start) {
            if (urls == null || urls.isEmpty()) return;
            Dialog dialog = new SideLyingDialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            dialog.setCancelable(true);
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawable(
                    new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
                dialog.getWindow().setDimAmount(0f);
                dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
            }
            DismissRoot root = new DismissRoot(context);
            root.setBackgroundColor(Color.BLACK);

            ViewPager2 pager = new ViewPager2(context);
            pager.setBackgroundColor(Color.BLACK);
            root.addView(pager, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

            TextView counter = new TextView(context);
            counter.setTextColor(Color.WHITE);
            counter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            counter.setTypeface(NativeTheme.numberTypeface());
            counter.setPadding(NativeTheme.dp(context, 10), NativeTheme.dp(context, 4),
                NativeTheme.dp(context, 10), NativeTheme.dp(context, 4));
            counter.setBackground(NativeTheme.rounded(0x66000000, NativeTheme.dp(context, 12)));
            FrameLayout.LayoutParams counterParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            counterParams.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            counterParams.bottomMargin = NativeTheme.dp(context, 36);
            root.addView(counter, counterParams);

            TextView close = new TextView(context);
            close.setText("关闭");
            close.setTextColor(Color.WHITE);
            close.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            close.setGravity(Gravity.CENTER);
            close.setPadding(NativeTheme.dp(context, 14), NativeTheme.dp(context, 8),
                NativeTheme.dp(context, 14), NativeTheme.dp(context, 8));
            close.setBackground(NativeTheme.rounded(0x66000000, NativeTheme.dp(context, 16)));
            FrameLayout.LayoutParams closeParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
            closeParams.gravity = Gravity.TOP | Gravity.END;
            closeParams.topMargin = NativeTheme.dp(context, 32);
            closeParams.rightMargin = NativeTheme.dp(context, 16);
            close.setOnClickListener(v -> dialog.dismiss());
            root.addView(close, closeParams);

            List<ZoomImageView> pages = new ArrayList<>();
            final int initial = Math.max(0, Math.min(start, urls.size() - 1));
            pager.setAdapter(new RecyclerView.Adapter<RecyclerView.ViewHolder>() {
                @NonNull @Override
                public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
                    FrameLayout holder = new FrameLayout(parent.getContext());
                    holder.setLayoutParams(new ViewPager2.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
                    ZoomImageView image = new ZoomImageView(parent.getContext());
                    holder.addView(image, new FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT));
                    pages.add(image);
                    return new RecyclerView.ViewHolder(holder) {};
                }

                @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
                    ZoomImageView image = (ZoomImageView) ((ViewGroup) holder.itemView).getChildAt(0);
                    Glide.with(image).asBitmap().load(urls.get(position))
                        .into(new CustomTarget<Bitmap>() {
                            @Override public void onResourceReady(@NonNull Bitmap resource,
                                @Nullable Transition<? super Bitmap> transition) {
                                image.setBitmap(resource);
                            }

                            @Override public void onLoadCleared(@Nullable android.graphics.drawable.Drawable placeholder) {
                            }
                        });
                }

                @Override public int getItemCount() {
                    return urls.size();
                }
            });
            pager.setCurrentItem(initial, false);
            counter.setText((initial + 1) + " / " + urls.size());
            pager.registerOnPageChangeCallback(new ViewPager2.OnPageChangeCallback() {
                @Override public void onPageSelected(int position) {
                    counter.setText((position + 1) + " / " + urls.size());
                }
            });
            root.setHost(new DismissRoot.Host() {
                @Override public boolean canDismiss() {
                    int index = pager.getCurrentItem();
                    return index < 0 || index >= pages.size() || !pages.get(index).isZoomed();
                }

                @Override public void dismiss() {
                    dialog.dismiss();
                }
            });
            dialog.setContentView(root);
            dialog.setOnDismissListener(d -> {
                for (ZoomImageView page : pages) page.release();
            });
            dialog.show();
        }
    }

    /** Pinch / double-tap zoom image. */
    static final class ZoomImageView extends ImageView {
        private final Matrix matrix = new Matrix();
        private final ScaleGestureDetector scaleDetector;
        private final GestureDetector tapDetector;
        private float scale = 1f;
        private float baseScale = 1f;
        private float tx = 0f;
        private float ty = 0f;
        private Bitmap bitmap;

        ZoomImageView(Context context) {
            super(context);
            setScaleType(ScaleType.MATRIX);
            setBackgroundColor(Color.BLACK);
            scaleDetector = new ScaleGestureDetector(context,
                new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    @Override public boolean onScale(ScaleGestureDetector detector) {
                        float next = Math.max(1f, Math.min(4f, scale * detector.getScaleFactor()));
                        float factor = next / scale;
                        scale = next;
                        matrix.postScale(factor, factor, detector.getFocusX(), detector.getFocusY());
                        tx = 0;
                        ty = 0;
                        clamp();
                        setImageMatrix(matrix);
                        return true;
                    }
                });
            tapDetector = new GestureDetector(context,
                new GestureDetector.SimpleOnGestureListener() {
                    @Override public boolean onDoubleTap(MotionEvent e) {
                        if (scale > 1.01f) {
                            resetMatrix();
                        } else {
                            scale = 2.5f;
                            matrix.postScale(2.5f, 2.5f, e.getX(), e.getY());
                            clamp();
                            setImageMatrix(matrix);
                        }
                        return true;
                    }

                    @Override public boolean onScroll(MotionEvent e1, MotionEvent e2,
                        float distanceX, float distanceY) {
                        if (scale <= 1.01f) return false;
                        matrix.postTranslate(-distanceX, -distanceY);
                        clamp();
                        setImageMatrix(matrix);
                        return true;
                    }
                });
        }

        void setBitmap(Bitmap value) {
            bitmap = value;
            setImageBitmap(value);
            resetMatrix();
        }

        void release() {
            bitmap = null;
            setImageDrawable(null);
        }

        boolean isZoomed() {
            return scale > 1.01f;
        }

        private void resetMatrix() {
            if (bitmap == null || getWidth() <= 0 || getHeight() <= 0) return;
            scale = 1f;
            tx = 0;
            ty = 0;
            float sx = getWidth() / (float) bitmap.getWidth();
            float sy = getHeight() / (float) bitmap.getHeight();
            baseScale = Math.min(sx, sy);
            float dx = (getWidth() - bitmap.getWidth() * baseScale) / 2f;
            float dy = (getHeight() - bitmap.getHeight() * baseScale) / 2f;
            matrix.reset();
            matrix.postScale(baseScale, baseScale);
            matrix.postTranslate(dx, dy);
            setImageMatrix(matrix);
        }

        private void clamp() {
            if (bitmap == null) return;
            float[] values = new float[9];
            matrix.getValues(values);
            RectF rect = new RectF(0, 0, bitmap.getWidth(), bitmap.getHeight());
            matrix.mapRect(rect);
            float dx = 0f;
            float dy = 0f;
            if (rect.width() <= getWidth()) {
                dx = (getWidth() - rect.width()) / 2f - rect.left;
            } else if (rect.left > 0) {
                dx = -rect.left;
            } else if (rect.right < getWidth()) {
                dx = getWidth() - rect.right;
            }
            if (rect.height() <= getHeight()) {
                dy = (getHeight() - rect.height()) / 2f - rect.top;
            } else if (rect.top > 0) {
                dy = -rect.top;
            } else if (rect.bottom < getHeight()) {
                dy = getHeight() - rect.bottom;
            }
            matrix.postTranslate(dx, dy);
        }

        @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            super.onSizeChanged(w, h, oldw, oldh);
            resetMatrix();
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            scaleDetector.onTouchEvent(event);
            tapDetector.onTouchEvent(event);
            return true;
        }
    }

    /** Full-screen viewer root that can be dragged down to close. */
    private static final class DismissRoot extends FrameLayout {
        interface Host {
            boolean canDismiss();
            void dismiss();
        }

        private Host host;
        private float downX = 0f;
        private float downY = 0f;
        private boolean dragging = false;
        private VelocityTracker tracker;
        private final int slop;
        private final float threshold;
        private final float fling;
        private final float fadeDistance;

        DismissRoot(Context context) {
            super(context);
            slop = ViewConfiguration.get(context).getScaledTouchSlop();
            threshold = NativeTheme.dp(context, 90);
            fling = NativeTheme.dp(context, 650);
            fadeDistance = Math.max(1, NativeTheme.dp(context, 520));
        }

        void setHost(Host value) {
            host = value;
        }

        @Override public boolean onInterceptTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    animate().cancel();
                    setTranslationY(0f);
                    setScaleX(1f);
                    setScaleY(1f);
                    setAlpha(1f);
                    downX = event.getX();
                    downY = event.getY();
                    dragging = false;
                    recycleTracker();
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!dragging) {
                        float dx = event.getX() - downX;
                        float dy = event.getY() - downY;
                        if (dy > slop && dy > Math.abs(dx) * 1.15f
                            && (host == null || host.canDismiss())) {
                            dragging = true;
                            tracker = VelocityTracker.obtain();
                            tracker.addMovement(event);
                            return true;
                        }
                    }
                    break;
                default:
                    break;
            }
            return super.onInterceptTouchEvent(event);
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            if (!dragging) return super.onTouchEvent(event);
            if (tracker != null) tracker.addMovement(event);
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_MOVE: {
                    float dy = Math.max(0f, event.getY() - downY);
                    float scale = Math.max(0.72f, 1f - dy / Math.max(1, getHeight()) * 0.55f);
                    setTranslationY(dy);
                    setScaleX(scale);
                    setScaleY(scale);
                    setAlpha(Math.max(0.25f, 1f - dy / fadeDistance));
                    return true;
                }
                case MotionEvent.ACTION_UP: {
                    float velocity = 0f;
                    if (tracker != null) {
                        tracker.computeCurrentVelocity(1000);
                        velocity = tracker.getYVelocity();
                    }
                    float dy = Math.max(0f, event.getY() - downY);
                    if (dy > threshold || velocity > fling) {
                        performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        animate()
                            .translationY(Math.max(dy, getHeight() * 0.55f))
                            .scaleX(0.7f)
                            .scaleY(0.7f)
                            .alpha(0f)
                            .setDuration(220)
                            .withEndAction(() -> {
                                if (host != null) host.dismiss();
                            })
                            .start();
                    } else {
                        animate()
                            .translationY(0f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .alpha(1f)
                            .setDuration(220)
                            .start();
                    }
                    dragging = false;
                    recycleTracker();
                    return true;
                }
                case MotionEvent.ACTION_CANCEL: {
                    animate()
                        .translationY(0f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .alpha(1f)
                        .setDuration(220)
                        .start();
                    dragging = false;
                    recycleTracker();
                    return true;
                }
                default:
                    return true;
            }
        }

        private void recycleTracker() {
            if (tracker != null) {
                tracker.recycle();
                tracker = null;
            }
        }
    }
}
