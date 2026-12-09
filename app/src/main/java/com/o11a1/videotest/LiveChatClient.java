package com.o11a1.videotest;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.media3.exoplayer.dash.DashMediaSource;
import com.google.common.net.HttpHeaders;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.zip.Inflater;
import kotlin.UShort;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;
import org.json.JSONArray;
import org.json.JSONObject;

/* JADX INFO: loaded from: classes3.dex */
final class LiveChatClient {
    private static final String TAG = "O11A1LiveChat";
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36";
    private OkHttpClient client;
    private Listener listener;
    private WebSocket socket;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable heartbeat = new Runnable() {
        final LiveChatClient f$0 = LiveChatClient.this; // from class: com.o11a1.videotest.LiveChatClient.1
        @Override // java.lang.Runnable
        public void run() {
            if (LiveChatClient.this.closed) {
                return;
            }
            WebSocket current = LiveChatClient.this.socket;
            if (current != null) {
                current.send(ByteString.of(LiveChatClient.this.packet(2, new byte[0])));
            }
            LiveChatClient.this.main.postDelayed(this, DashMediaSource.DEFAULT_FALLBACK_TARGET_LIVE_OFFSET_MS);
        }
    };
    private boolean closed = false;
    private int attempts = 0;
    private long roomId = 0;
    private String token = "";
    private String host = "";
    private int port = 443;

    interface Listener {
        void onClosed();

        void onMessage(String str, String str2);
    }

    LiveChatClient() {
    }

    void connect(long roomId, String token, String host, int port, Listener listener) {
        this.roomId = roomId;
        this.token = token == null ? "" : token;
        this.host = host != null ? host : "";
        this.port = port <= 0 ? 443 : port;
        this.listener = listener;
        this.closed = false;
        this.attempts++;
        open();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void open() {
        if (this.closed || this.host.isEmpty()) {
            return;
        }
        if (this.client == null) {
            this.client = new OkHttpClient.Builder().connectTimeout(12L, TimeUnit.SECONDS).readTimeout(0L, TimeUnit.MILLISECONDS).build();
        }
        String url = "wss://" + this.host + ":" + this.port + "/sub";
        Request request = new Request.Builder().url(url).header(HttpHeaders.USER_AGENT, USER_AGENT).header(HttpHeaders.ORIGIN, "https://live.bilibili.com").header(HttpHeaders.REFERER, "https://live.bilibili.com/" + this.roomId).build();
        this.socket = this.client.newWebSocket(request, new AnonymousClass2());
    }

    /* JADX INFO: renamed from: com.o11a1.videotest.LiveChatClient$2, reason: invalid class name */
    class AnonymousClass2 extends WebSocketListener {
        AnonymousClass2() {
        }

        @Override // okhttp3.WebSocketListener
        public void onOpen(WebSocket webSocket, Response response) {
            Log.i(LiveChatClient.TAG, "connected " + LiveChatClient.this.host + ":" + LiveChatClient.this.port + " room=" + LiveChatClient.this.roomId);
            LiveChatClient.this.attempts = 0;
            LiveChatClient.this.sendAuth(webSocket);
            LiveChatClient.this.main.removeCallbacks(LiveChatClient.this.heartbeat);
            LiveChatClient.this.main.postDelayed(LiveChatClient.this.heartbeat, DashMediaSource.DEFAULT_FALLBACK_TARGET_LIVE_OFFSET_MS);
        }

        @Override // okhttp3.WebSocketListener
        public void onMessage(WebSocket webSocket, ByteString bytes) {
            LiveChatClient.this.parsePackets(bytes.toByteArray());
        }

        @Override // okhttp3.WebSocketListener
        public void onMessage(WebSocket webSocket, String text) {
            LiveChatClient.this.handleJson(text.getBytes(StandardCharsets.UTF_8));
        }

        @Override // okhttp3.WebSocketListener
        public void onFailure(WebSocket webSocket, Throwable t, Response response) {
            Log.w(LiveChatClient.TAG, "live chat failed: " + t.getMessage());
            LiveChatClient.this.main.removeCallbacks(LiveChatClient.this.heartbeat);
            LiveChatClient.this.attempts++;
            if (!LiveChatClient.this.closed && LiveChatClient.this.attempts < 4) {
                Handler handler = LiveChatClient.this.main;
                final LiveChatClient liveChatClient = LiveChatClient.this;
                handler.postDelayed(new Runnable() {
        final AnonymousClass2 f$0 = AnonymousClass2.this; // from class: com.o11a1.videotest.LiveChatClient$2$$ExternalSyntheticLambda0
                    @Override // java.lang.Runnable
                    public final void run() {
                        liveChatClient.open();
                    }
                }, 2500L);
            }
        }

        @Override // okhttp3.WebSocketListener
        public void onClosed(WebSocket webSocket, int code, String reason) {
            LiveChatClient.this.main.removeCallbacks(LiveChatClient.this.heartbeat);
            if (LiveChatClient.this.closed || LiveChatClient.this.listener == null) {
                return;
            }
            LiveChatClient.this.listener.onClosed();
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void sendAuth(WebSocket webSocket) {
        try {
            JSONObject auth = new JSONObject();
            auth.put("uid", 0);
            auth.put("roomid", this.roomId);
            auth.put("protover", 2);
            auth.put("platform", "web");
            auth.put("type", 2);
            auth.put("key", this.token);
            webSocket.send(ByteString.of(packet(7, auth.toString().getBytes(StandardCharsets.UTF_8))));
        } catch (Throwable error) {
            Log.w(TAG, "auth failed", error);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public byte[] packet(int operation, byte[] body) {
        ByteBuffer buffer = ByteBuffer.allocate(body.length + 16).order(ByteOrder.BIG_ENDIAN);
        buffer.putInt(body.length + 16);
        buffer.putShort((short) 16);
        buffer.putShort((short) 1);
        buffer.putInt(operation);
        buffer.putInt(1);
        buffer.put(body);
        return buffer.array();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void parsePackets(byte[] data) {
        int offset = 0;
        while (offset + 16 <= data.length) {
            ByteBuffer header = ByteBuffer.wrap(data, offset, 16).order(ByteOrder.BIG_ENDIAN);
            int total = header.getInt();
            int headerLength = header.getShort() & UShort.MAX_VALUE;
            int version = 65535 & header.getShort();
            int operation = header.getInt();
            if (total < headerLength || headerLength < 16 || offset + total > data.length) {
                return;
            }
            int bodyStart = offset + headerLength;
            byte[] body = new byte[total - headerLength];
            System.arraycopy(data, bodyStart, body, 0, body.length);
            if (operation == 5) {
                if (version == 2) {
                    byte[] inflated = inflate(body);
                    if (inflated != null) {
                        parsePackets(inflated);
                    }
                } else if (version == 0 || version == 1) {
                    handleJson(body);
                }
            }
            offset += total;
        }
    }

    private byte[] inflate(byte[] data) {
        int count;
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(data);
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            while (!inflater.finished() && (count = inflater.inflate(buffer)) > 0) {
                output.write(buffer, 0, count);
            }
            byte[] byteArray = output.toByteArray();
            inflater.end();
            return byteArray;
        } catch (Throwable error) {
            try {
                Log.w(TAG, "inflate failed", error);
                return null;
            } finally {
                inflater.end();
            }
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void handleJson(byte[] body) {
        JSONArray info;
        try {
            JSONObject json = new JSONObject(new String(body, StandardCharsets.UTF_8));
            String cmd = json.optString("cmd", "");
            if (cmd.startsWith("DANMU_MSG") && (info = json.optJSONArray("info")) != null) {
                final String text = info.optString(1, "");
                if (text.isEmpty()) {
                    return;
                }
                JSONArray userInfo = info.optJSONArray(2);
                String user = userInfo == null ? "" : userInfo.optString(1, "");
                if (user.isEmpty()) {
                    JSONObject data = json.optJSONObject("data");
                    user = data != null ? data.optString("uname", "") : "";
                }
                final String name = user.isEmpty() ? "观众" : user;
                final Listener target = this.listener;
                if (target == null) {
                    return;
                }
                this.main.post(new Runnable() {
        final LiveChatClient f$0 = LiveChatClient.this; // from class: com.o11a1.videotest.LiveChatClient$$ExternalSyntheticLambda0
                    @Override // java.lang.Runnable
                    public final void run() {
                        this.f$0.lambda$handleJson$0(target, name, text);
                    }
                });
            }
        } catch (Throwable th) {
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public /* synthetic */ void lambda$handleJson$0(Listener target, String name, String message) {
        if (!this.closed) {
            target.onMessage(name, message);
        }
    }

    void close() {
        this.closed = true;
        this.main.removeCallbacks(this.heartbeat);
        WebSocket current = this.socket;
        this.socket = null;
        if (current != null) {
            try {
                current.close(1000, null);
            } catch (Throwable th) {
            }
        }
        OkHttpClient http = this.client;
        this.client = null;
        if (http != null) {
            http.dispatcher().executorService().shutdown();
        }
        this.listener = null;
    }
}
