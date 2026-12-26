package com.youtubeneo.youtubeapi.auth.V2;

/**
 * OAuth 2.0 device-authorization polling rules (RFC 8628).
 *
 * Google's device flow is the only OAuth flow that yields credentials accepted by the TV
 * InnerTube client used by the app. The user must still approve the connection on Google's
 * page; this class only controls how the app polls for that approval and when it stops.
 */
public final class DeviceCodePollPolicy {
    public static final String ERROR_AUTHORIZATION_PENDING = "authorization_pending";
    public static final String ERROR_SLOW_DOWN = "slow_down";
    public static final String ERROR_ACCESS_DENIED = "access_denied";
    public static final String ERROR_EXPIRED_TOKEN = "expired_token";

    /** Google's default polling interval when the server response does not specify one. */
    public static final int DEFAULT_INTERVAL_SECONDS = 5;
    /** RFC 8628: slow_down adds 5 seconds to the polling interval. */
    public static final int SLOW_DOWN_INCREMENT_SECONDS = 5;
    /** Upper bound for one sign-in attempt, so an abandoned flow cannot poll forever. */
    public static final int MAX_POLL_SECONDS = 10 * 60;
    public static final int MAX_POLL_ATTEMPTS = 200;

    public enum Decision {
        SUCCESS,
        PENDING,
        DENIED,
        EXPIRED,
        FAILED
    }

    private DeviceCodePollPolicy() {
    }

    public static Decision decide(String refreshToken, String error) {
        if (refreshToken != null && !refreshToken.isEmpty()) {
            return Decision.SUCCESS;
        }
        if (error == null || error.isEmpty() || ERROR_AUTHORIZATION_PENDING.equals(error)
                || ERROR_SLOW_DOWN.equals(error)) {
            return Decision.PENDING;
        }
        if (ERROR_ACCESS_DENIED.equals(error)) {
            return Decision.DENIED;
        }
        if (ERROR_EXPIRED_TOKEN.equals(error)) {
            return Decision.EXPIRED;
        }
        return Decision.FAILED;
    }

    public static int initialIntervalSeconds(int serverIntervalSeconds) {
        return serverIntervalSeconds > 0 ? serverIntervalSeconds : DEFAULT_INTERVAL_SECONDS;
    }

    public static int slowDownIntervalSeconds(int currentIntervalSeconds) {
        return Math.max(currentIntervalSeconds, 1) + SLOW_DOWN_INCREMENT_SECONDS;
    }

    /**
     * Deadline in milliseconds from {@code startMs}. Uses the server's expires_in when it is
     * shorter than the cap; never polls longer than {@link #MAX_POLL_SECONDS}.
     */
    public static long deadlineMs(long startMs, int expiresInSeconds, int intervalSeconds) {
        long maxSeconds = MAX_POLL_SECONDS;
        if (expiresInSeconds > 0) {
            maxSeconds = Math.min(expiresInSeconds, maxSeconds);
        }
        int interval = Math.max(intervalSeconds, 1);
        long attemptSeconds = (long) MAX_POLL_ATTEMPTS * interval;
        maxSeconds = Math.min(maxSeconds, attemptSeconds);
        return startMs + maxSeconds * 1000L;
    }

    /**
     * A saved device-code session can be resumed only while it is still inside its polling
     * window. A deadline far past {@link #MAX_POLL_SECONDS} is treated as corrupted storage.
     */
    public static boolean isSessionValid(long expiresAtMs, int intervalSeconds, long nowMs) {
        if (intervalSeconds < 1) {
            return false;
        }
        long remainingMs = expiresAtMs - nowMs;
        return remainingMs > 0 && remainingMs <= MAX_POLL_SECONDS * 1000L;
    }

    public static String terminalError(Decision decision, String error) {
        if (decision == Decision.DENIED) {
            return ERROR_ACCESS_DENIED;
        }
        if (decision == Decision.EXPIRED) {
            return ERROR_EXPIRED_TOKEN;
        }
        return error != null && !error.isEmpty() ? error : "Sign-in failed";
    }
}
