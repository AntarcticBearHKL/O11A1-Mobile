package com.o11a1.videotest;

import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Bilibili public API client used by the native UI. */
final class BiliApi {
    private static final String TAG = "O11A1Api";
    private final CookieStore cookies;

    BiliApi(CookieStore cookies) {
        this.cookies = cookies;
    }

    void importCookieHeader(String header) {
        cookies.importHeader(header);
    }

    boolean loggedIn() {
        return cookies.loggedIn();
    }

    JSONObject popular(int page, int ps) {
        JSONObject out = new JSONObject();
        try {
            int pn = Math.max(1, page);
            String raw = cookies.request("https://api.bilibili.com/x/web-interface/popular?ps=" + ps + "&pn=" + pn, null, null);
            JSONObject json = new JSONObject(raw);
            JSONArray list = json.optJSONObject("data") == null ? null : json.getJSONObject("data").optJSONArray("list");
            JSONArray items = new JSONArray();
            if (list != null) {
                for (int i = 0; i < list.length(); i += 1) {
                    JSONObject item = list.optJSONObject(i);
                    if (item != null) items.put(video(item, false));
                }
            }
            out.put("ok", true);
            out.put("items", items);
            out.put("page", pn);
        } catch (Throwable error) {
            Log.w(TAG, "popular failed", error);
            out = error(error);
        }
        return out;
    }

    JSONObject recommend(int page, int ps, int fresh, int fetchRow) {
        JSONObject out = new JSONObject();
        try {
            int pn = Math.max(1, page);
            int size = ps <= 0 ? 20 : ps;
            int freshIndex = fresh <= 0 ? pn : fresh;
            int rowCursor = Math.max(1, fetchRow);
            String raw = cookies.request(
                "https://api.bilibili.com/x/web-interface/index/top/feed/rcmd?ps=" + size
                    + "&fresh_type=4&fresh_idx=" + freshIndex
                    + "&fresh_idx_1h=" + freshIndex
                    + "&fetch_row=" + rowCursor
                    + "&y_num=4&last_y_num=5&feed_version=V8"
                    + "&homepage_ver=1&brush=" + freshIndex
                    + "&web_location=1430650"
                    + "&screen=1920-1080&platform=web",
                null, null);
            JSONObject data = new JSONObject(raw).optJSONObject("data");
            JSONArray list = data == null ? null : data.optJSONArray("item");
            JSONArray items = new JSONArray();
            if (list != null) {
                for (int i = 0; i < list.length(); i += 1) {
                    JSONObject item = list.optJSONObject(i);
                    if (item == null) continue;
                    String gotoType = item.optString("goto", "av");
                    if (!gotoType.isEmpty() && !"av".equals(gotoType)) continue;
                    if (item.optString("bvid", "").isEmpty()) continue;
                    items.put(video(item, false));
                }
            }
            if (items.length() == 0) return popular(page, ps);
            out.put("ok", true);
            out.put("items", items);
            out.put("page", pn);
            out.put("fresh", freshIndex);
        } catch (Throwable error) {
            Log.w(TAG, "recommend failed", error);
            out = popular(page, ps);
        }
        return out;
    }

    JSONObject search(String keyword, int page) {
        JSONObject out = new JSONObject();
        try {
            String q = URLEncoder.encode(keyword == null ? "" : keyword, "UTF-8");
            int pn = Math.max(1, page);
            String raw = cookies.request("https://api.bilibili.com/x/web-interface/search/type?search_type=video&keyword=" + q + "&page=" + pn, null, null);
            JSONObject data = new JSONObject(raw).optJSONObject("data");
            JSONArray list = data == null ? null : data.optJSONArray("result");
            JSONArray items = new JSONArray();
            if (list != null) {
                for (int i = 0; i < list.length(); i += 1) {
                    JSONObject item = list.optJSONObject(i);
                    if (item == null) continue;
                    if (!"video".equals(item.optString("type", "video"))) continue;
                    items.put(video(item, true));
                }
            }
            out.put("ok", true);
            out.put("items", items);
            out.put("page", pn);
        } catch (Throwable error) {
            Log.w(TAG, "search failed", error);
            out = error(error);
        }
        return out;
    }

    JSONObject searchHot() {
        JSONObject out = new JSONObject();
        try {
            String raw = cookies.request(
                "https://api.bilibili.com/x/web-interface/search/square?limit=10", null, null);
            JSONObject data = new JSONObject(raw).optJSONObject("data");
            JSONObject trending = data == null ? null : data.optJSONObject("trending");
            JSONArray list = trending == null ? null : trending.optJSONArray("list");
            JSONArray items = new JSONArray();
            if (list != null) {
                for (int i = 0; i < list.length(); i += 1) {
                    JSONObject row = list.optJSONObject(i);
                    if (row == null) continue;
                    String keyword = row.optString("keyword", "");
                    if (keyword.isEmpty()) continue;
                    String show = row.optString("show_name", "");
                    items.put(new JSONObject()
                        .put("keyword", keyword)
                        .put("show", show.isEmpty() ? keyword : show));
                }
            }
            out.put("ok", true);
            out.put("items", items);
        } catch (Throwable error) {
            Log.w(TAG, "search hot failed", error);
            out = error(error);
        }
        return out;
    }

    JSONObject suggest(String term) {
        JSONObject out = new JSONObject();
        try {
            String q = URLEncoder.encode(term == null ? "" : term, "UTF-8");
            if (q.isEmpty()) {
                out.put("ok", true);
                out.put("items", new JSONArray());
                return out;
            }
            String raw = cookies.request(
                "https://s.search.bilibili.com/main/suggest?term=" + q
                    + "&main_ver=v1&highlight=",
                null, null);
            JSONObject result = new JSONObject(raw).optJSONObject("result");
            JSONArray tags = result == null ? null : result.optJSONArray("tag");
            JSONArray items = new JSONArray();
            if (tags != null) {
                for (int i = 0; i < tags.length() && items.length() < 10; i += 1) {
                    JSONObject tag = tags.optJSONObject(i);
                    if (tag == null) continue;
                    String value = tag.optString("value", "");
                    if (value.isEmpty()) value = tag.optString("term", "");
                    if (value.isEmpty()) value = tag.optString("name", "");
                    if (value.isEmpty()) continue;
                    items.put(new JSONObject()
                        .put("value", value)
                        .put("term", value)
                        .put("name", tag.optString("name", value)));
                }
            }
            out.put("ok", true);
            out.put("items", items);
        } catch (Throwable error) {
            Log.w(TAG, "suggest failed", error);
            out = error(error);
        }
        return out;
    }

    JSONObject play(String bvid, long cid) {
        return playWithQns(bvid, cid, qualityLadder(120), false);
    }

    JSONObject playLow(String bvid, long cid) {
        return playWithQns(bvid, cid, new int[]{16}, true);
    }

    JSONObject playQuality(String bvid, long cid, int qn) {
        if (qn <= 0) qn = 80;
        if (qn == 16) return playWithQns(bvid, cid, new int[]{16}, false);
        return playWithQns(bvid, cid, qualityLadder(qn), false);
    }

    static int[] qualityLadder(int qn) {
        int target = qn <= 0 ? 80 : qn;
        int[] all = {120, 116, 112, 80, 74, 64, 32, 16};
        int[] temp = new int[all.length];
        int count = 0;
        for (int value : all) {
            if (value <= target) temp[count++] = value;
        }
        if (count == 0) temp[count++] = 16;
        int[] out = new int[count];
        System.arraycopy(temp, 0, out, 0, count);
        return out;
    }

    JSONObject playQns(String bvid, long cid, int[] qns) {
        return playWithQns(bvid, cid, qns, false, true);
    }

    /** Skips DASH and asks for the legacy single-file MP4 stream. */
    JSONObject playProgressiveQuality(String bvid, long cid, int qn) {
        int target = qn <= 0 ? 64 : Math.min(qn, 80);
        return playWithQns(bvid, cid, qualityLadder(target), false, false);
    }

    long resolveCid(String bvid) {
        long cid = firstCid(bvid);
        return cid;
    }

    JSONObject playRemote(String bvid, long cid, int qn) {
        JSONObject out = new JSONObject();
        try {
            if (cid <= 0) {
                long pageCid = firstCid(bvid);
                if (pageCid > 0) cid = pageCid;
            }
            if (cid <= 0) throw new IllegalStateException("cid not found");
            int[] qns = qn <= 0 ? new int[]{80, 64, 32, 16} : BiliApi.qualityLadder(qn);
            JSONObject data = null;
            for (int candidate : qns) {
                for (String platform : new String[]{"html5", ""}) {
                    String url = "https://api.bilibili.com/x/player/playurl?bvid=" + bvid + "&cid=" + cid
                        + "&qn=" + candidate + "&fnval=1&fourk=1"
                        + (platform.isEmpty() ? "" : "&platform=" + platform);
                    JSONObject json = new JSONObject(cookies.request(url, null, null));
                    if (json.optInt("code", -1) != 0) continue;
                    JSONObject candidateData = json.optJSONObject("data");
                    if (candidateData != null && candidateData.optJSONArray("durl") != null
                        && candidateData.getJSONArray("durl").length() > 0) {
                        data = candidateData;
                        break;
                    }
                }
                if (data != null) break;
            }
            if (data == null) throw new IllegalStateException("playurl unavailable");
            JSONObject first = data.getJSONArray("durl").getJSONObject(0);
            String remote = first.optString("url", "");
            if (remote.isEmpty()) throw new IllegalStateException("empty stream url");
            int quality = data.optInt("quality", 16);
            out.put("ok", true);
            out.put("cid", cid);
            out.put("url", remote);
            if (first.optJSONArray("backup_url") != null && first.getJSONArray("backup_url").length() > 0) {
                out.put("backup", first.getJSONArray("backup_url").getString(0));
            }
            out.put("quality", quality);
            out.put("qualityLabel", qualityLabel(quality));
            out.put("available", availableQualities(data, quality));
            out.put("availableQn", availableQualityCodes(data, quality));
            out.put("format", data.optString("format", "mp4"));
        } catch (Throwable error) {
            out = error(error);
        }
        return out;
    }

    private static JSONArray availableQualityCodes(JSONObject data, int quality) {
        java.util.LinkedHashSet<Integer> codes = new java.util.LinkedHashSet<>();
        JSONArray accept = data == null ? null : data.optJSONArray("accept_quality");
        if (accept != null) {
            for (int i = 0; i < accept.length(); i += 1) {
                int qn = accept.optInt(i, 0);
                if (qn > 0) codes.add(qn);
            }
        }
        if (codes.isEmpty() && quality > 0) codes.add(quality);
        JSONArray out = new JSONArray();
        for (int qn : codes) out.put(qn);
        return out;
    }

    private static JSONArray availableQualities(JSONObject data, int quality) {
        java.util.LinkedHashSet<String> labels = new java.util.LinkedHashSet<>();
        JSONArray accept = data == null ? null : data.optJSONArray("accept_quality");
        if (accept != null) {
            for (int i = 0; i < accept.length(); i += 1) {
                int qn = accept.optInt(i, 0);
                if (qn <= 0) continue;
                String label = qualityLabel(qn);
                if (!label.isEmpty()) labels.add(label);
            }
        }
        if (labels.isEmpty()) labels.add(qualityLabel(quality));
        JSONArray out = new JSONArray();
        for (String label : labels) out.put(label);
        return out;
    }

    /**
     * DASH playurl. Bilibili stopped returning 1080P/4K in the legacy MP4
     * response; the high tracks only exist as separate video/audio m4s
     * streams. The player merges them.
     */
    private JSONObject playDash(String bvid, long cid, int ceiling) {
        try {
            String url = "https://api.bilibili.com/x/player/playurl?bvid=" + bvid
                + "&cid=" + cid + "&qn=120&fnval=4048&fnver=0&fourk=1&otype=json";
            JSONObject json = new JSONObject(cookies.request(url, null, null));
            int code = json.optInt("code", -1);
            Log.i(TAG, "dash playurl code=" + code + " msg=" + json.optString("message"));
            if (code != 0) return null;
            return dashOutput(json.optJSONObject("data"), cid, ceiling);
        } catch (Throwable error) {
            Log.w(TAG, "dash play failed", error);
            return null;
        }
    }

    JSONObject playPgcDash(long epId, long cid, int ceiling) {
        try {
            String url = "https://api.bilibili.com/pgc/player/web/playurl?ep_id=" + epId
                + "&qn=120&fnval=4048&fnver=0&fourk=1&otype=json";
            JSONObject json = new JSONObject(cookies.request(url, null, null));
            int code = json.optInt("code", -1);
            Log.i(TAG, "pgc dash playurl code=" + code + " msg=" + json.optString("message"));
            if (code != 0) return null;
            JSONObject data = json.optJSONObject("result");
            if (data == null) data = json.optJSONObject("data");
            JSONObject out = dashOutput(data, cid, ceiling);
            if (out != null) out.put("pgc", true);
            return out;
        } catch (Throwable error) {
            Log.w(TAG, "pgc dash play failed", error);
            return null;
        }
    }

    private static JSONObject dashOutput(JSONObject data, long cid, int ceiling) {
        try {
            JSONObject dash = data == null ? null : data.optJSONObject("dash");
            if (dash == null) return null;
            JSONArray videos = dash.optJSONArray("video");
            JSONArray audios = dash.optJSONArray("audio");
            if (videos == null || videos.length() == 0) return null;
            int limit = ceiling <= 0 ? 80 : ceiling;
            JSONObject video = pickDashVideo(videos, limit);
            if (video == null) return null;
            String remote = dashURL(video);
            if (remote.isEmpty()) return null;
            int quality = video.optInt("id", 0);
            if (quality <= 0) return null;

            JSONObject out = new JSONObject();
            out.put("ok", true);
            out.put("cid", cid);
            out.put("url", remote);
            out.put("remote", remote);
            String backup = dashBackup(video);
            if (!backup.isEmpty()) {
                out.put("backup", backup);
                out.put("backupRemote", backup);
            }
            JSONObject audio = pickDashAudio(audios);
            if (audio != null) {
                String audioURL = dashURL(audio);
                if (!audioURL.isEmpty()) {
                    out.put("audio", audioURL);
                    String audioBackup = dashBackup(audio);
                    if (!audioBackup.isEmpty()) out.put("audioBackup", audioBackup);
                }
            }
            out.put("quality", quality);
            out.put("qualityLabel", qualityLabel(quality));
            out.put("format", "dash");
            java.util.TreeSet<Integer> codes = new java.util.TreeSet<>(
                java.util.Collections.reverseOrder());
            for (int i = 0; i < videos.length(); i += 1) {
                JSONObject track = videos.optJSONObject(i);
                if (track == null) continue;
                int id = track.optInt("id", 0);
                int codecid = track.optInt("codecid", 0);
                if (id > 0 && (codecid == 7 || codecid == 12)) codes.add(id);
            }
            JSONArray qnRows = new JSONArray();
            JSONArray labelRows = new JSONArray();
            for (Integer value : codes) {
                qnRows.put(value);
                labelRows.put(qualityLabel(value));
            }
            if (qnRows.length() == 0) {
                qnRows.put(quality);
                labelRows.put(qualityLabel(quality));
            }
            out.put("availableQn", qnRows);
            out.put("available", labelRows);
            long durationMs = data.optLong("timelength", 0);
            if (durationMs <= 0) {
                durationMs = Math.round(dash.optDouble("duration", 0) * 1000.0);
            }
            if (durationMs > 0) out.put("durationMs", durationMs);
            return out;
        } catch (Throwable error) {
            Log.w(TAG, "dash parse failed", error);
            return null;
        }
    }

    private static JSONObject pickDashVideo(JSONArray videos, int ceiling) {
        JSONObject best = null;
        int bestQn = 0;
        int bestCodec = 0;
        for (int i = 0; i < videos.length(); i += 1) {
            JSONObject track = videos.optJSONObject(i);
            if (track == null) continue;
            int qn = track.optInt("id", 0);
            int codecid = track.optInt("codecid", 0);
            if (qn <= 0 || qn > ceiling) continue;
            if (codecid != 7 && codecid != 12) continue;
            int codecRank = codecid == 7 ? 3 : 2;
            if (qn > bestQn || (qn == bestQn && codecRank > bestCodec)) {
                best = track;
                bestQn = qn;
                bestCodec = codecRank;
            }
        }
        return best;
    }

    private static JSONObject pickDashAudio(JSONArray audios) {
        if (audios == null || audios.length() == 0) return null;
        int[] preferred = {30280, 30232, 30216};
        for (int id : preferred) {
            for (int i = 0; i < audios.length(); i += 1) {
                JSONObject track = audios.optJSONObject(i);
                if (track != null && track.optInt("id", 0) == id) return track;
            }
        }
        for (int i = 0; i < audios.length(); i += 1) {
            JSONObject track = audios.optJSONObject(i);
            if (track == null) continue;
            String codecs = track.optString("codecs", "").toLowerCase(Locale.ROOT);
            if (codecs.contains("mp4a")) return track;
        }
        return null;
    }

    private static String dashURL(JSONObject track) {
        String base = track.optString("baseUrl", "");
        if (base.isEmpty()) base = track.optString("base_url", "");
        return base;
    }

    private static String dashBackup(JSONObject track) {
        JSONArray backups = track.optJSONArray("backupUrl");
        if (backups == null) backups = track.optJSONArray("backup_url");
        if (backups != null && backups.length() > 0) return backups.optString(0, "");
        return "";
    }

    private JSONObject playWithQns(String bvid, long cid, int[] qns, boolean prefetchPreview) {
        return playWithQns(bvid, cid, qns, prefetchPreview, true);
    }

    private JSONObject playWithQns(String bvid, long cid, int[] qns,
                                   boolean prefetchPreview, boolean allowDash) {
        JSONObject out = new JSONObject();
        try {
            Log.i(TAG, "play request bvid=" + bvid + " cid=" + cid + " cookie=" + cookies.header().length());
            if (cid <= 0) {
                long pageCid = firstCid(bvid);
                if (pageCid > 0) cid = pageCid;
            }
            if (cid <= 0) throw new IllegalStateException("cid not found");
            // The legacy MP4 endpoint (fnval=1) is capped at 720P. DASH carries
            // 1080P/1080P+/4K as separate video and audio tracks.
            int ceiling = qns.length > 0 ? qns[0] : 80;
            if (allowDash) {
                JSONObject dash = playDash(bvid, cid, ceiling);
                if (dash != null && dash.optBoolean("ok", false)) return dash;
            }
            JSONObject data = null;
            int bestQuality = 0;
            boolean matched = false;
            for (int qn : qns) {
                // The default web endpoint returns higher qualities than the
                // html5 one; trying it first prevents a 720P html5 match from
                // short-circuiting a 1080P/4K request.
                for (String platform : new String[]{"", "html5"}) {
                    String url = "https://api.bilibili.com/x/player/playurl?bvid=" + bvid + "&cid=" + cid
                        + "&qn=" + qn + "&fnval=1&fourk=1"
                        + (platform.isEmpty() ? "" : "&platform=" + platform);
                    String raw = cookies.request(url, null, null);
                    JSONObject json = new JSONObject(raw);
                    int code = json.optInt("code", -1);
                    Log.i(TAG, "playurl qn=" + qn + " platform=" + (platform.isEmpty() ? "pc" : platform)
                        + " code=" + code + " msg=" + json.optString("message") + " len=" + raw.length());
                    if (code != 0) continue;
                    JSONObject candidate = json.optJSONObject("data");
                    if (candidate != null && candidate.optJSONArray("durl") != null
                        && candidate.getJSONArray("durl").length() > 0) {
                        int actual = candidate.optInt("quality", qn);
                        if (actual > bestQuality) {
                            data = candidate;
                            bestQuality = actual;
                        }
                        if (actual >= qn) {
                            matched = true;
                            break;
                        }
                        // Downgraded: keep the best durl seen and let the
                        // other platform variant try this quality too.
                    }
                }
                if (matched) break;
            }
            if (data == null) throw new IllegalStateException("playurl unavailable");
            JSONArray durl = data.getJSONArray("durl");
            JSONObject first = durl.getJSONObject(0);
            String remote = first.optString("url", "");
            String backup = "";
            if (first.optJSONArray("backup_url") != null && first.getJSONArray("backup_url").length() > 0) {
                backup = first.getJSONArray("backup_url").getString(0);
            }
            if (remote.isEmpty()) throw new IllegalStateException("empty stream url");
            int quality = data.optInt("quality", 16);
            out.put("ok", true);
            out.put("cid", cid);
            out.put("url", remote);
            out.put("remote", remote);
            if (!backup.isEmpty()) {
                out.put("backup", backup);
                out.put("backupRemote", backup);
            }
            out.put("quality", quality);
            out.put("qualityLabel", qualityLabel(quality));
            out.put("available", availableQualities(data, quality));
            out.put("availableQn", availableQualityCodes(data, quality));
            out.put("format", data.optString("format", "mp4"));
        } catch (Throwable error) {
            Log.w(TAG, "play failed", error);
            out = error(error);
        }
        return out;
    }

    private long firstCid(String bvid) {
        try {
            String raw = cookies.request("https://api.bilibili.com/x/player/pagelist?bvid=" + bvid, null, null);
            Log.i(TAG, "pagelist " + bvid + " len=" + raw.length() + " head=" + raw.substring(0, Math.min(120, raw.length())));
            JSONArray data = new JSONObject(raw).optJSONArray("data");
            if (data != null && data.length() > 0) return data.getJSONObject(0).optLong("cid", 0);
        } catch (Throwable error) {
            Log.w(TAG, "pagelist failed", error);
        }
        return 0;
    }

    JSONObject danmaku(long cid) {
        try {
            // The classic comment CDN is not behind the API risk-control gate and
            // does not need account cookies. The API endpoint stays as a fallback.
            String raw = cookies.request("https://comment.bilibili.com/" + cid + ".xml", null, null);
            Log.i(TAG, "danmaku cdn cid=" + cid + " len=" + raw.length()
                + " head=" + raw.substring(0, Math.min(90, raw.length())));
            JSONArray items = parseDanmakuXML(raw);
            if (items == null) {
                raw = cookies.request("https://api.bilibili.com/x/v1/dm/list.so?oid=" + cid, null, null);
                Log.i(TAG, "danmaku api cid=" + cid + " len=" + raw.length()
                    + " head=" + raw.substring(0, Math.min(90, raw.length())));
                items = parseDanmakuXML(raw);
            }
            if (items == null) return error(new IllegalStateException("danmaku unavailable"));
            JSONObject out = new JSONObject();
            out.put("ok", true);
            out.put("items", items);
            return out;
        } catch (Throwable error) {
            Log.w(TAG, "danmaku failed", error);
            return error(error);
        }
    }

    /**
     * Returns an empty array for a well-formed document with no comments, and
     * null for anything that is not danmaku XML (risk-control HTML, empty
     * error pages), so callers never mistake an error page for an empty video.
     */
    private static JSONArray parseDanmakuXML(String raw) throws Exception {
        if (raw == null) return null;
        if (!raw.contains("<chatserver>") && !raw.contains("<chatid>")
            && !raw.contains("<d p=\"")) {
            return null;
        }
        JSONArray items = new JSONArray();
        java.util.regex.Matcher matcher = java.util.regex.Pattern
            .compile("<d p=\"([^\"]+)\"[^>]*>(.*?)</d>", java.util.regex.Pattern.DOTALL)
            .matcher(raw);
        int count = 0;
        while (matcher.find() && count < 1600) {
            String[] parts = matcher.group(1).split(",");
            if (parts.length < 4) continue;
            JSONObject row = new JSONObject();
            try {
                row.put("t", Double.parseDouble(parts[0]));
                row.put("mode", Integer.parseInt(parts[1]));
                row.put("color", Integer.parseInt(parts[3]));
            } catch (Throwable ignored) { continue; }
            String text = android.text.Html.fromHtml(
                matcher.group(2), android.text.Html.FROM_HTML_MODE_LEGACY).toString();
            row.put("text", text);
            items.put(row);
            count += 1;
        }
        return items;
    }
    JSONObject comments(long aid, int page) {
        JSONObject out = new JSONObject();
        try {
            String raw = cookies.request("https://api.bilibili.com/x/v2/reply?type=1&oid=" + aid + "&pn=" + Math.max(1, page) + "&sort=2", null, null);
            JSONObject json = new JSONObject(raw);
            JSONObject data = json.optJSONObject("data");
            JSONArray replies = data == null ? null : data.optJSONArray("replies");
            JSONArray items = new JSONArray();
            if (replies != null) {
                for (int i = 0; i < replies.length(); i += 1) {
                    JSONObject reply = replies.optJSONObject(i);
                    if (reply == null) continue;
                    JSONObject member = reply.optJSONObject("member");
                    JSONObject content = reply.optJSONObject("content");
                    JSONObject row = new JSONObject();
                    row.put("user", member == null ? "用户" : member.optString("uname", "用户"));
                    row.put("avatar", member == null ? "" : https(member.optString("avatar", "")));
                    row.put("message", content == null ? "" : content.optString("message", ""));
                    row.put("like", reply.optInt("like", 0));
                    row.put("time", reply.optLong("ctime", 0));
                    items.put(row);
                }
            }
            out.put("ok", true);
            out.put("items", items);
            JSONObject pageInfo = data == null ? null : data.optJSONObject("page");
            out.put("count", pageInfo == null ? items.length() : pageInfo.optInt("count", items.length()));
        } catch (Throwable error) {
            Log.w(TAG, "comments failed", error);
            out = error(error);
        }
        return out;
    }

    JSONObject qrGenerate() {
        JSONObject out = new JSONObject();
        try {
            String raw = cookies.request(
                "https://passport.bilibili.com/x/passport-login/web/qrcode/generate",
                passportHeaders(), null);
            JSONObject json = new JSONObject(raw);
            if (json.optInt("code", -1) != 0) {
                out.put("ok", false);
                out.put("error", json.optString("message", "二维码生成失败"));
                return out;
            }
            JSONObject data = json.optJSONObject("data");
            out.put("ok", true);
            out.put("url", data == null ? "" : data.optString("url", ""));
            out.put("key", data == null ? "" : data.optString("qrcode_key", ""));
        } catch (Throwable error) {
            out = error(error);
        }
        return out;
    }

    JSONObject qrPoll(String key) {
        JSONObject out = new JSONObject();
        try {
            java.util.Map<String, String> headers = passportHeaders();
            String raw = cookies.request(
                "https://passport.bilibili.com/x/passport-login/web/qrcode/poll?qrcode_key=" + enc(key),
                headers, null);
            JSONObject json = new JSONObject(raw);
            JSONObject data = json.optJSONObject("data");
            int state = data == null ? -1 : data.optInt("code", -1);
            out.put("ok", json.optInt("code", -1) == 0);
            out.put("state", state);
            out.put("message", data == null ? json.optString("message", "") : data.optString("message", ""));
            String url = data == null ? "" : data.optString("url", "");
            out.put("url", url);
            if (state == 0) {
                java.util.Map<String, String> parsed = parseQuery(url);
                StringBuilder header = new StringBuilder();
                for (java.util.Map.Entry<String, String> entry : parsed.entrySet()) {
                    if (header.length() > 0) header.append("; ");
                    header.append(entry.getKey()).append('=').append(entry.getValue());
                }
                if (header.length() > 0) cookies.importHeader(header.toString());
                JSONObject session = session();
                session.put("ok", true);
                session.put("loggedIn", true);
                return session;
            }
        } catch (Throwable error) {
            out = error(error);
        }
        return out;
    }

    private static java.util.Map<String, String> parseQuery(String url) {
        java.util.Map<String, String> out = new java.util.HashMap<>();
        if (url == null || url.isEmpty()) return out;
        int index = url.indexOf('?');
        String query = index >= 0 ? url.substring(index + 1) : url;
        for (String part : query.split("&")) {
            String[] pair = part.split("=", 2);
            if (pair.length == 2) {
                try {
                    out.put(java.net.URLDecoder.decode(pair[0], "UTF-8"),
                        java.net.URLDecoder.decode(pair[1], "UTF-8"));
                } catch (Throwable ignored) {}
            }
        }
        return out;
    }

    JSONObject session() {
        JSONObject out = new JSONObject();
        try {
            String raw = cookies.request("https://api.bilibili.com/x/web-interface/nav", null, null);
            JSONObject data = new JSONObject(raw).optJSONObject("data");
            boolean login = data != null && data.optBoolean("isLogin", false);
            out.put("ok", true);
            out.put("loggedIn", login || cookies.loggedIn());
            out.put("name", data == null ? "" : data.optString("uname", ""));
            out.put("mid", data == null ? 0 : data.optLong("mid", 0));
        } catch (Throwable error) {
            try {
                out = new JSONObject();
                out.put("ok", true);
                out.put("loggedIn", cookies.loggedIn());
                out.put("name", "");
            } catch (Throwable ignored) {}
        }
        return out;
    }

    JSONObject loginCaptcha() {
        JSONObject out = new JSONObject();
        try {
            String raw = cookies.request(
                "https://passport.bilibili.com/x/passport-login/captcha?source=main_web",
                null, null);
            JSONObject json = new JSONObject(raw);
            if (json.optInt("code", -1) != 0) {
                out.put("ok", false);
                out.put("error", json.optString("message", "验证码初始化失败"));
                return out;
            }
            JSONObject data = json.optJSONObject("data");
            JSONObject gee = data == null ? null : data.optJSONObject("geetest");
            if (data == null || gee == null) {
                out.put("ok", false);
                out.put("error", "验证码参数为空");
                return out;
            }
            out.put("ok", true);
            out.put("type", data.optString("type", "geetest"));
            out.put("token", data.optString("token", ""));
            out.put("gt", gee.optString("gt", ""));
            out.put("challenge", gee.optString("challenge", ""));
        } catch (Throwable error) {
            out = error(error);
        }
        return out;
    }

    JSONObject smsSend(String tel, String cid, String token, String challenge,
                       String validate, String seccode) {
        JSONObject out = new JSONObject();
        try {
            String body = "cid=" + enc(cid)
                + "&tel=" + enc(tel)
                + "&source=main_web"
                + "&token=" + enc(token)
                + "&challenge=" + enc(challenge)
                + "&validate=" + enc(validate)
                + "&seccode=" + enc(seccode);
            String raw = cookies.request(
                "https://passport.bilibili.com/x/passport-login/web/sms/send",
                passportHeaders(), "POST", body);
            JSONObject json = new JSONObject(raw);
            int code = json.optInt("code", -1);
            out.put("ok", code == 0);
            out.put("code", code);
            out.put("message", json.optString("message", ""));
            JSONObject data = json.optJSONObject("data");
            out.put("captchaKey", data == null ? "" : data.optString("captcha_key", ""));
        } catch (Throwable error) {
            out = error(error);
        }
        return out;
    }

    JSONObject smsLogin(String tel, String cid, String code, String captchaKey) {
        JSONObject out = new JSONObject();
        try {
            String body = "cid=" + enc(cid)
                + "&tel=" + enc(tel)
                + "&code=" + enc(code)
                + "&source=main_web"
                + "&captcha_key=" + enc(captchaKey);
            String raw = cookies.request(
                "https://passport.bilibili.com/x/passport-login/web/login/sms",
                passportHeaders(), "POST", body);
            JSONObject json = new JSONObject(raw);
            int result = json.optInt("code", -1);
            if (result != 0) {
                out.put("ok", false);
                out.put("code", result);
                out.put("error", json.optString("message", "短信登录失败"));
                return out;
            }
            JSONObject session = session();
            session.put("ok", true);
            session.put("loggedIn", true);
            return session;
        } catch (Throwable error) {
            out = error(error);
        }
        return out;
    }

    private static java.util.Map<String, String> passportHeaders() {
        java.util.Map<String, String> headers = new java.util.HashMap<>();
        headers.put("Referer", "https://passport.bilibili.com/login");
        headers.put("Origin", "https://passport.bilibili.com");
        return headers;
    }

    private static String enc(String value) {
        try {
            return URLEncoder.encode(value == null ? "" : value, "UTF-8");
        } catch (Throwable ignored) {
            return "";
        }
    }

    /** Official share text: 【title-哔哩哔哩】 https://b23.tv/... */
    String shareContent(long aid, String title) {
        if (aid <= 0) return "";
        try {
            cookies.ensureBuvid();
            String buvid = cookies.get("buvid3");
            if (buvid == null || buvid.isEmpty()) buvid = "o11a1";
            String body = "platform=unix&share_channel=COPY"
                + "&share_id=" + enc("main.ugc-video-detail.0.0.pv")
                + "&share_mode=4&oid=" + aid
                + "&buvid=" + enc(buvid)
                + "&build=7710300"
                + "&share_title=" + enc(title == null ? "" : title)
                + "&ts=" + (System.currentTimeMillis() / 1000L);
            String raw = cookies.request(
                "https://api.bilibili.com/x/share/click", null, "POST", body);
            JSONObject json = new JSONObject(raw);
            JSONObject data = json.optJSONObject("data");
            String content = data == null ? "" : data.optString("content", "");
            return content == null ? "" : content.trim();
        } catch (Throwable error) {
            Log.w(TAG, "share content failed", error);
            return "";
        }
    }

    void logout() {
        cookies.clear();
    }

    private JSONObject video(JSONObject item, boolean search) {
        JSONObject out = new JSONObject();
        String title = item.optString("title", "视频");
        title = strip(title);
        String pic = https(item.optString("pic", item.optString("pic_url", "")));
        String owner;
        JSONObject ownerObj = item.optJSONObject("owner");
        if (ownerObj != null) owner = ownerObj.optString("name", "UP 主");
        else owner = item.optString("author", "UP 主");
        owner = strip(owner);
        String duration;
        if (search) duration = item.optString("duration", "00:00");
        else duration = duration(item.optInt("duration", 0));
        long play = 0;
        long like = 0;
        long coin = 0;
        long favorite = 0;
        if (search) {
            String playRaw = item.optString("play", "0");
            try { play = Long.parseLong(playRaw); } catch (Throwable ignored) {}
        } else {
            JSONObject stat = item.optJSONObject("stat");
            if (stat != null) {
                play = stat.optLong("view", 0);
                like = stat.optLong("like", 0);
                coin = stat.optLong("coin", 0);
                favorite = stat.optLong("favorite", 0);
            }
        }
        try {
            out.put("bvid", item.optString("bvid", ""));
            out.put("aid", item.optLong("aid", item.optLong("id", 0)));
            out.put("cid", item.optLong("cid", 0));
            out.put("title", title);
            out.put("pic", pic);
            out.put("owner", owner);
            if (ownerObj != null) {
                out.put("mid", ownerObj.optLong("mid", 0));
                out.put("ownerFace", https(ownerObj.optString("face", "")));
            } else {
                out.put("mid", item.optLong("mid", 0));
                out.put("ownerFace", https(item.optString("upic", "")));
            }
            out.put("duration", duration);
            out.put("play", play);
            out.put("playText", count(play));
            out.put("like", like);
            out.put("coin", coin);
            out.put("favorite", favorite);
            out.put("pubdate", item.optLong("pubdate", item.optLong("ctime", 0)));
            out.put("desc", strip(item.optString("desc", item.optString("description", ""))));
            out.put("meta", owner + " · " + count(play) + " 播放");
        } catch (Throwable ignored) {}
        return out;
    }

    private static String duration(int seconds) {
        int s = Math.max(0, seconds);
        int h = s / 3600;
        int m = (s % 3600) / 60;
        int r = s % 60;
        if (h > 0) return String.format(Locale.CHINA, "%d:%02d:%02d", h, m, r);
        return String.format(Locale.CHINA, "%02d:%02d", m, r);
    }

    private static String count(long n) {
        if (n >= 100000000L) return String.format(Locale.CHINA, "%.1f 亿", n / 100000000.0);
        if (n >= 10000L) return String.format(Locale.CHINA, "%.1f 万", n / 10000.0);
        return String.valueOf(n);
    }

    private static String qualityLabel(int q) {
        switch (q) {
            case 120: return "4K";
            case 116: return "1080P60";
            case 112: return "1080P+";
            case 80: return "1080P";
            case 74: return "720P60";
            case 64: return "720P";
            case 32: return "480P";
            case 16: return "360P";
            default: return q + "P";
        }
    }

    private static String https(String url) {
        if (url == null) return "";
        if (url.startsWith("//")) return "https:" + url;
        if (url.startsWith("http://")) return "https://" + url.substring(7);
        return url;
    }

    private static String strip(String html) {
        if (html == null) return "";
        String text = html.replaceAll("<[^>]+>", "");
        return text.replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
            .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ");
    }

    private static JSONObject error(Throwable error) {
        JSONObject out = new JSONObject();
        try {
            out.put("ok", false);
            out.put("error", error == null ? "unknown" : (error.getMessage() == null ? error.getClass().getSimpleName() : error.getMessage()));
        } catch (Throwable ignored) {}
        return out;
    }
}
