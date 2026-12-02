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
import androidx.viewpager2.widget.ViewPager2;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CircleCrop;
import com.bumptech.glide.request.target.CustomTarget;
import com.bumptech.glide.request.transition.Transition;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
    private final int commentType;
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
    private Runnable dismissListener;
    private boolean dismissing;
    private ContentScrollListener scrollListener;
    private float swipeStartX = 0;
    private float swipeStartY = 0;
    private boolean swiping = false;
    private float swipeVelocityX = 0;
    private long swipeLastAt = 0;

    CommentsPanelView(Context context, BiliApi api, BiliExtras extras, long aid) {
        this(context, api, extras, aid, 1);
    }

    CommentsPanelView(Context context, BiliApi api, BiliExtras extras, long aid,
                      int commentType) {
        super(context);
        this.context = context;
        this.extras = extras;
        this.aid = aid;
        this.commentType = commentType;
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
        // Replies are separate rows. Disable every item animation so inserting
        // or removing reply rows can never make existing content fade, move or
        // appear to change height.
        list.setItemAnimator(null);
        adapter.setHasStableIds(true);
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

    void setOnDismissListener(Runnable value) {
        dismissListener = value;
    }

    void dismissWithAnimation() {
        dismissAnimated(1f);
    }

    private void dismissAnimated(float direction) {
        if (dismissing) return;
        dismissing = true;
        animate()
            .translationX(direction * getWidth())
            .alpha(0f)
            .scaleX(0.96f)
            .scaleY(0.96f)
            .setDuration(220)
            .withEndAction(() -> {
                if (dismissListener != null) dismissListener.run();
            })
            .start();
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
            JSONObject result = extras.comments(aid, requestPage, requestSort, commentType);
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
            commitRowChange(item.rpid);
            return;
        }
        if (state.pendingExpand) return;
        state.expanded = true;
        if (!state.loadedOnce && !state.loading) {
            // Do not insert a loading row: the comment row never changes. The
            // first real replies are inserted together when they arrive.
            state.pendingExpand = true;
            fetchReplyPage(item.rpid, 1, true);
        } else {
            commitRowChange(item.rpid);
        }
    }

    private void loadMoreReplies(CommentItem item) {
        if (item == null) return;
        ReplyState state = replyStates.get(item.rpid);
        if (state == null || state.loading) return;
        if (state.loadedOnce && state.visible < state.items.size()) {
            // Reveal the page already in memory first. This only inserts new
            // reply rows; the existing replies and the comment never change.
            state.visible = Math.min(state.items.size(), state.visible + 5);
            state.hasMore = state.visible < state.items.size() || state.serverMore;
            state.exhausted = !state.hasMore;
            commitRowChange(item.rpid);
            return;
        }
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
        // The "load more" row has a fixed height, so changing its label to
        // 加载中 cannot alter the layout. The comment row is never touched.
        if (state.expanded) adapter.notifyMoreChanged(rpid);
        pool.execute(() -> {
            JSONObject result = extras.commentsReplies(aid, rpid, requestPage, commentType);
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
                    commitRowChange(rpid);
                    return;
                }
                JSONArray array = value.optJSONArray("items");
                if (array != null) {
                    Set<Long> ids = new HashSet<>();
                    for (CommentItem existing : current.items) ids.add(existing.rpid);
                    for (int i = 0; i < array.length(); i++) {
                        JSONObject row = array.optJSONObject(i);
                        if (row == null) continue;
                        CommentItem item = CommentItem.from(row);
                        if (item.rpid <= 0 || !ids.add(item.rpid)) continue;
                        current.items.add(item);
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
                current.serverMore = value.optBoolean("hasMore", false);
                current.hasMore = current.visible < current.items.size()
                    || current.serverMore;
                if (!expand) current.exhausted = !current.hasMore;
                if (current.visible == 0 && !current.items.isEmpty()) {
                    current.visible = Math.min(5, current.items.size());
                }
                commitRowChange(rpid);
            });
        });
    }

    /**
     * Insert/remove reply rows for one comment without touching that comment
     * row. Existing rows keep their measured height; only the visible scroll
     * anchor is corrected by stable item id.
     */
    private void commitRowChange(long rpid) {
        LinearLayoutManager manager = (LinearLayoutManager) list.getLayoutManager();
        if (manager == null) {
            adapter.rebuildRoot(rpid);
            adapter.notifyMoreChanged(rpid);
            return;
        }
        final int anchorPosition = manager.findFirstVisibleItemPosition();
        final RecyclerView.ViewHolder anchorHolder = anchorPosition == RecyclerView.NO_POSITION
            ? null : list.findViewHolderForAdapterPosition(anchorPosition);
        final long anchorId = anchorHolder == null
            ? RecyclerView.NO_ID : anchorHolder.getItemId();
        final int anchorTop = anchorHolder == null ? 0 : anchorHolder.itemView.getTop();
        adapter.rebuildRoot(rpid);
        // The more row keeps its 66dp height; only its label/state may change.
        adapter.notifyMoreChanged(rpid);
        if (anchorHolder == null || anchorId == RecyclerView.NO_ID) return;
        list.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override public void onLayoutChange(View v, int left, int top, int right,
                                                 int bottom, int oldLeft, int oldTop,
                                                 int oldRight, int oldBottom) {
                list.removeOnLayoutChangeListener(this);
                RecyclerView.ViewHolder again = list.findViewHolderForItemId(anchorId);
                if (again == null) return;
                int delta = again.itemView.getTop() - anchorTop;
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
                boolean edge = swipeStartX <= getWidth() * 0.25f
                    || swipeStartX >= getWidth() * 0.75f;
                swiping = false;
                if (horizontal) {
                    float direction = Math.abs(upDx) > 2f ? upDx : swipeVelocityX;
                    if (edge && dismissListener != null) {
                        performHapticFeedback(
                            android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        dismissAnimated(direction < 0 ? -1f : 1f);
                    } else if (dismissListener != null) {
                        performHapticFeedback(
                            android.view.HapticFeedbackConstants.VIRTUAL_KEY);
                        switchSort(direction < 0 ? 1 : 0);
                    } else if (swipeListener != null) {
                        swipeListener.accept(upDx < 0 ? 1 : -1);
                    }
                }
                return true;
            default:
                return true;
        }
    }

    private static final int ROW_COMMENT = 0;
    private static final int ROW_REPLY = 1;
    private static final int ROW_MORE = 2;

    private static final class Row {
        final int type;
        final CommentItem item;
        final long root;

        Row(int type, CommentItem item, long root) {
            this.type = type;
            this.item = item;
            this.root = root;
        }

        static Row comment(CommentItem item) {
            return new Row(ROW_COMMENT, item, item.rpid);
        }

        static Row reply(CommentItem item, long root) {
            return new Row(ROW_REPLY, item, root);
        }

        static Row more(CommentItem root) {
            return new Row(ROW_MORE, root, root.rpid);
        }
    }

    /**
     * Comments and replies are separate RecyclerView rows. This is deliberate:
     * adding more replies only inserts new rows, so an existing comment or
     * reply row is never re-measured and can never change height.
     */
    private final class CommentAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final List<CommentItem> comments = new ArrayList<>();
        private final List<Row> rows = new ArrayList<>();

        void clear() {
            comments.clear();
            rows.clear();
            notifyDataSetChanged();
        }

        void setItems(List<CommentItem> values) {
            comments.clear();
            if (values != null) comments.addAll(values);
            rebuildAll();
            notifyDataSetChanged();
        }

        void append(List<CommentItem> values) {
            if (values == null || values.isEmpty()) return;
            int start = rows.size();
            for (CommentItem item : values) {
                comments.add(item);
                rows.add(Row.comment(item));
            }
            notifyItemRangeInserted(start, values.size());
        }

        private void rebuildAll() {
            rows.clear();
            for (CommentItem item : comments) {
                rows.add(Row.comment(item));
                appendReplyRows(rows, item);
            }
        }

        private void appendReplyRows(List<Row> target, CommentItem root) {
            ReplyState state = replyStates.get(root.rpid);
            if (state == null || !state.expanded) return;
            int shown = Math.min(state.visible, state.items.size());
            for (int i = 0; i < shown; i++) {
                target.add(Row.reply(state.items.get(i), root.rpid));
            }
            if (state.hasMore || state.exhausted || state.loading) {
                target.add(Row.more(root));
            }
        }

        private int indexOfCommentRow(long rpid) {
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                if (row.type == ROW_COMMENT && row.item.rpid == rpid) return i;
            }
            return -1;
        }

        private int indexOfMoreRow(long rpid) {
            for (int i = 0; i < rows.size(); i++) {
                Row row = rows.get(i);
                if (row.type == ROW_MORE && row.root == rpid) return i;
            }
            return -1;
        }

        /**
         * Diff only the reply slice that belongs to one comment row. Existing
         * reply Row objects and their holders are kept, so no existing reply
         * is rebound or re-measured when more replies arrive.
         */
        void rebuildRoot(long rpid) {
            int commentIndex = indexOfCommentRow(rpid);
            if (commentIndex < 0) return;
            int start = commentIndex + 1;
            int end = start;
            while (end < rows.size() && rows.get(end).type != ROW_COMMENT) end++;
            List<Row> current = new ArrayList<>(rows.subList(start, end));
            List<Row> desired = new ArrayList<>();
            appendReplyRows(desired, rows.get(commentIndex).item);
            Map<Long, Row> existing = new HashMap<>();
            for (Row row : current) existing.put(rowKey(row), row);
            List<Row> merged = new ArrayList<>(desired.size());
            for (Row row : desired) {
                Row old = existing.remove(rowKey(row));
                merged.add(old == null ? row : old);
            }
            int prefix = 0;
            int maxPrefix = Math.min(current.size(), merged.size());
            while (prefix < maxPrefix && current.get(prefix) == merged.get(prefix)) {
                prefix++;
            }
            int suffix = 0;
            int maxSuffix = Math.min(current.size() - prefix, merged.size() - prefix);
            while (suffix < maxSuffix
                && current.get(current.size() - 1 - suffix)
                    == merged.get(merged.size() - 1 - suffix)) {
                suffix++;
            }
            int removed = current.size() - prefix - suffix;
            int inserted = merged.size() - prefix - suffix;
            if (removed > 0) {
                rows.subList(start + prefix, start + prefix + removed).clear();
                notifyItemRangeRemoved(start + prefix, removed);
            }
            if (inserted > 0) {
                rows.addAll(start + prefix,
                    merged.subList(prefix, prefix + inserted));
                notifyItemRangeInserted(start + prefix, inserted);
            }
        }

        private long rowKey(Row row) {
            return row.type == ROW_MORE ? -row.root : row.item.rpid;
        }

        void notifyMoreChanged(long rpid) {
            int index = indexOfMoreRow(rpid);
            if (index >= 0) notifyItemChanged(index);
        }

        @Override public long getItemId(int position) {
            Row row = rows.get(position);
            if (row.type == ROW_MORE) return -row.root;
            return row.item.rpid;
        }

        @Override public int getItemViewType(int position) {
            return rows.get(position).type;
        }

        @NonNull @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == ROW_REPLY) {
                ReplyRow row = new ReplyRow(context);
                row.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                return new ReplyHolder(row);
            }
            if (viewType == ROW_MORE) {
                MoreRow row = new MoreRow(context);
                row.setLayoutParams(new RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                return new MoreHolder(row);
            }
            CommentRow row = new CommentRow(context);
            row.setLayoutParams(new RecyclerView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return new CommentHolder(row);
        }

        @Override public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Row row = rows.get(position);
            ImageAction image = (urls, start) -> CommentImageViewer.show(context, urls, start);
            if (row.type == ROW_REPLY) {
                ((ReplyHolder) holder).row.setItem(row.item, image);
            } else if (row.type == ROW_MORE) {
                ((MoreHolder) holder).row.setItem(row.item,
                    replyStates.get(row.root), () -> loadMoreReplies(row.item));
            } else {
                ((CommentHolder) holder).row.setItem(row.item,
                    replyStates.get(row.item.rpid),
                    () -> toggleReplies(row.item), image, position != 0);
            }
        }

        @Override public int getItemCount() {
            return rows.size();
        }
    }

    private static final class CommentHolder extends RecyclerView.ViewHolder {
        final CommentRow row;
        CommentHolder(CommentRow row) {
            super(row);
            this.row = row;
        }
    }

    private static final class ReplyHolder extends RecyclerView.ViewHolder {
        final ReplyRow row;
        ReplyHolder(ReplyRow row) {
            super(row);
            this.row = row;
        }
    }

    private static final class MoreHolder extends RecyclerView.ViewHolder {
        final MoreRow row;
        MoreHolder(MoreRow row) {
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
        boolean serverMore = false;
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
        /** Width / height for each image, aligned with {@link #images}. */
        final List<Float> imageRatios = new ArrayList<>();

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
            JSONArray ratios = json.optJSONArray("imageRatios");
            if (array != null) {
                for (int i = 0; i < array.length(); i++) {
                    String url = array.optString(i, "");
                    if (!url.isEmpty()) {
                        item.images.add(VideoItem.https(url));
                        float ratio = ratios == null ? 0f : (float) ratios.optDouble(i, 0);
                        item.imageRatios.add(saneRatio(ratio));
                    }
                }
            }
            return item;
        }

        private static float saneRatio(float value) {
            if (!Float.isFinite(value) || value <= 0.05f) return 4f / 3f;
            return Math.max(0.2f, Math.min(5f, value));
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

        CommentRow(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setBackgroundColor(Color.TRANSPARENT);
            setPadding(NativeTheme.dp(context, 14), 0,
                NativeTheme.dp(context, 14), 0);

            LinearLayout titleRow = new LinearLayout(context);
            titleRow.setOrientation(HORIZONTAL);
            titleRow.setGravity(Gravity.CENTER_VERTICAL);
            titleRow.setMinimumHeight(NativeTheme.dp(context, 38));
            LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            titleParams.topMargin = NativeTheme.dp(context, 15.5f);
            addView(titleRow, titleParams);

            LinearLayout leftHeader = new LinearLayout(context);
            leftHeader.setOrientation(HORIZONTAL);
            leftHeader.setGravity(Gravity.CENTER_VERTICAL);
            titleRow.addView(leftHeader, new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 4.5f));

            avatar = new ImageView(context);
            avatar.setBackgroundColor(NativeTheme.tertiary(context));
            avatar.setClipToOutline(true);
            leftHeader.addView(avatar, new LinearLayout.LayoutParams(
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
            nameParams.leftMargin = NativeTheme.dp(context, 10);
            leftHeader.addView(name, nameParams);

            LinearLayout metricRow = new LinearLayout(context);
            metricRow.setOrientation(HORIZONTAL);
            metricRow.setGravity(Gravity.CENTER_VERTICAL);
            titleRow.addView(metricRow, new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 5.5f));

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
            metricRow.addView(location, new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 1.5f));

            likes = metric(context);
            metricRow.addView(likes, new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 1.5f));

            replyCount = metric(context);
            metricRow.addView(replyCount, new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 1.5f));

            time = metric(context);
            time.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            metricRow.addView(time, new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout body = new LinearLayout(context);
            body.setOrientation(VERTICAL);
            LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            bodyParams.topMargin = NativeTheme.dp(context, 8);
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
            stripParams.topMargin = NativeTheme.dp(context, 31);
            body.addView(imageStrip, stripParams);

            // Replies are separate RecyclerView rows now. Keeping this view
            // out of the hierarchy guarantees that loading more replies can
            // never change this comment row's measured height.
            repliesStack = new LinearLayout(context);
            repliesStack.setOrientation(VERTICAL);
            repliesStack.setVisibility(GONE);

            separator = new View(context);
            separator.setBackgroundColor(NativeTheme.commentSeparator(context));
            LinearLayout.LayoutParams separatorParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, Math.max(1, NativeTheme.dp(context, 0.5f)));
            // Divider on the top edge of every comment except the first.
            addView(separator, 0, separatorParams);
        }

        static TextView metric(Context context) {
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
                     ImageAction image, boolean showsTopSeparator) {
            setPadding(NativeTheme.dp(getContext(), 14),
                showsTopSeparator ? NativeTheme.dp(getContext(), 31) : 0,
                NativeTheme.dp(getContext(), 14), 0);
            onToggle = toggle;
            name.setText(item.user == null || item.user.isEmpty() ? "用户" : item.user);
            location.setText(normalizeLocation(item.location));
            message.setText(item.message == null ? "" : item.message);
            time.setText(NativeTheme.commentTime(item.time));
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

            imageStrip.setImages(item.images, item.imageRatios, false, image);
            repliesStack.setVisibility(GONE);
            setOnClickListener(v -> {
                if (onToggle != null) onToggle.run();
            });
            separator.setVisibility(showsTopSeparator ? VISIBLE : GONE);
        }

        static String normalizeLocation(String raw) {
            String value = raw == null ? "" : raw.trim();
            for (String prefix : new String[]{"IP属地：", "IP属地:", "IP：", "IP:"}) {
                if (value.startsWith(prefix)) {
                    value = value.substring(prefix.length()).trim();
                    break;
                }
            }
            return value.isEmpty() ? "IP未知" : value;
        }

    }

    private static final class ReplyRow extends LinearLayout {
        private final ImageView avatar;
        private final TextView name;
        private final TextView location;
        private final TextView likes;
        private final TextView time;
        private final TextView message;
        private final ImageStrip imageStrip;

        ReplyRow(Context context) {
            super(context);
            setOrientation(VERTICAL);
            int indent = getResources().getDisplayMetrics().widthPixels / 10;
            setPadding(indent + NativeTheme.dp(context, 14),
                NativeTheme.dp(context, 26), NativeTheme.dp(context, 14), 0);

            LinearLayout header = new LinearLayout(context);
            header.setOrientation(HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);
            addView(header, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

            LinearLayout leftHeader = new LinearLayout(context);
            leftHeader.setOrientation(HORIZONTAL);
            leftHeader.setGravity(Gravity.CENTER_VERTICAL);
            header.addView(leftHeader, new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 5f));

            avatar = new ImageView(context);
            avatar.setBackgroundColor(NativeTheme.tertiary(context));
            avatar.setClipToOutline(true);
            leftHeader.addView(avatar, new LinearLayout.LayoutParams(
                NativeTheme.dp(context, 28), NativeTheme.dp(context, 28)));

            name = new TextView(context);
            name.setTextColor(NativeTheme.secondary(context));
            name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            name.setMinWidth(0);
            LinearLayout.LayoutParams nameParams = new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 1f);
            nameParams.leftMargin = NativeTheme.dp(context, 10);
            leftHeader.addView(name, nameParams);

            LinearLayout metricRow = new LinearLayout(context);
            metricRow.setOrientation(HORIZONTAL);
            metricRow.setGravity(Gravity.CENTER_VERTICAL);
            header.addView(metricRow, new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 4f));

            location = new TextView(context);
            location.setTextColor(NativeTheme.tertiary(context));
            location.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f);
            location.setSingleLine(true);
            location.setEllipsize(TextUtils.TruncateAt.END);
            location.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            location.setCompoundDrawablePadding(NativeTheme.dp(context, 3));
            metricRow.addView(location, new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 1.5f));

            likes = CommentRow.metric(context);
            likes.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            metricRow.addView(likes, new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 1.5f));

            time = CommentRow.metric(context);
            time.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            time.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            metricRow.addView(time, new LinearLayout.LayoutParams(
                0, LayoutParams.WRAP_CONTENT, 1f));

            message = new TextView(context);
            message.setTextColor((NativeTheme.foreground(context) & 0x00FFFFFF) | 0xDB000000);
            message.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
            message.setLineSpacing(0, 1.22f);
            LinearLayout.LayoutParams messageParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            messageParams.topMargin = NativeTheme.dp(context, 8);
            addView(message, messageParams);

            imageStrip = new ImageStrip(context);
            LinearLayout.LayoutParams stripParams = new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
            stripParams.topMargin = NativeTheme.dp(context, 31);
            addView(imageStrip, stripParams);
        }

        void setItem(CommentItem item, ImageAction image) {
            name.setText(item.user == null || item.user.isEmpty() ? "用户" : item.user);
            location.setText(CommentRow.normalizeLocation(item.location));
            location.setCompoundDrawablesRelativeWithIntrinsicBounds(
                tinted(getContext(), R.drawable.ic_location,
                    NativeTheme.tertiary(getContext())), null, null, null);
            likes.setText(" " + NativeTheme.count(item.like));
            likes.setCompoundDrawablesRelativeWithIntrinsicBounds(
                tinted(getContext(), R.drawable.ic_heart, NativeTheme.ACCENT),
                null, null, null);
            time.setText(NativeTheme.commentTime(item.time));
            time.setTextColor(NativeTheme.freshnessColor(item.time));
            time.setCompoundDrawablesRelativeWithIntrinsicBounds(
                tinted(getContext(), R.drawable.ic_clock,
                    NativeTheme.freshnessColor(item.time)), null, null, null);
            message.setText(item.message == null ? "" : item.message);
            imageStrip.setImages(item.images, item.imageRatios, true, image);
            if (item.avatar == null || item.avatar.isEmpty()) {
                avatar.setImageResource(android.R.drawable.sym_def_app_icon);
            } else {
                Glide.with(this).load(item.avatar).transform(new CircleCrop()).into(avatar);
            }
        }
    }

    private static final class MoreRow extends LinearLayout {
        private final TextView button;

        MoreRow(Context context) {
            super(context);
            setOrientation(VERTICAL);
            setPadding(NativeTheme.dp(context, 14),
                NativeTheme.dp(context, 31), NativeTheme.dp(context, 14), 0);
            button = new TextView(context);
            button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            button.setTypeface(NativeTheme.titleTypeface());
            button.setGravity(Gravity.CENTER);
            addView(button, new LinearLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 48)));
        }

        void setItem(CommentItem root, ReplyState state, RunnableAction loadMore) {
            boolean showMore = state != null && state.hasMore;
            boolean loading = state != null && state.loading;
            button.setText(showMore
                ? (loading ? "加载中…" : "加载更多回复")
                : "没有更多回复");
            int accent = NativeTheme.navBlue(getContext());
            int base = showMore
                ? Color.argb(158, Color.red(accent), Color.green(accent), Color.blue(accent))
                : NativeTheme.tertiary(getContext());
            button.setTextColor(base);
            int border = showMore
                ? Color.argb(87, Color.red(accent), Color.green(accent), Color.blue(accent))
                : Color.argb(87, Color.red(base), Color.green(base), Color.blue(base));
            GradientDrawable outline = new GradientDrawable();
            outline.setColor(Color.TRANSPARENT);
            outline.setCornerRadius(NativeTheme.dp(getContext(), 3.5f));
            outline.setStroke(Math.max(1, NativeTheme.dp(getContext(), 1)), border);
            button.setBackground(outline);
            button.setEnabled(showMore && !loading);
            button.setOnClickListener(v -> {
                if (!showMore || loading) return;
                if (loadMore != null) loadMore.run();
            });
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

    /**
     * Fixed-height, aspect-ratio picture flow. Tiles keep the picture's own
     * width/height ratio, wrap only when the next tile would not fit, and are
     * never stretched to fill an equal-width column.
     */
    private static final class ImageStrip extends ViewGroup {
        private final List<ImageView> tiles = new ArrayList<>();
        private final List<String> urls = new ArrayList<>();
        private final List<Float> ratios = new ArrayList<>();
        private ImageAction action;
        private int tileHeight;
        private int gap;
        private int[] childX = new int[0];
        private int[] childY = new int[0];
        private int[] childW = new int[0];
        private int plannedHeight = 0;

        ImageStrip(Context context) {
            super(context);
            gap = NativeTheme.dp(context, 6);
            setVisibility(GONE);
        }

        void setImages(List<String> values, List<Float> sourceRatios,
                       boolean compact, ImageAction imageAction) {
            removeAllViews();
            tiles.clear();
            urls.clear();
            ratios.clear();
            action = imageAction;
            if (values != null) {
                for (int i = 0; i < values.size(); i++) {
                    String url = values.get(i);
                    if (url == null || url.isEmpty()) continue;
                    float ratio = sourceRatios != null && i < sourceRatios.size()
                        ? sourceRatios.get(i) : 0f;
                    if (!Float.isFinite(ratio) || ratio <= 0.05f) ratio = 4f / 3f;
                    ratio = Math.max(0.2f, Math.min(5f, ratio));
                    urls.add(url);
                    ratios.add(ratio);
                }
            }
            if (urls.isEmpty()) {
                setVisibility(GONE);
                plannedHeight = 0;
                requestLayout();
                return;
            }
            setVisibility(VISIBLE);
            tileHeight = NativeTheme.dp(getContext(), compact ? 92 : 136);
            for (int i = 0; i < urls.size(); i++) {
                ImageView image = new ImageView(getContext());
                image.setScaleType(ImageView.ScaleType.FIT_CENTER);
                image.setBackground(NativeTheme.rounded(0xFFEEEEEE,
                    NativeTheme.dp(getContext(), 9)));
                image.setClipToOutline(true);
                final int index = i;
                image.setOnClickListener(v -> {
                    if (action != null) action.open(urls, index);
                });
                Glide.with(this).load(urls.get(i)).into(image);
                addView(image);
                tiles.add(image);
            }
            requestLayout();
            invalidate();
        }

        private int tileWidth(int index, int available) {
            float ratio = index < ratios.size() ? ratios.get(index) : 4f / 3f;
            float width = Math.max(1f, tileHeight * ratio);
            return Math.max(1, Math.min(available, Math.round(width)));
        }

        private void plan(int width) {
            int count = tiles.size();
            childX = new int[count];
            childY = new int[count];
            childW = new int[count];
            int x = 0;
            int y = 0;
            for (int i = 0; i < count; i++) {
                int w = tileWidth(i, Math.max(1, width));
                if (x > 0 && x + gap + w > width) {
                    x = 0;
                    y += tileHeight + gap;
                }
                childX[i] = x;
                childY[i] = y;
                childW[i] = w;
                x += w + gap;
            }
            plannedHeight = count == 0 ? 0 : y + tileHeight;
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            if (width <= 0) width = getSuggestedMinimumWidth();
            plan(width);
            for (int i = 0; i < getChildCount(); i++) {
                getChildAt(i).measure(
                    MeasureSpec.makeMeasureSpec(childW[i], MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(tileHeight, MeasureSpec.EXACTLY));
            }
            setMeasuredDimension(width, plannedHeight);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            plan(Math.max(1, r - l));
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                child.layout(childX[i], childY[i],
                    childX[i] + childW[i], childY[i] + tileHeight);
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
