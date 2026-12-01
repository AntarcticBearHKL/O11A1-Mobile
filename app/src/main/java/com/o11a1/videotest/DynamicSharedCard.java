package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.View.MeasureSpec;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.resource.bitmap.CircleCrop;

import java.util.List;

/** Embedded original post under a forwarded dynamic. */
final class DynamicSharedCard extends LinearLayout {
    interface OnVideo {
        void open(VideoItem item, View source);
    }

    interface OnArticle {
        void open(long cvid, String title);
    }

    interface OnLink {
        void open(String url, String title);
    }

    private final LinearLayout header;
    private final ImageView avatar;
    private final TextView author;
    private final TextView text;
    private final HorizontalScrollView media;
    private final LinearLayout mediaRow;
    private final LinearLayout videoBox;
    private final ImageView videoCover;
    private final TextView videoDuration;
    private final TextView videoTitle;
    private final LinearLayout articleBox;
    private final ImageView articleCover;
    private final TextView articleTag;
    private final TextView articleTitle;
    private final TextView emptyLabel;
    private final OnVideo onVideo;
    private final OnArticle onArticle;
    private final OnLink onLink;
    private VideoItem video;
    private long articleId;
    private String articleTitleText = "";
    private String linkURL = "";
    private String linkTitleText = "";

    DynamicSharedCard(Context context, OnVideo onVideo,
                      OnArticle onArticle, OnLink onLink) {
        super(context);
        this.onVideo = onVideo;
        this.onArticle = onArticle;
        this.onLink = onLink;
        setOrientation(VERTICAL);
        setPadding(dp(10), dp(10), dp(10), dp(10));
        setBackground(NativeTheme.rounded(NativeTheme.surface(context), dp(12)));

        header = new LinearLayout(context);
        header.setOrientation(HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        addView(header, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        avatar = new ImageView(context);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setClipToOutline(true);
        avatar.setBackground(NativeTheme.rounded(
            NativeTheme.tertiary(context), dp(11)));
        header.addView(avatar, new LayoutParams(dp(22), dp(22)));

        author = new TextView(context);
        author.setTextColor((NativeTheme.foreground(context) & 0x00FFFFFF) | 0xD1000000);
        author.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        author.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        author.setSingleLine(true);
        author.setEllipsize(TextUtils.TruncateAt.END);
        LayoutParams authorParams = new LayoutParams(
            0, LayoutParams.WRAP_CONTENT, 1f);
        authorParams.leftMargin = dp(8);
        header.addView(author, authorParams);

        TextView tag = new TextView(context);
        tag.setText("原动态");
        tag.setTextColor(NativeTheme.tertiary(context));
        tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tag.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        header.addView(tag);

        text = new TextView(context);
        text.setTextColor((NativeTheme.foreground(context) & 0x00FFFFFF) | 0xDB000000);
        text.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        text.setLineSpacing(dp(1), 1.1f);
        text.setMaxLines(8);
        text.setEllipsize(TextUtils.TruncateAt.END);
        text.setVisibility(GONE);
        LayoutParams textParams = new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        textParams.topMargin = dp(8);
        addView(text, textParams);

        media = new HorizontalScrollView(context);
        media.setHorizontalScrollBarEnabled(false);
        media.setOverScrollMode(OVER_SCROLL_NEVER);
        media.setClipToPadding(false);
        media.setVisibility(GONE);
        LayoutParams mediaParams = new LayoutParams(
            LayoutParams.MATCH_PARENT, dp(140));
        mediaParams.topMargin = dp(8);
        addView(media, mediaParams);

        mediaRow = new LinearLayout(context);
        mediaRow.setOrientation(HORIZONTAL);
        media.addView(mediaRow, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.WRAP_CONTENT,
            FrameLayout.LayoutParams.MATCH_PARENT));

        videoBox = new LinearLayout(context);
        videoBox.setOrientation(VERTICAL);
        videoBox.setVisibility(GONE);
        LayoutParams videoParams = new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        videoParams.topMargin = dp(8);
        addView(videoBox, videoParams);
        videoBox.setOnClickListener(v -> {
            if (video != null && onVideo != null) onVideo.open(video, videoBox);
        });

        FrameLayout coverHost = new FrameLayout(context) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int width = MeasureSpec.getSize(widthSpec);
                setMeasuredDimension(width, Math.max(1, Math.round(width * 9f / 16f)));
            }
        };
        coverHost.setClipToOutline(true);
        coverHost.setBackground(NativeTheme.rounded(
            NativeTheme.tertiary(context), NativeTheme.videoCornerRadius(context)));
        videoBox.addView(coverHost, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        videoCover = new ImageView(context);
        videoCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        coverHost.addView(videoCover, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT));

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

        videoTitle = new TextView(context);
        videoTitle.setTextColor(NativeTheme.foreground(context));
        videoTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        videoTitle.setTypeface(NativeTheme.titleTypeface());
        videoTitle.setMaxLines(2);
        videoTitle.setEllipsize(TextUtils.TruncateAt.END);
        videoTitle.setLineSpacing(0, 0.94f);
        LayoutParams videoTitleParams = new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        videoTitleParams.topMargin = dp(6);
        videoBox.addView(videoTitle, videoTitleParams);

        articleBox = new LinearLayout(context);
        articleBox.setOrientation(HORIZONTAL);
        articleBox.setGravity(Gravity.CENTER_VERTICAL);
        articleBox.setPadding(dp(6), dp(4), dp(6), dp(4));
        articleBox.setBackground(NativeTheme.rounded(
            NativeTheme.background(context), dp(8)));
        articleBox.setVisibility(GONE);
        LayoutParams articleParams = new LayoutParams(
            LayoutParams.MATCH_PARENT, dp(68));
        articleParams.topMargin = dp(8);
        addView(articleBox, articleParams);
        articleBox.setOnClickListener(v -> {
            if (!linkURL.isEmpty() && onLink != null) {
                onLink.open(linkURL, linkTitleText);
            } else if (articleId > 0 && onArticle != null) {
                onArticle.open(articleId, articleTitleText);
            }
        });

        articleCover = new ImageView(context);
        articleCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        articleCover.setClipToOutline(true);
        articleCover.setBackground(NativeTheme.rounded(
            NativeTheme.tertiary(context), dp(8)));
        articleBox.addView(articleCover, new LayoutParams(dp(96), dp(60)));

        LinearLayout articleText = new LinearLayout(context);
        articleText.setOrientation(VERTICAL);
        LayoutParams articleTextParams = new LayoutParams(
            0, LayoutParams.WRAP_CONTENT, 1f);
        articleTextParams.leftMargin = dp(8);
        articleBox.addView(articleText, articleTextParams);

        articleTag = new TextView(context);
        articleTag.setText("专栏");
        articleTag.setTextColor(NativeTheme.navBlue(context));
        articleTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        articleTag.setTypeface(NativeTheme.titleTypeface());
        articleText.addView(articleTag);

        articleTitle = new TextView(context);
        articleTitle.setTextColor(NativeTheme.foreground(context));
        articleTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        articleTitle.setTypeface(NativeTheme.titleTypeface());
        articleTitle.setMaxLines(2);
        articleTitle.setEllipsize(TextUtils.TruncateAt.END);
        articleTitle.setLineSpacing(0, 0.94f);
        LinearLayout.LayoutParams articleTitleParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        articleTitleParams.topMargin = dp(2);
        articleText.addView(articleTitle, articleTitleParams);

        emptyLabel = new TextView(context);
        emptyLabel.setText("原动态已失效");
        emptyLabel.setTextColor(NativeTheme.secondary(context));
        emptyLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        emptyLabel.setVisibility(GONE);
        addView(emptyLabel, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    void bind(DynamicItem shared) {
        video = null;
        articleId = 0;
        articleTitleText = "";
        linkURL = "";
        linkTitleText = "";
        mediaRow.removeAllViews();
        Glide.with(this).clear(videoCover);
        videoCover.setImageDrawable(null);
        Glide.with(this).clear(articleCover);
        articleCover.setImageDrawable(null);

        if (shared == null) {
            header.setVisibility(GONE);
            text.setVisibility(GONE);
            media.setVisibility(GONE);
            videoBox.setVisibility(GONE);
            articleBox.setVisibility(GONE);
            emptyLabel.setVisibility(VISIBLE);
            return;
        }

        header.setVisibility(VISIBLE);
        author.setText(shared.author);
        if (shared.avatar.isEmpty()) {
            Glide.with(this).clear(avatar);
            avatar.setImageDrawable(null);
        } else {
            Glide.with(this).load(shared.avatar)
                .transform(new CircleCrop()).into(avatar);
        }

        if (shared.text.isEmpty()) {
            text.setVisibility(GONE);
        } else {
            text.setVisibility(VISIBLE);
            text.setText(shared.text);
        }

        buildMedia(shared.images);

        video = shared.video;
        if (shared.video != null) {
            VideoItem value = shared.video;
            videoBox.setVisibility(VISIBLE);
            if (!value.pic.isEmpty()) {
                Glide.with(this).load(value.pic).centerCrop().into(videoCover);
            }
            videoTitle.setText(value.title);
            videoTitle.setVisibility(value.title.isEmpty() ? GONE : VISIBLE);
            boolean hasDuration = !value.duration.isEmpty()
                && !"00:00".equals(value.duration);
            videoDuration.setVisibility(hasDuration ? VISIBLE : GONE);
            videoDuration.setText(hasDuration ? value.duration : "");
        } else {
            videoBox.setVisibility(GONE);
        }

        articleId = shared.articleId;
        articleTitleText = shared.articleTitle;
        linkURL = shared.linkURL;
        linkTitleText = shared.linkTitle;
        if ("article".equals(shared.kind) || shared.articleId > 0) {
            linkURL = "";
            articleBox.setVisibility(VISIBLE);
            articleTag.setText("专栏");
            articleTitle.setText(shared.articleTitle);
            if (!shared.articleCover.isEmpty()) {
                Glide.with(this).load(shared.articleCover)
                    .centerCrop().into(articleCover);
            }
        } else if (!shared.linkTitle.isEmpty()) {
            articleBox.setVisibility(VISIBLE);
            articleTag.setText(shared.linkLabel.isEmpty() ? "相关动态" : shared.linkLabel);
            articleTitle.setText(shared.linkTitle);
            if (!shared.linkCover.isEmpty()) {
                Glide.with(this).load(shared.linkCover)
                    .centerCrop().into(articleCover);
            }
        } else {
            articleBox.setVisibility(GONE);
        }

        boolean hasContent = !shared.text.isEmpty() || !shared.images.isEmpty()
            || shared.video != null || articleBox.getVisibility() == VISIBLE;
        emptyLabel.setVisibility(hasContent ? GONE : VISIBLE);
    }

    private void buildMedia(List<String> images) {
        mediaRow.removeAllViews();
        if (images == null || images.isEmpty()) {
            media.setVisibility(GONE);
            return;
        }
        media.setVisibility(VISIBLE);
        int count = Math.min(9, images.size());
        for (int i = 0; i < count; i += 1) {
            ImageView image = new ImageView(getContext());
            image.setScaleType(ImageView.ScaleType.CENTER_CROP);
            image.setClipToOutline(true);
            image.setBackground(NativeTheme.rounded(
                NativeTheme.tertiary(getContext()), dp(8)));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                dp(140), dp(140));
            if (i < count - 1) params.rightMargin = dp(8);
            mediaRow.addView(image, params);
            Glide.with(this).load(images.get(i)).centerCrop().into(image);
        }
    }

    private int dp(float value) {
        return NativeTheme.dp(getContext(), value);
    }
}
