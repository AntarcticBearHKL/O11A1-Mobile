package com.o11a1.videotest;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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

/** Flat, roomy dynamic timeline row with a comment-style top divider. */
final class DynamicPostRow extends FrameLayout {
    interface OnOpen {
        void open(DynamicItem item, View source);
    }

    interface OnVideo {
        void open(VideoItem item, View source);
    }

    interface OnProfile {
        void open(long mid);
    }

    interface OnArticle {
        void open(long cvid, String title);
    }

    interface OnLink {
        void open(String url, String title);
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
    private final LinearLayout articleCard;
    private final ImageView articleCover;
    private final TextView articleTitle;
    private final TextView articleTag;
    private final DynamicSharedCard sharedCard;
    private final TextView likeCount;
    private final TextView commentCount;
    private final View separator;
    private final OnOpen onOpen;
    private final OnVideo onVideo;
    private final OnProfile onProfile;
    private final OnArticle onArticle;
    private final OnLink onLink;
    private DynamicItem item;
    private long articleId;
    private String articleTitleText = "";
    private String linkURL = "";
    private String linkTitleText = "";

    DynamicPostRow(Context context, OnOpen onOpen, OnVideo onVideo,
                   OnProfile onProfile, OnArticle onArticle, OnLink onLink) {
        super(context);
        this.onOpen = onOpen;
        this.onVideo = onVideo;
        this.onProfile = onProfile;
        this.onArticle = onArticle;
        this.onLink = onLink;
        setBackgroundColor(Color.TRANSPARENT);
        setClipChildren(true);
        setClickable(true);

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(0, dp(10), 0, dp(10));
        addView(content, new LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));

        separator = new View(context);
        separator.setBackgroundColor(NativeTheme.commentSeparator(context));
        LayoutParams separatorParams = new LayoutParams(
            LayoutParams.MATCH_PARENT, Math.max(1, dp(0.5f)));
        separatorParams.gravity = Gravity.TOP;
        separatorParams.leftMargin = dp(10);
        separatorParams.rightMargin = dp(10);
        addView(separator, separatorParams);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(54));
        LinearLayout.LayoutParams headerParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        headerParams.leftMargin = dp(10);
        headerParams.rightMargin = dp(10);
        content.addView(header, headerParams);

        avatar = new ImageView(context);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setClipToOutline(true);
        avatar.setBackground(NativeTheme.rounded(
            NativeTheme.tertiary(context), dp(21)));
        avatar.setOnClickListener(v -> {
            if (item != null && item.mid > 0 && onProfile != null) {
                onProfile.open(item.mid);
            }
        });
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
        text.setLineSpacing(dp(3), 1.1f);
        text.setVisibility(GONE);
        LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        textParams.topMargin = dp(12);
        textParams.leftMargin = dp(10);
        textParams.rightMargin = dp(10);
        content.addView(text, textParams);

        // Full-bleed image rail with tall cards and horizontal fling.
        media = new HorizontalScrollView(context);
        media.setHorizontalScrollBarEnabled(false);
        media.setOverScrollMode(OVER_SCROLL_NEVER);
        media.setClipToPadding(false);
        media.setPadding(dp(10), 0, dp(10), 0);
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
        videoCard.setOrientation(LinearLayout.VERTICAL);
        videoCard.setBackground(null);
        videoCard.setClipToOutline(false);
        videoCard.setVisibility(GONE);
        LinearLayout.LayoutParams videoParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        videoParams.topMargin = dp(12);
        videoParams.leftMargin = dp(10);
        videoParams.rightMargin = dp(10);
        content.addView(videoCard, videoParams);

        FrameLayout coverHost = new FrameLayout(context) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int width = MeasureSpec.getSize(widthSpec);
                setMeasuredDimension(width, Math.max(1, Math.round(width * 9f / 16f)));
            }
        };
        coverHost.setClipToOutline(true);
        coverHost.setBackground(NativeTheme.rounded(
            NativeTheme.tertiary(context), NativeTheme.videoCornerRadius(context)));
        videoCard.addView(coverHost, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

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

        videoTitle = new TextView(context);
        videoTitle.setTextColor(NativeTheme.foreground(context));
        videoTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        videoTitle.setTypeface(NativeTheme.titleTypeface());
        videoTitle.setMaxLines(2);
        videoTitle.setEllipsize(TextUtils.TruncateAt.END);
        videoTitle.setLineSpacing(0, 1.05f);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        titleParams.topMargin = dp(8);
        titleParams.bottomMargin = dp(8);
        videoCard.addView(videoTitle, titleParams);

        articleCard = new LinearLayout(context);
        articleCard.setOrientation(LinearLayout.HORIZONTAL);
        articleCard.setGravity(Gravity.CENTER_VERTICAL);
        articleCard.setPadding(dp(8), dp(8), dp(8), dp(8));
        articleCard.setBackground(NativeTheme.rounded(
            NativeTheme.surface(context), NativeTheme.videoCornerRadius(context)));
        articleCard.setVisibility(GONE);
        LinearLayout.LayoutParams articleParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, dp(84));
        articleParams.topMargin = dp(12);
        articleParams.leftMargin = dp(10);
        articleParams.rightMargin = dp(10);
        content.addView(articleCard, articleParams);
        articleCard.setOnClickListener(v -> {
            if (!linkURL.isEmpty() && onLink != null) {
                onLink.open(linkURL, linkTitleText);
            } else if (articleId > 0 && onArticle != null) {
                onArticle.open(articleId, articleTitleText);
            }
        });

        articleCover = new ImageView(context);
        articleCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        articleCover.setBackground(NativeTheme.rounded(
            NativeTheme.tertiary(context), NativeTheme.videoCornerRadius(context)));
        articleCover.setClipToOutline(true);
        articleCard.addView(articleCover, new LinearLayout.LayoutParams(dp(116), dp(68)));

        LinearLayout articleText = new LinearLayout(context);
        articleText.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams articleTextParams = new LinearLayout.LayoutParams(
            0, LayoutParams.WRAP_CONTENT, 1f);
        articleTextParams.leftMargin = dp(10);
        articleCard.addView(articleText, articleTextParams);

        articleTag = new TextView(context);
        articleTag.setText("专栏");
        articleTag.setTextColor(NativeTheme.navBlue(context));
        articleTag.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        articleTag.setTypeface(NativeTheme.titleTypeface());
        articleText.addView(articleTag);

        articleTitle = new TextView(context);
        articleTitle.setTextColor(NativeTheme.foreground(context));
        articleTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        articleTitle.setTypeface(NativeTheme.titleTypeface());
        articleTitle.setMaxLines(2);
        articleTitle.setEllipsize(TextUtils.TruncateAt.END);
        articleTitle.setLineSpacing(0, 0.94f);
        LinearLayout.LayoutParams articleTitleParams = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        articleTitleParams.topMargin = dp(3);
        articleText.addView(articleTitle, articleTitleParams);

        sharedCard = new DynamicSharedCard(context,
            (video, source) -> {
                if (onVideo != null) onVideo.open(video, source);
            },
            (cvid, title) -> {
                if (onArticle != null) onArticle.open(cvid, title);
            },
            (url, title) -> {
                if (onLink != null) onLink.open(url, title);
            });
        sharedCard.setVisibility(GONE);
        LinearLayout.LayoutParams sharedParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        sharedParams.topMargin = dp(12);
        sharedParams.leftMargin = dp(10);
        sharedParams.rightMargin = dp(10);
        content.addView(sharedCard, sharedParams);

        LinearLayout footer = new LinearLayout(context);
        footer.setOrientation(LinearLayout.HORIZONTAL);
        footer.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT);
        footerParams.topMargin = dp(14);
        footerParams.leftMargin = dp(10);
        footerParams.rightMargin = dp(10);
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
            videoTitle.setVisibility(video.title.isEmpty() ? GONE : VISIBLE);
            boolean hasDuration = !video.duration.isEmpty()
                && !"00:00".equals(video.duration);
            videoDuration.setVisibility(hasDuration ? VISIBLE : GONE);
            videoDuration.setText(hasDuration ? video.duration : "");
        } else {
            videoCard.setVisibility(GONE);
            Glide.with(this).clear(videoCover);
            videoCover.setImageDrawable(null);
        }

        articleId = value.articleId;
        articleTitleText = value.articleTitle;
        linkURL = value.linkURL;
        linkTitleText = value.linkTitle;
        if ("article".equals(value.kind)) {
            linkURL = "";
            articleCard.setVisibility(VISIBLE);
            articleTag.setText("专栏");
            articleTitle.setText(value.articleTitle);
            if (!value.articleCover.isEmpty()) {
                Glide.with(this).load(value.articleCover)
                    .centerCrop().into(articleCover);
            } else {
                Glide.with(this).clear(articleCover);
                articleCover.setImageDrawable(null);
            }
        } else if (!value.linkTitle.isEmpty()) {
            articleCard.setVisibility(VISIBLE);
            articleTag.setText(value.linkLabel.isEmpty() ? "相关动态" : value.linkLabel);
            articleTitle.setText(value.linkTitle);
            if (!value.linkCover.isEmpty()) {
                Glide.with(this).load(value.linkCover)
                    .centerCrop().into(articleCover);
            } else {
                Glide.with(this).clear(articleCover);
                articleCover.setImageDrawable(null);
            }
        } else {
            articleCard.setVisibility(GONE);
            Glide.with(this).clear(articleCover);
            articleCover.setImageDrawable(null);
        }

        if (value.shared != null) {
            sharedCard.setVisibility(VISIBLE);
            sharedCard.bind(value.shared);
        } else if ("forward".equals(value.kind)) {
            sharedCard.setVisibility(VISIBLE);
            sharedCard.bind(null);
        } else {
            sharedCard.setVisibility(GONE);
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
        int singleWidth = screen - dp(20);
        int cardWidth = Math.max(dp(220), Math.min(dp(380), screen - dp(40)));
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
