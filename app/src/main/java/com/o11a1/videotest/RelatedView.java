package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.bumptech.glide.Glide;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Recommendation page under the player, equivalent to iOS RelatedViewController. */
final class RelatedView extends FrameLayout {
    interface Listener {
        void onOpenVideo(VideoItem item);
    }

    private final Context context;
    private final BiliExtras extras;
    private final LinearLayout stack;
    private final TextView status;
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Listener listener;
    private boolean destroyed = false;

    RelatedView(Context context, BiliExtras extras, String bvid) {
        super(context);
        this.context = context;
        this.extras = extras;
        setBackgroundColor(NativeTheme.surface(context));

        ScrollView scroll = new ScrollView(context);
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, NativeTheme.dp(context, 158));
        addView(scroll, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        stack = new LinearLayout(context);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setPadding(NativeTheme.dp(context, 16), NativeTheme.dp(context, 16),
            NativeTheme.dp(context, 16), NativeTheme.dp(context, 24));
        scroll.addView(stack, new ScrollView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView title = new TextView(context);
        title.setText("相关推荐");
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        title.setTypeface(NativeTheme.titleTypeface());
        stack.addView(title);

        status = new TextView(context);
        status.setText("正在加载推荐…");
        status.setTextColor(NativeTheme.secondary(context));
        status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, NativeTheme.dp(context, 24), 0, 0);
        stack.addView(status);

        load(bvid);
    }

    void setListener(Listener value) {
        listener = value;
    }

    private void load(String bvid) {
        pool.execute(() -> {
            JSONObject value = extras.related(bvid);
            main.post(() -> {
                if (destroyed) return;
                if (value == null || !value.optBoolean("ok", false)) {
                    status.setText(value == null ? "推荐加载失败"
                        : value.optString("error", "推荐加载失败"));
                    return;
                }
                stack.removeView(status);
                JSONArray items = value.optJSONArray("items");
                if (items == null || items.length() == 0) {
                    status.setText("暂无相关推荐");
                    return;
                }
                for (int i = 0; i < items.length(); i++) {
                    JSONObject row = items.optJSONObject(i);
                    if (row == null) continue;
                    VideoItem video = VideoItem.from(row);
                    if (video.bvid.isEmpty()) continue;
                    View view = videoRow(video);
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
                    params.topMargin = NativeTheme.dp(context, 6);
                    stack.addView(view, params);
                }
            });
        });
    }

    private View videoRow(VideoItem video) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        row.setPadding(0, NativeTheme.dp(context, 6), 0, NativeTheme.dp(context, 6));
        row.setOnClickListener(v -> {
            if (listener != null) listener.onOpenVideo(video);
        });

        FrameLayout thumb = new FrameLayout(context);
        thumb.setBackground(NativeTheme.rounded(0xFFE4E7EC, NativeTheme.dp(context, 10)));
        thumb.setClipToOutline(true);
        row.addView(thumb, new LinearLayout.LayoutParams(
            NativeTheme.dp(context, 132), NativeTheme.dp(context, 74)));

        ImageView image = new ImageView(context);
        image.setScaleType(ImageView.ScaleType.CENTER_CROP);
        thumb.addView(image, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        Glide.with(this).load(video.pic).centerCrop().into(image);

        TextView duration = new TextView(context);
        duration.setText(video.duration);
        duration.setTextColor(Color.WHITE);
        duration.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        duration.setTypeface(NativeTheme.numberTypeface());
        duration.setPadding(NativeTheme.dp(context, 4), 0, NativeTheme.dp(context, 4), 0);
        duration.setBackground(NativeTheme.rounded(0xB3000000, NativeTheme.dp(context, 8)));
        FrameLayout.LayoutParams durationParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        durationParams.gravity = Gravity.END | Gravity.BOTTOM;
        durationParams.rightMargin = NativeTheme.dp(context, 4);
        durationParams.bottomMargin = NativeTheme.dp(context, 4);
        thumb.addView(duration, durationParams);

        LinearLayout copy = new LinearLayout(context);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setMinimumHeight(NativeTheme.dp(context, 74));
        LinearLayout.LayoutParams copyParams = new LinearLayout.LayoutParams(
            0, LayoutParams.WRAP_CONTENT, 1f);
        copyParams.leftMargin = NativeTheme.dp(context, 10);
        row.addView(copy, copyParams);

        TextView title = new TextView(context);
        title.setText(video.title);
        title.setTextColor(NativeTheme.foreground(context));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLineSpacing(0, 1.15f);
        copy.addView(title, new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        TextView owner = new TextView(context);
        owner.setText(video.owner == null ? "" : video.owner);
        owner.setTextColor(NativeTheme.secondary(context));
        owner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        owner.setSingleLine(true);
        owner.setEllipsize(TextUtils.TruncateAt.END);
        owner.setVisibility(owner.getText().length() == 0 ? GONE : VISIBLE);
        LinearLayout.LayoutParams ownerParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ownerParams.topMargin = NativeTheme.dp(context, 3);
        copy.addView(owner, ownerParams);

        View spacer = new View(context);
        copy.addView(spacer, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f));

        TextView meta = new TextView(context);
        StringBuilder text = new StringBuilder();
        if (video.play > 0) {
            text.append(NativeTheme.count(video.play)).append("播放");
        }
        String fresh = NativeTheme.freshness(video.pubdate);
        if (!fresh.isEmpty()) {
            if (text.length() > 0) text.append(" · ");
            text.append(fresh);
        }
        meta.setText(text.toString());
        meta.setTextColor(NativeTheme.tertiary(context));
        meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        meta.setSingleLine(true);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = NativeTheme.dp(context, 4);
        copy.addView(meta, metaParams);
        return row;
    }

    void destroy() {
        destroyed = true;
        pool.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }
}
