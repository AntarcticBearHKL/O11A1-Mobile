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
    private final LinearLayout media;
    private final LinearLayout videoCard;
    private final ImageView videoCover;
    private final TextView videoDuration;
    private final TextView videoTitle;
    private final TextView videoMeta;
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
        content.setPadding(dp(18), dp(18), dp(18), dp(22));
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
        content.addView(header, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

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
        content.addView(text, textParams);

        media = new LinearLayout(context);
        media.setOrientation(LinearLayout.VERTICAL);
        media.setVisibility(GONE);
        LinearLayout.LayoutParams mediaParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mediaParams.topMargin = dp(12);
        content.addView(media, mediaParams);

        videoCard = new LinearLayout(context);
        videoCard.setOrientation(LinearLayout.HORIZONTAL);
        videoCard.setGravity(Gravity.CENTER_VERTICAL);
        videoCard.setPadding(dp(8), dp(8), dp(8), dp(8));
        videoCard.setBackground(NativeTheme.rounded(NativeTheme.surface(context), dp(12)));
        videoCard.setVisibility(GONE);
        LinearLayout.LayoutParams videoParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(96));
        videoParams.topMargin = dp(12);
        content.addView(videoCard, videoParams);

        FrameLayout coverHost = new FrameLayout(context);
        coverHost.setClipToOutline(true);
        coverHost.setBackground(NativeTheme.rounded(
            NativeTheme.tertiary(context), dp(8)));
        videoCard.addView(coverHost, new LinearLayout.LayoutParams(dp(128), dp(76)));

        videoCover = new ImageView(context);
        videoCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverHost.addView(videoCover, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        videoDuration = new TextView(context);
        videoDuration.setTextColor(Color.WHITE);
        videoDuration.setTextSize(TypedValue.COMPLEX_UNIT_SP, 9);
        videoDuration.setTypeface(Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
        videoDuration.setGravity(Gravity.CENTER);
        videoDuration.setBackground(NativeTheme.rounded(0xA6000000, dp(4)));
        videoDuration.setPadding(dp(3), dp(1), dp(3), dp(1));
        videoDuration.setVisibility(GONE);
        FrameLayout.LayoutParams durationParams = new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT);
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
        videoTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        videoTitle.setTypeface(NativeTheme.titleTypeface());
        videoTitle.setMaxLines(2);
        videoTitle.setEllipsize(TextUtils.TruncateAt.END);
        videoText.addView(videoTitle);

        videoMeta = new TextView(context);
        videoMeta.setTextColor(NativeTheme.secondary(context));
        videoMeta.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        videoMeta.setSingleLine(true);
        videoMeta.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = dp(6);
        videoText.addView(videoMeta, metaParams);

        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        footerParams.topMargin = dp(14);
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
            StringBuilder meta = new StringBuilder();
            if (!video.playText.isEmpty()) meta.append(video.playText).append(" 播放");
            if (!video.duration.isEmpty() && !"00:00".equals(video.duration)) {
                if (meta.length() > 0) meta.append(" · ");
                meta.append(video.duration);
            }
            videoMeta.setText(meta.toString());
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
        media.removeAllViews();
        if (images == null || images.isEmpty()) {
            media.setVisibility(GONE);
            return;
        }
        media.setVisibility(VISIBLE);
        int count = Math.min(9, images.size());
        if (count == 1) {
            ImageView image = new ImageView(getContext());
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setBackground(NativeTheme.rounded(
                NativeTheme.surface(getContext()), dp(10)));
            image.setClipToOutline(true);
            Glide.with(this).load(images.get(0)).centerCrop().into(image);
            media.addView(image, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(230)));
            return;
        }
        int columns = (count == 2 || count == 4) ? 2 : 3;
        int index = 0;
        while (index < count) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBaselineAligned(false);
            for (int column = 0; column < columns; column += 1) {
                if (index < count) {
                    AspectImageView square = new AspectImageView(getContext());
                    square.setAspect(1f);
                    square.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    square.setBackground(NativeTheme.rounded(
                        NativeTheme.surface(getContext()), dp(10)));
                    square.setClipToOutline(true);
                    Glide.with(this).load(images.get(index)).centerCrop().into(square);
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                    if (column > 0) params.leftMargin = dp(5);
                    row.addView(square, params);
                    index += 1;
                } else {
                    View spacer = new View(getContext());
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        0, 1, 1f);
                    if (column > 0) params.leftMargin = dp(5);
                    row.addView(spacer, params);
                }
            }
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
            if (media.getChildCount() > 0) rowParams.topMargin = dp(5);
            media.addView(row, rowParams);
        }
    }

    private int dp(float value) {
        return NativeTheme.dp(getContext(), value);
    }
}
