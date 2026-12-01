package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CircleCrop;

import java.util.List;

/** Flat, roomy dynamic timeline row with a comment-style top divider. */
final class DynamicPostRow extends FrameLayout {
    interface OnOpen {
        void open(DynamicItem item, View source);
    }

    private final ImageView avatar;
    private final TextView author;
    private final TextView time;
    private final TextView text;
    private final HorizontalScrollView media;
    private final LinearLayout mediaRow;
    private final LinearLayout videoCard;
    private final ImageView videoCover;
    private final TextView videoDuration;
    private final TextView videoTitle;
    private final TextView videoOwner;
    private final TextView videoPlay;
    private final TextView videoTime;
    private final TextView likeCount;
    private final TextView commentCount;
    private final View separator;
    private final OnOpen onOpen;
    private DynamicItem item;

    DynamicPostRow(Context context, OnOpen onOpen) {
        super(context);
        this.onOpen = onOpen;
        setBackgroundColor(Color.TRANSPARENT);
        setClickable(true);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(10), 0, dp(22));
        addView(content, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        separator = new View(context);
        separator.setBackgroundColor(NativeTheme.commentSeparator(context));
        LayoutParams separatorParams = new LayoutParams(
            LayoutParams.MATCH_PARENT, Math.max(1, dp(0.5f)));
        separatorParams.gravity = Gravity.TOP;
        separatorParams.leftMargin = dp(18);
        separatorParams.rightMargin = dp(18);
        addView(separator, separatorParams);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(54));
        LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        headerParams.leftMargin = dp(18);
        headerParams.rightMargin = dp(18);
        content.addView(header, headerParams);

        avatar = new ImageView(context);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setClipToOutline(true);
        avatar.setBackground(NativeTheme.rounded(
            NativeTheme.tertiary(context), dp(21)));
        header.addView(avatar, new LinearLayout.LayoutParams(dp(42), dp(42)));

        author = new TextView(context);
        author.setTextColor(NativeTheme.foreground(context));
        author.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        author.setTypeface(NativeTheme.titleTypeface());
        author.setSingleLine(true);
        author.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams authorParams = new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        authorParams.leftMargin = dp(10);
        header.addView(author, authorParams);

        time = new TextView(context);
        time.setTextColor(NativeTheme.tertiary(context));
        time.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        time.setTypeface(NativeTheme.numberTypeface());
        time.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        time.setSingleLine(true);
        LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        timeParams.leftMargin = dp(12);
        header.addView(time, timeParams);

        text = new TextView(context);
        text.setTextColor((NativeTheme.foreground(context) & 0x00FFFFFF) | 0xEB000000);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        text.setLineSpacing(dp(5), 1.2f);
        text.setVisibility(GONE);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        textParams.topMargin = dp(12);
        textParams.leftMargin = dp(18);
        textParams.rightMargin = dp(18);
        content.addView(text, textParams);

        // Full-bleed image rail with tall cards and horizontal fling.
        media = new HorizontalScrollView(context);
        media.setHorizontalScrollBarEnabled(false);
        media.setOverScrollMode(OVER_SCROLL_NEVER);
        media.setClipToPadding(false);
        media.setPadding(dp(18), 0, dp(18), 0);
        media.setVisibility(GONE);
        LinearLayout.LayoutParams mediaParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mediaParams.topMargin = dp(12);
        content.addView(media, mediaParams);

        mediaRow = new LinearLayout(context);
        mediaRow.setOrientation(LinearLayout.HORIZONTAL);
        mediaRow.setBaselineAligned(false);
        media.addView(mediaRow, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.WRAP_CONTENT));

        videoCard = new LinearLayout(context);
        videoCard.setOrientation(LinearLayout.HORIZONTAL);
        videoCard.setGravity(Gravity.CENTER_VERTICAL);
        videoCard.setPadding(dp(8), dp(8), dp(8), dp(8));
        videoCard.setBackground(NativeTheme.rounded(
            NativeTheme.surface(context), NativeTheme.videoCornerRadius(context)));
        videoCard.setVisibility(GONE);
        LinearLayout.LayoutParams videoParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(132));
        videoParams.topMargin = dp(12);
        videoParams.leftMargin = dp(18);
        videoParams.rightMargin = dp(18);
        content.addView(videoCard, videoParams);

        FrameLayout coverHost = new FrameLayout(context);
        coverHost.setClipToOutline(true);
        coverHost.setBackground(NativeTheme.rounded(
            NativeTheme.tertiary(context), NativeTheme.videoCornerRadius(context)));
        videoCard.addView(coverHost, new LinearLayout.LayoutParams(dp(180), dp(108)));

        videoCover = new ImageView(context);
        videoCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverHost.addView(videoCover, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        videoDuration = new TextView(context);
        videoDuration.setTextColor(Color.WHITE);
        videoDuration.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        videoDuration.setTypeface(NativeTheme.numberTypeface());
        videoDuration.setGravity(Gravity.CENTER);
        videoDuration.setBackground(NativeTheme.rounded(0xA6000000, dp(4)));
        videoDuration.setPadding(dp(4), 0, dp(4), 0);
        videoDuration.setVisibility(GONE);
        FrameLayout.LayoutParams durationParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, dp(17));
        durationParams.gravity = Gravity.END | Gravity.BOTTOM;
        durationParams.rightMargin = dp(4);
        durationParams.bottomMargin = dp(4);
        coverHost.addView(videoDuration, durationParams);

        LinearLayout videoText = new LinearLayout(context);
        videoText.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams videoTextParams = new LinearLayout.LayoutParams(
            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        videoTextParams.leftMargin = dp(12);
        videoCard.addView(videoText, videoTextParams);

        videoTitle = new TextView(context);
        videoTitle.setTextColor(NativeTheme.foreground(context));
        videoTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        videoTitle.setTypeface(NativeTheme.titleTypeface());
        videoTitle.setMaxLines(2);
        videoTitle.setEllipsize(TextUtils.TruncateAt.END);
        videoText.addView(videoTitle);

        videoOwner = new TextView(context);
        videoOwner.setTextColor(NativeTheme.secondary(context));
        videoOwner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        videoOwner.setSingleLine(true);
        videoOwner.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams ownerParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        ownerParams.topMargin = dp(3);
        videoText.addView(videoOwner, ownerParams);

        LinearLayout metaRow = new LinearLayout(context);
        metaRow.setOrientation(LinearLayout.HORIZONTAL);
        metaRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = dp(3);
        videoText.addView(metaRow, metaParams);

        videoPlay = new TextView(context);
        videoPlay.setTextColor(NativeTheme.tertiary(context));
        videoPlay.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        videoPlay.setSingleLine(true);
        metaRow.addView(videoPlay);

        View metaSpacer = new View(context);
        metaRow.addView(metaSpacer, new LinearLayout.LayoutParams(
            0, 1, 1f));

        videoTime = new TextView(context);
        videoTime.setTextColor(NativeTheme.tertiary(context));
        videoTime.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        videoTime.setGravity(Gravity.END);
        videoTime.setSingleLine(true);
        metaRow.addView(videoTime);

        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        footerParams.topMargin = dp(14);
        footerParams.leftMargin = dp(18);
        footerParams.rightMargin = dp(18);
        content.addView(footer, footerParams);

        likeCount = new TextView(context);
        commentCount = new TextView(context);
        footer.addView(makeStat(R.drawable.ic_dynamic_like, likeCount), statParams());
        footer.addView(makeStat(R.drawable.ic_comment_bubble, commentCount), statParams());

        setOnClickListener(v -> {
            if (item != null && onOpen != null) onOpen.open(item, this);
        });
    }

    private View makeStat(int iconRes, TextView count) {
        LinearLayout group = new LinearLayout(getContext());
        group.setOrientation(LinearLayout.HORIZONTAL);
        group.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(getContext());
        icon.setImageResource(iconRes);
        icon.setColorFilter(NativeTheme.tertiary(getContext()));
        group.addView(icon, new LinearLayout.LayoutParams(dp(14), dp(14)));

        count.setTextColor(NativeTheme.tertiary(getContext()));
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        count.setTypeface(NativeTheme.numberTypeface());
        LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        countParams.leftMargin = dp(5);
        group.addView(count, countParams);
        return group;
    }

    private LinearLayout.LayoutParams statParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        params.rightMargin = dp(18);
        return params;
    }

    void bind(DynamicItem value, boolean showsTopSeparator) {
        item = value;
        Context context = getContext();
        author.setText(value.author);
        time.setText(NativeTheme.freshness(value.time));
        time.setTextColor(NativeTheme.freshnessColor(value.time));
        time.setVisibility(time.getText().length() == 0 ? GONE : VISIBLE);

        if (value.avatar.isEmpty()) {
            Glide.with(this).clear(avatar);
            avatar.setImageDrawable(null);
        } else {
            Glide.with(this).load(value.avatar)
                .transform(new CircleCrop()).into(avatar);
        }

        if (value.text.isEmpty()) {
            text.setVisibility(GONE);
        } else {
            text.setVisibility(VISIBLE);
            text.setText(value.text);
            text.setTextColor((NativeTheme.foreground(context) & 0x00FFFFFF) | 0xEB000000);
        }

        buildMedia(value.images);

        if (value.video != null) {
            VideoItem video = value.video;
            videoCard.setVisibility(VISIBLE);
            videoCover.setImageDrawable(null);
            if (!video.pic.isEmpty()) {
                Glide.with(this).load(video.pic).centerCrop().into(videoCover);
            }
            videoTitle.setText(video.title);
            videoOwner.setText(video.owner);
            videoOwner.setVisibility(video.owner.isEmpty() ? GONE : VISIBLE);
            videoPlay.setText(video.playText.isEmpty()
                ? "" : video.playText + " 播放");
            videoPlay.setTextColor(NativeTheme.playColor(video.play));
            videoTime.setText(NativeTheme.freshness(video.pubdate));
            videoTime.setTextColor(NativeTheme.freshnessColor(video.pubdate));
            videoTime.setVisibility(videoTime.getText().length() == 0
                ? GONE : VISIBLE);
            boolean hasDuration = !video.duration.isEmpty()
                && !"00:00".equals(video.duration);
            videoDuration.setVisibility(hasDuration ? VISIBLE : GONE);
            videoDuration.setText(hasDuration ? video.duration : "");
        } else {
            videoCard.setVisibility(GONE);
            Glide.with(this).clear(videoCover);
            videoCover.setImageDrawable(null);
        }

        likeCount.setText(NativeTheme.count(value.likes));
        commentCount.setText(NativeTheme.count(value.comments));
        separator.setVisibility(showsTopSeparator ? VISIBLE : GONE);
    }

    private void buildMedia(List<String> images) {
        mediaRow.removeAllViews();
        if (images == null || images.isEmpty()) {
            media.setVisibility(GONE);
            return;
        }
        media.setVisibility(VISIBLE);
        media.scrollTo(0, 0);

        int count = Math.min(9, images.size());
        int screen = getResources().getDisplayMetrics().widthPixels;
        int singleWidth = screen - dp(36);
        int cardWidth = Math.max(dp(220), Math.min(dp(360), screen - dp(52)));
        int cardHeight = dp(380);
        for (int i = 0; i < count; i += 1) {
            ImageView image = new ImageView(getContext());
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setBackground(NativeTheme.rounded(
                NativeTheme.surface(getContext()), dp(12)));
            image.setClipToOutline(true);
            Glide.with(this).load(images.get(i)).centerCrop().into(image);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                count == 1 ? singleWidth : cardWidth, cardHeight);
            if (i > 0) params.leftMargin = dp(10);
            mediaRow.addView(image, params);
        }
    }

    private int dp(float value) {
        return NativeTheme.dp(getContext(), value);
    }
}
