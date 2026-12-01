package com.o11a1.videotest;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** One followed-creator post from the dynamic timeline. */
final class DynamicItem {
    String id = "";
    String commentId = "";
    int commentType = 17;
    String kind = "";
    String author = "用户";
    String avatar = "";
    long mid = 0;
    long time = 0;
    String text = "";
    final List<String> images = new ArrayList<>();
    int likes = 0;
    int comments = 0;
    VideoItem video;

    static DynamicItem from(JSONObject json) {
        DynamicItem item = new DynamicItem();
        if (json == null) return item;
        item.id = json.optString("id", "");
        item.commentId = json.optString("commentId", item.id);
        if (item.commentId.isEmpty()) item.commentId = item.id;
        item.commentType = json.optInt("commentType", 17);
        if (item.commentType <= 0) item.commentType = 17;
        item.kind = json.optString("kind", "");
        item.author = json.optString("author", "用户");
        item.avatar = VideoItem.https(json.optString("avatar", ""));
        item.mid = json.optLong("mid", 0);
        item.time = json.optLong("time", 0);
        item.text = json.optString("text", "");
        item.likes = json.optInt("likes", 0);
        item.comments = json.optInt("comments", 0);
        JSONArray images = json.optJSONArray("images");
        if (images != null) {
            for (int i = 0; i < images.length(); i += 1) {
                String url = VideoItem.https(images.optString(i, ""));
                if (!url.isEmpty()) item.images.add(url);
            }
        }
        JSONObject video = json.optJSONObject("video");
        if (video != null) item.video = VideoItem.from(video);
        if (item.author.isEmpty()) item.author = "用户";
        return item;
    }
}
