package com.o11a1.videotest;

import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

final class DynamicPostAdapter extends RecyclerView.Adapter<DynamicPostAdapter.Holder> {
    static final class Holder extends RecyclerView.ViewHolder {
        final DynamicPostRow row;

        Holder(DynamicPostRow row) {
            super(row);
            this.row = row;
        }
    }

    private final List<DynamicItem> items = new ArrayList<>();
    private final DynamicPostRow.OnOpen onOpen;
    private final DynamicPostRow.OnProfile onProfile;
    private final DynamicPostRow.OnArticle onArticle;
    private final DynamicPostRow.OnLink onLink;

    DynamicPostAdapter(DynamicPostRow.OnOpen onOpen, DynamicPostRow.OnProfile onProfile,
                       DynamicPostRow.OnArticle onArticle, DynamicPostRow.OnLink onLink) {
        this.onOpen = onOpen;
        this.onProfile = onProfile;
        this.onArticle = onArticle;
        this.onLink = onLink;
    }

    List<DynamicItem> items() {
        return items;
    }

    int size() {
        return items.size();
    }

    void setItems(List<DynamicItem> next) {
        items.clear();
        if (next != null) items.addAll(next);
        notifyDataSetChanged();
    }

    void append(List<DynamicItem> next) {
        if (next == null || next.isEmpty()) return;
        int start = items.size();
        items.addAll(next);
        notifyItemRangeInserted(start, next.size());
    }

    @NonNull @Override public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        DynamicPostRow row = new DynamicPostRow(
            parent.getContext(), onOpen, onProfile, onArticle, onLink);
        row.setLayoutParams(new RecyclerView.LayoutParams(
            RecyclerView.LayoutParams.MATCH_PARENT,
            RecyclerView.LayoutParams.WRAP_CONTENT));
        return new Holder(row);
    }

    @Override public void onBindViewHolder(@NonNull Holder holder, int position) {
        holder.row.bind(items.get(position), position != 0);
    }

    @Override public int getItemCount() {
        return items.size();
    }
}
