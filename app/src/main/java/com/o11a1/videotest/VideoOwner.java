package com.o11a1.videotest;

import org.json.JSONObject;

final class VideoOwner {
    long mid = 0;
    String name = "";
    String face = "";
    String role = "";
    long follower = 0;

    static VideoOwner from(JSONObject json) {
        VideoOwner owner = new VideoOwner();
        if (json == null) return owner;
        owner.mid = json.optLong("mid", 0);
        owner.name = json.optString("name", "");
        owner.face = VideoItem.https(json.optString("face", ""));
        owner.role = json.optString("role", "");
        owner.follower = json.optLong("follower", 0);
        return owner;
    }
}
