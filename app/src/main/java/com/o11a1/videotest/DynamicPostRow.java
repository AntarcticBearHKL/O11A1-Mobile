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

/** Flat timeline row used by the dynamic tab. */
final class DynamicPostRow extends FrameLayout {
    interface OnVideo {
        void open(VideoItem item, View source);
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
    private final OnVideo onVideo;
    private VideoItem video;

    DynamicPostRow(Context context, OnVideo onVideo) {
        super(context);
        this.onVideo = onVideo;
        setBackgroundColor(Color.TRANSPARENT);

        avatar = new ImageView(context);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setClipToOutline(true);
        GradientDrawable avatarBg = NativeTheme.rounded(
            NativeTheme.tertiary(context), dp(17));
        avatar.setBackground(avatarBg);
        LayoutParams avatarParams = new LayoutParams(dp(34), dp(34));
        avatarParams.leftMargin = dp(18);
        avatarParams.topMargin = dp(16);
        addView(avatar, avatarParams);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, 0, 0, dp(16));
        LayoutParams contentParams = new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        contentParams.leftMargin = dp(64);
        contentParams.rightMargin = dp(18);
        contentParams.topMargin = dp(16);
        addView(content, contentParams);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setLayoutParams(new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(34)));
        content.addView(header);

        author = new TextView(context);
        author.setTextColor(NativeTheme.foreground(context));
        author.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        author.setTypeface(NativeTheme.titleTypeface());
        author.setSingleLine(true);
        author.setEllipsize(TextUtils.TruncateAt.END);
        header.addView(author);

        time = new TextView(context);
        time.setTextColor(NativeTheme.tertiary(context));
        time.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        time.setSingleLine(true);
        LinearLayout.LayoutParams timeParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        timeParams.topMargin = dp(2);
        header.addView(time, timeParams);

        text = new TextView(context);
        text.setTextColor(NativeTheme.foreground(context));
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        text.setLineSpacing(dp(5), 1.2f);
        text.setVisibility(GONE);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        textParams.topMargin = dp(10);
        content.addView(text, textParams);

        media = new LinearLayout(context);
        media.setOrientation(LinearLayout.VERTICAL);
        media.setVisibility(GONE);
        LinearLayout.LayoutParams mediaParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        mediaParams.topMargin = dp(10);
        content.addView(media, mediaParams);

        videoCard = new LinearLayout(context);
        videoCard.setOrientation(LinearLayout.HORIZONTAL);
        videoCard.setGravity(Gravity.CENTER_VERTICAL);
        videoCard.setPadding(dp(8), dp(8), dp(8), dp(8));
        videoCard.setVisibility(GONE);
        videoCard.setOnClickListener(v -> {
            if (video != null && onVideo != null) onVideo.open(video, videoCard);
        });
        LinearLayout.LayoutParams videoParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(82));
        videoParams.topMargin = dp(10);
        content.addView(videoCard, videoParams);

        FrameLayout coverHost = new FrameLayout(context);
        coverHost.setClipToOutline(true);
        coverHost.setBackground(NativeTheme.rounded(
            NativeTheme.tertiary(context), dp(8)));
        videoCard.addView(coverHost, new LinearLayout.LayoutParams(dp(120), dp(66)));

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
        videoTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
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
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        metaParams.topMargin = dp(5);
        videoText.addView(videoMeta, metaParams);

        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        footerParams.topMargin = dp(10);
        content.addView(footer, footerParams);

        likeCount = new TextView(context);
        commentCount = new TextView(context);
        footer.addView(makeStat(R.drawable.ic_dynamic_like, likeCount), statParams());
        footer.addView(makeStat(R.drawable.ic_comment_bubble, commentCount), statParams());

        separator = new View(context);
        separator.setBackgroundColor(NativeTheme.hairline(context));
        LayoutParams separatorParams = new LayoutParams(
            LayoutParams.MATCH_PARENT, Math.max(1, dp(0.5f)));
        separatorParams.gravity = Gravity.BOTTOM;
        separatorParams.leftMargin = dp(64);
        separatorParams.rightMargin = dp(18);
        addView(separator, separatorParams);
    }

    private View makeStat(int iconRes, TextView count) {
        LinearLayout group = new LinearLayout(getContext());
        group.setOrientation(LinearLayout.HORIZONTAL);
        group.setGravity(Gravity.CENTER_VERTICAL);

        ImageView icon = new ImageView(getContext());
        icon.setImageResource(iconRes);
        icon.setColorFilter(NativeTheme.tertiary(getContext()));
        group.addView(icon, new LinearLayout.LayoutParams(dp(13), dp(13)));

        count.setTextColor(NativeTheme.tertiary(getContext()));
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        count.setTypeface(NativeTheme.numberTypeface());
        LinearLayout.LayoutParams countParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        countParams.leftMargin = dp(4);
        group.addView(count, countParams);
        return group;
    }

    private LinearLayout.LayoutParams statParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        params.rightMargin = dp(16);
        return params;
    }

    void bind(DynamicItem item) {
        Context context = getContext();
        author.setText(item.author);
        author.setTextColor(NativeTheme.foreground(context));
        time.setText(NativeTheme.freshness(item.time));
        time.setTextColor(NativeTheme.tertiary(context));
        time.setVisibility(time.getText().length() == 0 ? GONE : VISIBLE);

        if (item.avatar.isEmpty()) {
            Glide.with(this).clear(avatar);
            avatar.setImageDrawable(null);
        } else {
            Glide.with(this).load(item.avatar)
                .transform(new CircleCrop()).into(avatar);
        }

        if (item.text.isEmpty()) {
            text.setVisibility(GONE);
        } else {
            text.setVisibility(VISIBLE);
            text.setText(item.text);
            text.setTextColor(NativeTheme.foreground(context));
        }

        buildMedia(item.images);

        video = item.video;
        if (item.video != null) {
            VideoItem value = item.video;
            videoCard.setVisibility(VISIBLE);
            videoCard.setBackground(NativeTheme.rounded(
                NativeTheme.surface(context), dp(12)));
            videoCover.setImageDrawable(null);
            if (!value.pic.isEmpty()) {
                Glide.with(this).load(value.pic).centerCrop().into(videoCover);
            }
            videoTitle.setText(value.title);
            videoTitle.setTextColor(NativeTheme.foreground(context));
            StringBuilder meta = new StringBuilder();
            if (!value.playText.isEmpty()) meta.append(value.playText).append(" 播放");
            if (!value.duration.isEmpty() && !"00:00".equals(value.duration)) {
                if (meta.length() > 0) meta.append(" · ");
                meta.append(value.duration);
            }
            videoMeta.setText(meta.toString());
            videoMeta.setTextColor(NativeTheme.secondary(context));
            boolean hasDuration = !value.duration.isEmpty()
                && !"00:00".equals(value.duration);
            videoDuration.setVisibility(hasDuration ? VISIBLE : GONE);
            videoDuration.setText(hasDuration ? value.duration : "");
        } else {
            videoCard.setVisibility(GONE);
            Glide.with(this).clear(videoCover);
            videoCover.setImageDrawable(null);
        }

        likeCount.setText(NativeTheme.count(item.likes));
        commentCount.setText(NativeTheme.count(item.comments));
        likeCount.setTextColor(NativeTheme.tertiary(context));
        commentCount.setTextColor(NativeTheme.tertiary(context));
        separator.setBackgroundColor(NativeTheme.hairline(context));
    }

    private void buildMedia(List<String> images) {
        media.removeAllViews();
        if (images == null || images.isEmpty()) {
            media.setVisibility(GONE);
            return;
        }
        media.setVisibility(VISIBLE);
        int count = Math.min(9, images.size());
        int columns = count == 1 ? 1 : (count == 2 || count == 4 ? 2 : 3);
        float aspect = count == 1 ? 0.625f : 1f;
        int index = 0;
        while (index < count) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBaselineAligned(false);
            for (int column = 0; column < columns; column += 1) {
                int child = index + column;
                if (child < count) {
                    AspectImageView image = new AspectImageView(getContext());
                    image.setAspect(aspect);
                    image.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    image.setBackground(NativeTheme.rounded(
                        NativeTheme.surface(getContext()), dp(10)));
                    image.setClipToOutline(true);
                    Glide.with(this).load(images.get(child)).centerCrop().into(image);
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
                    if (column > 0) params.leftMargin = dp(4);
                    row.addView(image, params);
                } else {
                    View spacer = new View(getContext());
                    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        0, 1, 1f);
                    if (column > 0) params.leftMargin = dp(4);
                    row.addView(spacer, params);
                }
            }
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
            if (media.getChildCount() > 0) rowParams.topMargin = dp(4);
            media.addView(row, rowParams);
            index += columns;
        }
    }

    private int dp(float value) {
        return NativeTheme.dp(getContext(), value);
    }
}
