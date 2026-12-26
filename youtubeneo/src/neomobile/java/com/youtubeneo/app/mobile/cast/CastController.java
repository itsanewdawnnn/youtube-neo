package com.youtubeneo.app.mobile.cast;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.Network;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.app.mobile.stats.StatsPrefs;
import com.youtubeneo.app.tv.R;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The phone's one "Play on TV" session: discovery results in, DIAL launch, pairing, lounge session,
 * remote commands, and the TV's playback state out. A process singleton so the player, the remote
 * screen and the notification of a future mini-player see the same session.
 *
 * <p>Threading: public methods may be called from the main thread; network work runs on a worker and
 * every callback / listener call is posted back to the main thread.
 */
public final class CastController {
    private static final String TAG = "CastController";
    private static final int PAIRING_POLLS = 10;

    public enum State { DISCONNECTED, CONNECTING, CONNECTED }

    public interface Listener {
        /** State, TV name or TV playback changed. */
        void onCastChanged();
    }

    public interface Callback {
        void onSuccess();

        void onFailure(String message);
    }

    @SuppressLint("StaticFieldLeak") // stores applicationContext only (see constructor)
    private static CastController sInstance;

    interface ClientFactory {
        CastClient create(String deviceId, String deviceName);
    }

    private final Context mContext;
    private final ClientFactory mClientFactory;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private final ExecutorService mIo = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "CastIo");
        t.setDaemon(true);
        return t;
    });
    private final List<Listener> mListeners = new CopyOnWriteArrayList<>();
    private final CastPlayback mPlayback = new CastPlayback();
    private volatile State mState = State.DISCONNECTED;
    private volatile String mTvName;
    private volatile String mTitle;
    private final Object mAttemptLock = new Object();
    /** Incremented on every connect attempt so stale workers discard their results. */
    private volatile int mAttempt;
    private volatile CastClient mClient;
    private volatile LoungeProtocol.Screen mScreen;
    private volatile boolean mRetriedExpired;

    public static synchronized CastController instance(Context context) {
        if (sInstance == null) {
            sInstance = new CastController(context.getApplicationContext());
        }
        return sInstance;
    }

    private CastController(Context context) {
        this(context, LoungeClient::new);
    }

    /** Test seam: lets unit tests supply fake clients (no TV / network needed). */
    CastController(Context context, ClientFactory clientFactory) {
        mContext = context;
        mClientFactory = clientFactory;
    }

    // ---- Availability ----

    /** True when this phone has a Wi-Fi/Ethernet network, i.e. a TV could be reached. Hides the entry otherwise. */
    public static boolean isAvailable(Context context) {
        return CastNetwork.isAvailable(context);
    }

    // ---- State ----

    public State state() {
        return mState;
    }

    public boolean isConnected() {
        return mState == State.CONNECTED;
    }

    public String tvName() {
        return mTvName;
    }

    /** Title of the video we sent, only while the TV is still on it. */
    public String title() {
        return mTitle;
    }

    public String videoId() {
        return mPlayback.videoId;
    }

    public boolean isPlaying() {
        return mPlayback.isPlaying();
    }

    public long positionMs() {
        return mPlayback.positionAt(System.currentTimeMillis());
    }

    public long durationMs() {
        return mPlayback.durationMs;
    }

    public int volume() {
        return mPlayback.volume;
    }

    public void addListener(Listener listener) {
        mListeners.add(listener);
    }

    public void removeListener(Listener listener) {
        mListeners.remove(listener);
    }

    // ---- Connecting ----

    /** Wakes a compatible TV through DIAL, pairs, binds, and starts the video there. */
    public void castViaDial(CastDevice device, String videoId, String title, long positionMs, Callback callback) {
        final int attempt = begin(device.name);
        mIo.execute(() -> {
            try {
                String code = UUID.randomUUID().toString();
                launchDial(device.appUrl, code);
                LoungeProtocol.Screen screen = null;
                for (int i = 0; i < PAIRING_POLLS && screen == null; i++) {
                    screen = LoungeClient.getScreen(code);
                    if (screen == null) {
                        Thread.sleep(1_000);
                    }
                }
                if (screen == null) {
                    fail(attempt, callback, R.string.mobile_cast_error_pairing);
                    return;
                }
                startSession(screen, device.name, videoId, title, positionMs, callback, attempt);
            } catch (DialAppNotFoundException e) {
                Log.d(TAG, "castViaDial: %s", e.getMessage());
                fail(attempt, callback, device.compatible ? R.string.mobile_cast_error_no_app : R.string.mobile_cast_error_not_supported);
            } catch (IOException | InterruptedException e) {
                Log.d(TAG, "castViaDial: %s", e.getMessage());
                fail(attempt, callback, R.string.mobile_cast_error_unreachable);
            }
        });
    }

    /** Same, with the 12-digit code from the TV's Settings > Remote control > Add device. */
    public void castViaCode(String code, String videoId, String title, long positionMs, Callback callback) {
        final int attempt = begin(null);
        mIo.execute(() -> {
            try {
                // A typed code is shown in groups (123-456-789-012) but registered without the separators.
                LoungeProtocol.Screen screen = LoungeClient.getScreen(code.replace("-", "").replace(" ", ""));
                if (screen == null) {
                    fail(attempt, callback, R.string.mobile_cast_error_code);
                    return;
                }
                startSession(screen, screen.name, videoId, title, positionMs, callback, attempt);
            } catch (IOException e) {
                Log.d(TAG, "castViaCode: %s", e.getMessage());
                fail(attempt, callback, R.string.mobile_cast_error_unreachable);
            }
        });
    }

    int begin(String tvName) {
        int attempt;
        CastClient previous;
        synchronized (mAttemptLock) {
            attempt = ++mAttempt;
            previous = mClient;
            mClient = null;
            mTvName = tvName;
            mState = State.CONNECTING;
            mRetriedExpired = false;
        }
        if (previous != null) {
            previous.close();
        }
        notifyChanged();
        return attempt;
    }

    void startSession(LoungeProtocol.Screen screen, String tvName, String videoId, String title, long positionMs, Callback callback, int attempt) {
        String name = tvName != null && !tvName.isEmpty() ? tvName : mContext.getString(R.string.mobile_cast_tv_default);
        CastClient client;
        CastClient previous;
        synchronized (mAttemptLock) {
            if (attempt != mAttempt) {
                return; // a newer attempt (or a disconnect) superseded this one
            }
            client = mClientFactory.create(CastPrefs.deviceId(mContext), "YouTube Neo (" + Build.MODEL + ")");
            previous = mClient;
            mScreen = screen;
            mTvName = name;
            mClient = client;
        }
        if (previous != null && previous != client) {
            previous.close();
        }
        client.connect(screen, new LoungeClient.Listener() {
            @Override
            public void onBound() {
                if (client != mClient) {
                    return; // closed/cancelled while connecting
                }
                if (videoId != null) { // null = silent rebind after a token refresh: keep what we know
                    mPlayback.reset(videoId, positionMs, System.currentTimeMillis());
                    mTitle = title;
                    client.send(LoungeProtocol.setPlaylist(videoId, positionMs));
                }
                client.send(LoungeProtocol.simple("getNowPlaying"));
                StatsPrefs.markCastUsed(mContext);
                synchronized (mAttemptLock) {
                    if (client != mClient) {
                        return; // disconnected while the listener was starting
                    }
                    mState = State.CONNECTED;
                }
                mMain.post(() -> {
                    if (client != mClient) {
                        return; // cancelled before the UI callback ran
                    }
                    notifyChanged();
                    if (callback != null) callback.onSuccess();
                });
            }

            @Override
            public void onEvent(LoungeProtocol.Event event) {
                if (client != mClient) {
                    return;
                }
                Log.d(TAG, "event %s", event.name);
                if (mPlayback.apply(event, System.currentTimeMillis())) {
                    mMain.post(CastController.this::notifyChanged);
                }
            }

            @Override
            public void onClosed(boolean expired) {
                handleClosed(client, expired, callback);
            }
        });
    }

    private void handleClosed(CastClient client, boolean expired, Callback callback) {
        if (client != mClient) {
            return; // an old session
        }
        if (expired && mState == State.CONNECTED && !mRetriedExpired && mScreen != null) {
            // Token or session timed out mid-cast: get a new token and rebind once.
            mRetriedExpired = true;
            mIo.execute(() -> {
                try {
                    LoungeProtocol.Screen screen = mScreen;
                    String token = screen != null ? LoungeClient.refreshToken(screen.screenId) : null;
                    if (token != null && client == mClient) {
                        startSession(screen.withToken(token), mTvName, null, mTitle, -1, null, mAttempt);
                        return;
                    }
                } catch (IOException e) {
                    Log.d(TAG, "token refresh failed: %s", e.getMessage());
                }
                lost(client);
            });
            return;
        }
        boolean wasConnecting = mState == State.CONNECTING;
        lost(client);
        if (wasConnecting && callback != null) {
            mMain.post(() -> callback.onFailure(mContext.getString(R.string.mobile_cast_error_unreachable)));
        }
    }

    private void lost(CastClient client) {
        synchronized (mAttemptLock) {
            if (client != mClient) {
                return;
            }
            mClient = null;
            mState = State.DISCONNECTED;
        }
        client.close();
        mMain.post(this::notifyChanged);
    }

    /** The TV answered over HTTP but has no (launchable) YouTube app at the DIAL address. */
    private static final class DialAppNotFoundException extends IOException {
        DialAppNotFoundException(String message) {
            super(message);
        }
    }

    /** DIAL launch: check the app resource, then tell the TV's YouTube app to start and register our pairing code. */
    private void launchDial(String appUrl, String pairingCode) throws IOException {
        Network lan = CastNetwork.lan(mContext);
        if (!DialSecurityPolicy.isLocalHttpUrl(appUrl)) {
            throw new IOException("DIAL app URL is not a local HTTP(S) address");
        }
        URL url = new URL(appUrl);

        // Step 1: GET the app resource (state, and proves the path exists).
        HttpURLConnection get = open(url, lan);
        try {
            get.setRequestMethod("GET");
            int status = get.getResponseCode();
            String body = status == 200 ? DialDiscovery.readAll(get.getInputStream()) : "";
            Log.d(TAG, "DIAL GET %s -> HTTP %s, state=%s, body=%s", appUrl, status, DialProtocol.parseAppState(body), body);
            if (status == 404) {
                throw new DialAppNotFoundException("DIAL app resource HTTP 404 at " + appUrl);
            }
        } finally {
            get.disconnect();
        }

        // Step 2: POST the launch.
        HttpURLConnection post = open(url, lan);
        try {
            post.setRequestMethod("POST");
            post.setDoOutput(true);
            post.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
            byte[] body = DialProtocol.launchBody(pairingCode).getBytes("UTF-8");
            post.setFixedLengthStreamingMode(body.length);
            post.getOutputStream().write(body);
            int code = post.getResponseCode();
            Log.d(TAG, "DIAL POST %s -> HTTP %s, Location=%s", appUrl, code, post.getHeaderField("Location"));
            if (code == 404) {
                throw new DialAppNotFoundException("DIAL launch HTTP 404 at " + appUrl);
            }
            if (code != 200 && code != 201) {
                throw new IOException("DIAL launch HTTP " + code);
            }
        } finally {
            post.disconnect();
        }
    }

    private static HttpURLConnection open(URL url, Network lan) throws IOException {
        HttpURLConnection connection;
        if (lan != null && android.os.Build.VERSION.SDK_INT >= 21) {
            connection = (HttpURLConnection) lan.openConnection(url);
        } else {
            connection = (HttpURLConnection) url.openConnection();
        }
        connection.setConnectTimeout(4_000);
        connection.setReadTimeout(6_000);
        return connection;
    }

    private void fail(int attempt, Callback callback, int messageRes) {
        synchronized (mAttemptLock) {
            if (attempt != mAttempt) {
                return; // a newer attempt already owns the connection state
            }
            mState = State.DISCONNECTED;
        }
        mMain.post(() -> {
            synchronized (mAttemptLock) {
                if (attempt != mAttempt) {
                    return; // a newer attempt started before this failure reached the UI
                }
            }
            notifyChanged();
            if (callback != null) callback.onFailure(mContext.getString(messageRes));
        });
    }

    // ---- Remote control ----

    public void play() {
        send(LoungeProtocol.simple("play"));
        mPlayback.assume(LoungeProtocol.STATE_PLAYING, mPlayback.positionAt(System.currentTimeMillis()), System.currentTimeMillis());
        notifyChanged();
    }

    public void pause() {
        send(LoungeProtocol.simple("pause"));
        long now = System.currentTimeMillis();
        mPlayback.assume(LoungeProtocol.STATE_PAUSED, mPlayback.positionAt(now), now);
        notifyChanged();
    }

    public void seekTo(long positionMs) {
        send(LoungeProtocol.seekTo(positionMs));
        mPlayback.assume(mPlayback.state, positionMs, System.currentTimeMillis());
        notifyChanged();
    }

    public void next() {
        send(LoungeProtocol.simple("next"));
    }

    public void previous() {
        send(LoungeProtocol.simple("previous"));
    }

    public void setVolume(int volume) {
        send(LoungeProtocol.setVolume(volume));
        mPlayback.volume = Math.max(0, Math.min(100, volume));
    }

    /** Plays another video on the TV we are connected to. */
    public void playVideo(String videoId, String title, long positionMs) {
        mTitle = title;
        mPlayback.reset(videoId, positionMs, System.currentTimeMillis());
        send(LoungeProtocol.setPlaylist(videoId, positionMs));
        notifyChanged();
    }

    /** Ends the session and tells the TV to stop. */
    public void stopCasting() {
        send(LoungeProtocol.simple("stopVideo"));
        // Give the command a moment to go out before the sender thread is shut down.
        // Only close the same session: a new cast started meanwhile must not be disconnected.
        final CastClient client = mClient;
        mMain.postDelayed(() -> {
            if (client != null && client == mClient) {
                disconnect();
            }
        }, 400);
    }

    /** Ends our session; the TV keeps playing. Returns the position it was at, for "play on this phone". */
    public long disconnect() {
        long position = mPlayback.positionAt(System.currentTimeMillis());
        CastClient previous;
        synchronized (mAttemptLock) {
            mAttempt++; // invalidate an in-flight connect or token-refresh worker
            previous = mClient;
            mClient = null;
            mState = State.DISCONNECTED;
        }
        if (previous != null) {
            previous.close();
        }
        notifyChanged();
        return position;
    }

    private void send(java.util.Map<String, String> command) {
        CastClient client = mClient;
        if (client != null) {
            client.send(command);
        }
    }

    private void notifyChanged() {
        for (Listener listener : mListeners) {
            listener.onCastChanged();
        }
    }
}
