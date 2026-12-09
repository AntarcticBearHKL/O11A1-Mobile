package com.o11a1.videotest;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import java.util.ArrayList;
import java.util.List;

/* JADX INFO: loaded from: classes3.dex */
final class VideoRowAdapter extends RecyclerView.Adapter<VideoRowAdapter.Holder> {
    private final Context context;
    private final List<VideoItem> items = new ArrayList();
    private final OnClick onClick;

    interface OnClick {
        void onClick(VideoItem videoItem, View view);
    }

    VideoRowAdapter(Context context, OnClick onClick) {
        this.context = context;
        this.onClick = onClick;
    }

    void setItems(List<VideoItem> values) {
        this.items.clear();
        if (values != null) {
            this.items.addAll(values);
        }
        notifyDataSetChanged();
    }

    void append(List<VideoItem> values) {
        if (values == null || values.isEmpty()) {
            return;
        }
        int start = this.items.size();
        this.items.addAll(values);
        notifyItemRangeInserted(start, values.size());
    }

    @Override // androidx.recyclerview.widget.RecyclerView.Adapter
    public Holder onCreateViewHolder(ViewGroup parent, int viewType) {
        return new Holder(new RowView(this.context));
    }

    @Override // androidx.recyclerview.widget.RecyclerView.Adapter
    public void onBindViewHolder(final Holder holder, int position) {
        final VideoItem item = this.items.get(position);
        holder.row.setItem(item);
        holder.row.setOnClickListener(new View.OnClickListener() {
        final VideoRowAdapter f$0 = VideoRowAdapter.this; // from class: com.o11a1.videotest.VideoRowAdapter$$ExternalSyntheticLambda0
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                this.f$0.lambda$onBindViewHolder$0(item, holder, view);
            }
        });
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$onBindViewHolder$0(VideoItem item, Holder holder, View v) {
        if (this.onClick != null) {
            this.onClick.onClick(item, holder.row.cover);
        }
    }

    @Override // androidx.recyclerview.widget.RecyclerView.Adapter
    public int getItemCount() {
        return this.items.size();
    }

    static final class Holder extends RecyclerView.ViewHolder {
        final RowView row;

        Holder(RowView row) {
            super(row);
            this.row = row;
        }
    }

    static final class RowView extends LinearLayout {
        final ImageView cover;
        private final TextView duration;
        private final TextView meta;
        private final TextView title;

        RowView(Context context) {
            super(context);
            this.cover = new ImageView(getContext());
            this.title = new TextView(getContext());
            this.meta = new TextView(getContext());
            this.duration = new TextView(getContext());
            setOrientation(0);
            setGravity(16);
            setPadding(NativeTheme.dp(context, 16.0f), NativeTheme.dp(context, 8.0f), NativeTheme.dp(context, 16.0f), NativeTheme.dp(context, 8.0f));
            setBackgroundColor(0);
            FrameLayout thumb = new FrameLayout(context);
            thumb.setBackground(NativeTheme.rounded(NativeTheme.mediaPlaceholder(context), NativeTheme.videoCornerRadius(context)));
            thumb.setClipToOutline(true);
            this.cover.setBackgroundColor(-15461356);
            this.cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            thumb.addView(this.cover, new FrameLayout.LayoutParams(-1, -1));
            this.duration.setTextColor(-1);
            this.duration.setTextSize(2, 11.0f);
            this.duration.setTypeface(NativeTheme.numberTypeface());
            this.duration.setGravity(17);
            this.duration.setBackground(NativeTheme.rounded(-1728053248, NativeTheme.dp(context, 4.0f)));
            FrameLayout.LayoutParams dp = new FrameLayout.LayoutParams(-2, NativeTheme.dp(context, 17.0f));
            dp.gravity = 8388693;
            dp.rightMargin = NativeTheme.dp(context, 4.0f);
            dp.bottomMargin = NativeTheme.dp(context, 4.0f);
            thumb.addView(this.duration, dp);
            ViewGroup.LayoutParams thumbParams = new LinearLayout.LayoutParams(NativeTheme.dp(context, 146.0f), NativeTheme.dp(context, 86.0f));
            addView(thumb, thumbParams);
            LinearLayout texts = new LinearLayout(context);
            texts.setOrientation(1);
            LinearLayout.LayoutParams textParams = new LinearLayout.LayoutParams(0, -1, 1.0f);
            textParams.leftMargin = NativeTheme.dp(context, 12.0f);
            addView(texts, textParams);
            this.title.setTextColor(NativeTheme.foreground(context));
            this.title.setTextSize(2, 14.0f);
            this.title.setTypeface(NativeTheme.bodyTypeface());
            this.title.setMaxLines(2);
            this.title.setEllipsize(TextUtils.TruncateAt.END);
            NativeTheme.applyIosLineHeight(this.title, 17.0f);
            texts.addView(this.title, new LinearLayout.LayoutParams(-1, -2));
            this.meta.setTextColor(NativeTheme.secondary(context));
            this.meta.setTextSize(2, 11.0f);
            this.meta.setTypeface(NativeTheme.bodyTypeface());
            LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(-1, -2);
            metaParams.topMargin = NativeTheme.dp(context, 8.0f);
            texts.addView(this.meta, metaParams);
            setMinimumHeight(NativeTheme.dp(context, 102.0f));
        }

        void setItem(VideoItem item) {
            this.title.setText(item.title);
            this.meta.setText(item.owner + " · " + item.playText + " 播放");
            this.duration.setText(item.duration);
            Glide.with(this).load(item.pic).centerCrop().into(this.cover);
        }
    }
}
