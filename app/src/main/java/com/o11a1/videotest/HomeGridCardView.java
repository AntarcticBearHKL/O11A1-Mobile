package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.bumptech.glide.Glide;

/**
 * Compact two-column home card, ported from iOS HomeGridCell/MiniVideoCardView.
 * The title uses the lighter 14sp / 72% treatment while the cover keeps the
 * duration, owner, live and progress overlays.
 */
final class HomeGridCardView extends LinearLayout {
    final FrameLayout mediaHost;
    private final ImageView cover;
    private final TextView title;
    private final TextView owner;
    private final TextView play;
    private final TextView time;
    private final TextView duration;
    private final TextView live;
    private final View progress;
    private final View progressFill;
    private VideoItem item;
    private Runnable onOpen;

    HomeGridCardView(Context context) {
        super(context);
        setOrientation(VERTICAL);
        GradientDrawable bg = NativeTheme.rounded(NativeTheme.card(context),
            NativeTheme.dp(context, 6));
        bg.setStroke(Math.max(1, NativeTheme.dp(context, 0.5f)),
            NativeTheme.hairline(context));
        setBackground(bg);
        setClipToOutline(true);
        setClipChildren(true);

        FrameLayout media = new FrameLayout(context) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int width = MeasureSpec.getSize(widthSpec);
                int height = Math.round(width * 3f / 4f);
                super.onMeasure(widthSpec,
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            }
        };
        media.setClipChildren(true);
        addView(media, new LayoutParams(LayoutParams.MATCH_PARENT,
            LayoutParams.WRAP_CONTENT));

        cover = new ImageView(context);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackgroundColor(0xFFE4E7EC);
        media.addView(cover, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        mediaHost = new FrameLayout(context);
        mediaHost.setClickable(false);
        media.addView(mediaHost, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        owner = new TextView(context);
        owner.setTextColor(Color.WHITE);
        owner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        owner.setSingleLine(true);
        owner.setEllipsize(TextUtils.TruncateAt.END);
        owner.setShadowLayer(3f, 1f, 1f, 0xCC000000);
        FrameLayout.LayoutParams ownerParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        ownerParams.gravity = Gravity.BOTTOM | Gravity.START;
        ownerParams.leftMargin = NativeTheme.dp(context, 8);
        ownerParams.rightMargin = NativeTheme.dp(context, 56);
        ownerParams.bottomMargin = NativeTheme.dp(context, 7);
        media.addView(owner, ownerParams);

        duration = new TextView(context);
        duration.setTextColor(Color.WHITE);
        duration.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        duration.setTypeface(NativeTheme.numberTypeface());
        duration.setGravity(Gravity.END | Gravity.BOTTOM);
        duration.setShadowLayer(3f, 1f, 1f, 0xCC000000);
        FrameLayout.LayoutParams durationParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        durationParams.gravity = Gravity.END | Gravity.BOTTOM;
        durationParams.rightMargin = NativeTheme.dp(context, 8);
        durationParams.bottomMargin = NativeTheme.dp(context, 6);
        media.addView(duration, durationParams);

        live = new TextView(context);
        live.setText("LIVE");
        live.setTextColor(Color.WHITE);
        live.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        live.setTypeface(NativeTheme.titleTypeface());
        live.setGravity(Gravity.CENTER);
        live.setPadding(NativeTheme.dp(context, 7), NativeTheme.dp(context, 1),
            NativeTheme.dp(context, 7), NativeTheme.dp(context, 1));
        live.setBackground(NativeTheme.rounded(0xFFE53E3E, NativeTheme.dp(context, 11)));
        FrameLayout.LayoutParams liveParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
        liveParams.leftMargin = NativeTheme.dp(context, 8);
        liveParams.topMargin = NativeTheme.dp(context, 8);
        media.addView(live, liveParams);

        FrameLayout progressTrack = new FrameLayout(context);
        progressTrack.setBackgroundColor(0x47FFFFFF);
        progress = progressTrack;
        FrameLayout.LayoutParams progressParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, NativeTheme.dp(context, 3));
        progressParams.gravity = Gravity.BOTTOM;
        media.addView(progress, progressParams);
        progressFill = new View(context);
        progressFill.setBackgroundColor(0xFFFF2D2D);
        progressTrack.addView(progressFill, new FrameLayout.LayoutParams(
            0, FrameLayout.LayoutParams.MATCH_PARENT));

        LinearLayout info = new LinearLayout(context);
        info.setOrientation(VERTICAL);
        info.setPadding(NativeTheme.dp(context, 8), NativeTheme.dp(context, 8),
            NativeTheme.dp(context, 8), NativeTheme.dp(context, 10));
        addView(info, new LayoutParams(LayoutParams.MATCH_PARENT,
            LayoutParams.WRAP_CONTENT));

        title = new TextView(context);
        title.setTextColor((NativeTheme.foreground(context) & 0x00FFFFFF) | 0xB8000000);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        title.setTypeface(android.graphics.Typeface.create(
            android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.NORMAL));
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setLineSpacing(0, 1.1f);
        title.setMinHeight(NativeTheme.dp(context, 36));
        info.addView(title, new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        LinearLayout meta = new LinearLayout(context);
        meta.setOrientation(HORIZONTAL);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = NativeTheme.dp(context, 6);
        info.addView(meta, metaParams);

        play = new TextView(context);
        play.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        play.setTypeface(android.graphics.Typeface.create(
            "sans-serif-light", android.graphics.Typeface.NORMAL));
        play.setFontFeatureSettings("'tnum' 1");
        play.setSingleLine(true);
        meta.addView(play, new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        View spacer = new View(context);
        meta.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        time = new TextView(context);
        time.setTextColor(NativeTheme.tertiary(context));
        time.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        time.setTypeface(android.graphics.Typeface.create(
            "sans-serif-light", android.graphics.Typeface.NORMAL));
        time.setFontFeatureSettings("'tnum' 1");
        time.setSingleLine(true);
        meta.addView(time, new LinearLayout.LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));

        setOnClickListener(v -> {
            if (onOpen != null) onOpen.run();
        });
    }

    void setItem(VideoItem value, Runnable open) {
        item = value;
        onOpen = open;
        title.setText(value.title);
        owner.setText(value.owner);
        play.setText(value.playText.isEmpty() ? "" : value.playText + "播放");
        play.setTextColor(NativeTheme.playColor(value.play));
        time.setText(NativeTheme.freshness(value.pubdate));
        time.setTextColor(NativeTheme.freshnessColor(value.pubdate));
        duration.setText(value.live ? "" : value.duration);
        duration.setVisibility(value.live ? GONE : VISIBLE);
        live.setVisibility(value.live ? VISIBLE : GONE);
        if (value.progressSec > 0 && value.durationSec > 0) {
            float ratio = Math.min(1f, value.progressSec / (float) value.durationSec);
            progress.setVisibility(VISIBLE);
            progress.post(() -> {
                ViewGroup.LayoutParams lp = progressFill.getLayoutParams();
                lp.width = Math.round(progress.getWidth() * ratio);
                progressFill.setLayoutParams(lp);
            });
        } else {
            progress.setVisibility(GONE);
        }
        Glide.with(this).load(value.pic).centerCrop().into(cover);
    }

    VideoItem item() {
        return item;
    }

    FrameLayout mediaHost() {
        return mediaHost;
    }
}
