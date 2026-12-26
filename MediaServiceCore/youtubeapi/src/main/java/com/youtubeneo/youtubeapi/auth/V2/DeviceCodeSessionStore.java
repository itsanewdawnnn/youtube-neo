package com.youtubeneo.youtubeapi.auth.V2;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import com.google.gson.Gson;
import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.sharedutils.prefs.GlobalPreferences;
import com.youtubeneo.sharedutils.security.TokenCipher;

/**
 * Stores the in-progress OAuth 2.0 device-code session so polling can resume after the app
 * process is killed (e.g. Android freed the app while the user was approving in the browser).
 *
 * The whole session (device code + user code) is encrypted with {@link TokenCipher} (Android
 * Keystore) before it is written. A value that cannot be encrypted or decrypted is never stored
 * or resumed. Expired or malformed sessions are discarded. The session is cleared on success,
 * on terminal OAuth errors, on user cancellation, and on account logout/switch.
 */
public final class DeviceCodeSessionStore {
    private static final String TAG = DeviceCodeSessionStore.class.getSimpleName();
    private static final String PREFS_NAME = "youtube_neo_device_session";
    private static final String KEY_SESSION = "session";
    private static final Gson sGson = new Gson();

    /** Resume data for one pending device-code sign-in. Never log its fields. */
    public static final class Session {
        private String deviceCode;
        private String userCode;
        private int intervalSeconds;
        private long expiresAtMs;

        public Session() {
        }

        public Session(String deviceCode, String userCode, int intervalSeconds, long expiresAtMs) {
            this.deviceCode = deviceCode;
            this.userCode = userCode;
            this.intervalSeconds = intervalSeconds;
            this.expiresAtMs = expiresAtMs;
        }

        public String getDeviceCode() {
            return deviceCode;
        }

        public String getUserCode() {
            return userCode;
        }

        public int getIntervalSeconds() {
            return intervalSeconds;
        }

        public long getExpiresAtMs() {
            return expiresAtMs;
        }
    }

    private DeviceCodeSessionStore() {
    }

    /**
     * Persists the session encrypted. A null/failed encryption cancels the save instead of
     * writing the code in the clear; the current poll still continues in memory.
     */
    public static void save(@Nullable Session session) {
        if (session == null || isEmpty(session.getDeviceCode()) || isEmpty(session.getUserCode())
                || session.getIntervalSeconds() < 1 || session.getExpiresAtMs() <= 0) {
            return;
        }
        SharedPreferences prefs = prefs();
        if (prefs == null) {
            return;
        }
        String protectedValue = TokenCipher.protect(sGson.toJson(session));
        if (protectedValue == null) {
            Log.e(TAG, "Can't protect pending sign-in session");
            return;
        }
        // Polling runs off the main thread; commit so a kill right after saving cannot lose it.
        prefs.edit().putString(KEY_SESSION, protectedValue).commit();
    }

    /** Returns the saved session when it is still valid, else clears it and returns null. */
    @Nullable
    public static Session loadValid(long nowMs) {
        SharedPreferences prefs = prefs();
        if (prefs == null) {
            return null;
        }
        String stored;
        try {
            stored = prefs.getString(KEY_SESSION, null);
        } catch (RuntimeException e) {
            return null;
        }
        if (stored == null) {
            return null;
        }
        Session session = decode(stored);
        if (session == null
                || isEmpty(session.getDeviceCode())
                || isEmpty(session.getUserCode())
                || !DeviceCodePollPolicy.isSessionValid(session.getExpiresAtMs(),
                        session.getIntervalSeconds(), nowMs)) {
            clear();
            return null;
        }
        return session;
    }

    public static boolean hasValidSession(long nowMs) {
        return loadValid(nowMs) != null;
    }

    /** Forgets the pending session (success, cancellation, logout or account switch). */
    public static void clear() {
        SharedPreferences prefs = prefs();
        if (prefs == null) {
            return;
        }
        try {
            prefs.edit().remove(KEY_SESSION).apply();
        } catch (RuntimeException e) {
            Log.e(TAG, "Can't clear pending sign-in session");
        }
    }

    @Nullable
    private static Session decode(String stored) {
        try {
            String json = TokenCipher.unprotect(stored);
            if (json == null) {
                return null;
            }
            return sGson.fromJson(json, Session.class);
        } catch (RuntimeException e) {
            Log.e(TAG, "Can't read pending sign-in session");
            return null;
        }
    }

    @Nullable
    private static SharedPreferences prefs() {
        Context context = GlobalPreferences.context();
        if (context == null) {
            return null;
        }
        return context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static boolean isEmpty(String value) {
        return value == null || value.isEmpty();
    }
}
