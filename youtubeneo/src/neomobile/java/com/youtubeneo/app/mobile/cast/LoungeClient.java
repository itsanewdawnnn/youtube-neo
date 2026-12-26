package com.youtubeneo.app.mobile.cast;

import com.youtubeneo.sharedutils.mylogger.Log;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.Charset;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import okhttp3.Call;
import okhttp3.FormBody;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Sender-side connection to one TV through the YouTube lounge: bind a REMOTE_CONTROL session, stream
 * events, post commands. Message content comes from {@link LoungeProtocol}; this class only does the
 * HTTP and threading. Callbacks arrive on worker threads.
 *
 * <p>Independent of MediaServiceCore's receiver-side {@code LoungeService} singleton, so a phone that is
 * itself a "Link with TV code" target is not affected.
 */
final class LoungeClient implements CastClient {
    private static final String TAG = "CastLounge";
    private static final int MAX_STREAM_FAILURES = 4;

    interface Listener {
        /** Session bound; commands can be sent. */
        void onBound();

        void onEvent(LoungeProtocol.Event event);

        /** The session is gone for good (after reconnect attempts). {@code expired} = token/session rejected. */
        void onClosed(boolean expired);
    }

    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build();
    // The event stream is a long poll; the TV side sends a noop about every 30 s.
    private static final OkHttpClient STREAM_HTTP = HTTP.newBuilder().readTimeout(70, TimeUnit.SECONDS).build();

    private final String mDeviceId;
    private final String mDeviceName;
    private final Random mRandom = new Random();
    private final ExecutorService mSender = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "CastSend");
        t.setDaemon(true);
        return t;
    });
    private volatile LoungeProtocol.Screen mScreen;
    private volatile Listener mListener;
    private volatile boolean mClosed;
    private volatile String mSid;
    private volatile String mGSessionId;
    private volatile int mLastEventId;
    private volatile Call mStreamCall;
    private final AtomicLong mRid = new AtomicLong(1);
    private int mOfs;

    LoungeClient(String deviceId, String deviceName) {
        mDeviceId = deviceId;
        mDeviceName = deviceName;
    }

    // ---- One-shot calls (blocking; call off the main thread) ----

    /** Resolves a pairing code (typed by the user, or registered by the TV after a DIAL launch). */
    static LoungeProtocol.Screen getScreen(String pairingCode) throws IOException {
        // Sent exactly as given: the code we hand a TV over DIAL is a UUID and the TV registers it hyphens and all.
        FormBody body = new FormBody.Builder().add("pairing_code", pairingCode).build();
        String text = post(LoungeProtocol.GET_SCREEN_URL, body);
        return LoungeProtocol.parseScreen(text);
    }

    /** A fresh lounge token for a screen we already know, or null. */
    static String refreshToken(String screenId) throws IOException {
        FormBody body = new FormBody.Builder().add("screen_ids", screenId).build();
        return LoungeProtocol.parseToken(post(LoungeProtocol.TOKEN_URL, body));
    }

    private static String post(String url, FormBody body) throws IOException {
        Request request = new Request.Builder().url(url).post(body).build();
        try (Response response = HTTP.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                Log.d(TAG, "%s -> HTTP %s", url, response.code());
                return null;
            }
            return response.body() != null ? response.body().string() : null;
        }
    }

    // ---- Session ----

    /** Binds a session and starts streaming events. Returns immediately; results come through the listener. */
    @Override
    public void connect(LoungeProtocol.Screen screen, Listener listener) {
        if (mClosed) {
            return;
        }
        mScreen = screen;
        mListener = listener;
        mClosed = false;
        Thread thread = new Thread(this::run, "CastStream");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void close() {
        mClosed = true;
        Call call = mStreamCall;
        if (call != null) {
            call.cancel(); // unblock the long poll so the stream thread ends at once
        }
        mSender.shutdownNow();
    }

    /** Queues one command; failures are logged (the stream loop notices a dead session on its own). */
    @Override
    public void send(Map<String, String> command) {
        if (mClosed) {
            return;
        }
        try {
            mSender.execute(() -> postCommand(command));
        } catch (RuntimeException e) {
            Log.d(TAG, "send after close: %s", e.getMessage());
        }
    }

    private void run() {
        if (mClosed) {
            return;
        }
        try {
            if (!bind()) {
                if (!mClosed) notifyClosed(true);
                return;
            }
        } catch (IOException e) {
            if (mClosed) return;
            Log.d(TAG, "Bind failed: %s", e.getMessage());
            notifyClosed(false);
            return;
        }
        if (mClosed) {
            return;
        }
        Listener listener = mListener;
        if (listener != null) {
            listener.onBound();
        }
        stream();
    }

    private boolean bind() throws IOException {
        HttpUrl url = url(LoungeProtocol.bindQuery(mScreen.loungeToken, mDeviceId, mDeviceName, mRid.getAndIncrement(), zx()));
        Request request = new Request.Builder().url(url).post(form(LoungeProtocol.initialBindForm())).build();
        try (Response response = HTTP.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                Log.d(TAG, "bind -> HTTP %s", response.code());
                return false;
            }
            for (LoungeProtocol.Event event : new LoungeProtocol.EventStreamParser().feed(response.body().string())) {
                if ("c".equals(event.name)) {
                    mSid = event.stringArg(0);
                } else if ("S".equals(event.name)) {
                    mGSessionId = event.stringArg(0);
                }
                mLastEventId = Math.max(mLastEventId, event.index);
            }
        }
        Log.d(TAG, "Bound, session ids present: %s", mSid != null && mGSessionId != null);
        return mSid != null && mGSessionId != null;
    }

    private void stream() {
        int failures = 0;
        while (!mClosed) {
            HttpUrl url = url(LoungeProtocol.streamQuery(mScreen.loungeToken, mDeviceId, mDeviceName, zx(), mSid, mGSessionId, mLastEventId));
            Request request = new Request.Builder().url(url).get().build();
            boolean gotData = false;
            Call call = STREAM_HTTP.newCall(request);
            mStreamCall = call;
            if (mClosed) { // close() may have run before the call was recorded above
                call.cancel();
                mStreamCall = null;
                return;
            }
            try (Response response = call.execute()) {
                if (response.code() == 400 || response.code() == 404 || response.code() == 410) {
                    notifyClosed(true); // session or token no longer valid
                    return;
                }
                if (!response.isSuccessful() || response.body() == null) {
                    throw new IOException("HTTP " + response.code());
                }
                // Decode the byte stream incrementally: a multibyte UTF-8 sequence can be split
                // across network reads, and decoding each chunk on its own would corrupt it.
                Reader in = new InputStreamReader(response.body().byteStream(), Charset.forName("UTF-8"));
                LoungeProtocol.EventStreamParser parser = new LoungeProtocol.EventStreamParser();
                char[] chunk = new char[2048];
                int read;
                while (!mClosed && (read = in.read(chunk)) > 0) {
                    gotData = true;
                    List<LoungeProtocol.Event> events = parser.feed(new String(chunk, 0, read));
                    for (LoungeProtocol.Event event : events) {
                        mLastEventId = Math.max(mLastEventId, event.index);
                        Listener listener = mListener;
                        if (listener != null) {
                            listener.onEvent(event);
                        }
                    }
                }
            } catch (IOException e) {
                if (mClosed) {
                    return;
                }
                Log.d(TAG, "Stream error: %s", e.getMessage());
            } finally {
                if (mStreamCall == call) {
                    mStreamCall = null;
                }
            }
            failures = gotData ? 0 : failures + 1;
            if (failures >= MAX_STREAM_FAILURES) {
                notifyClosed(false);
                return;
            }
            try {
                Thread.sleep(2_000);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private void postCommand(Map<String, String> command) {
        if (mClosed || mSid == null) {
            return;
        }
        Map<String, String> query = LoungeProtocol.commandQuery(mScreen.loungeToken, mDeviceId, mDeviceName, mRid.getAndIncrement(), zx(),
                mSid, mGSessionId, mLastEventId);
        Request request = new Request.Builder().url(url(query)).post(form(LoungeProtocol.commandForm(command, mOfs++))).build();
        try (Response response = HTTP.newCall(request).execute()) {
            Log.d(TAG, "%s -> HTTP %s", command.get("req0__sc"), response.code());
        } catch (IOException e) {
            Log.d(TAG, "%s failed: %s", command.get("req0__sc"), e.getMessage());
        }
    }

    private void notifyClosed(boolean expired) {
        Listener listener = mListener;
        mClosed = true;
        if (listener != null) {
            listener.onClosed(expired);
        }
    }

    private String zx() {
        return Long.toString(Math.abs(mRandom.nextLong()), 36);
    }

    private static HttpUrl url(Map<String, String> query) {
        HttpUrl.Builder builder = HttpUrl.parse(LoungeProtocol.BIND_URL).newBuilder();
        for (Map.Entry<String, String> entry : query.entrySet()) {
            builder.addQueryParameter(entry.getKey(), entry.getValue());
        }
        return builder.build();
    }

    private static FormBody form(Map<String, String> fields) {
        FormBody.Builder builder = new FormBody.Builder();
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            builder.add(entry.getKey(), entry.getValue());
        }
        return builder.build();
    }
}
