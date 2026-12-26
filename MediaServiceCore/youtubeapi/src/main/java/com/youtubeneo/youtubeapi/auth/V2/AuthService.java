package com.youtubeneo.youtubeapi.auth.V2;

import androidx.annotation.Nullable;

import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.youtubeapi.app.AppService;
import com.youtubeneo.googlecommon.common.models.auth.AccessToken;
import com.youtubeneo.googlecommon.common.models.auth.UserCode;
import com.youtubeneo.googlecommon.common.models.auth.info.AccountInt;
import com.youtubeneo.googlecommon.common.models.auth.info.AccountsList;
import com.youtubeneo.googlecommon.common.helpers.RetrofitHelper;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Response;

import java.lang.reflect.Type;
import java.util.List;
import java.util.Map;

public class AuthService {
    private static final String TAG = AuthService.class.getSimpleName();
    private static AuthService sInstance;
    private final AuthApi mAuthApi;
    private final AppService mAppService;

    private AuthService() {
        mAuthApi = RetrofitHelper.create(AuthApi.class);
        mAppService = AppService.instance();
    }

    public static AuthService instance() {
        if (sInstance == null) {
            sInstance = new AuthService();
        }

        return sInstance;
    }

    /**
     * Returns user code that user should apply on the page<br/>
     * <a href=https://youtube.com/activate>https://youtube.com/activate</a>
     * @return response with user code and device code
     */
    public UserCode getUserCode() {
        Call<UserCode> wrapper = mAuthApi.getUserCode(
                AuthApiHelper.getUserCodeQuery(mAppService.getClientId())
        );
        return RetrofitHelper.get(wrapper);
    }

    /**
     * Note, before calling this method user should apply the 'user code' on the page<br/>
     * <a href=https://youtube.com/activate>https://youtube.com/activate</a>
     * @param deviceCode the code contained inside the response of the method {@link #getUserCode()}
     * @return refresh token that should be stored inside the app registry for future use
     */
    public AccessToken getAccessToken(String deviceCode) {
        Call<AccessToken> wrapper = mAuthApi.getAccessToken(
                AuthApiHelper.getRefreshTokenQuery(
                        deviceCode,
                        mAppService.getClientId(),
                        mAppService.getClientSecret())
        );
        Response<AccessToken> response = RetrofitHelper.getResponse(wrapper);
        if (response == null) {
            return null;
        }
        if (response.isSuccessful() && response.body() != null) {
            return response.body();
        }

        // OAuth token errors (authorization_pending, access_denied, expired_token, slow_down)
        // arrive as HTTP 4xx JSON in the error body. Retrofit leaves body() null there, so read
        // the OAuth error field explicitly to let polling stop on a denial/expiry.
        if (response.errorBody() != null) {
            try (ResponseBody errorBody = response.errorBody()) {
                Type mapType = new TypeToken<Map<String, Object>>() {}.getType();
                Map<String, Object> data = new Gson().fromJson(errorBody.string(), mapType);
                Object error = data != null ? data.get("error") : null;
                if (error instanceof String) {
                    AccessToken token = new AccessToken();
                    token.setError((String) error);
                    return token;
                }
            } catch (Exception e) {
                Log.e(TAG, "Can't parse token error: %s", e.getMessage());
            }
        }

        return response.body();
    }

    /**
     * Returns temporal access token that should be refreshed after some period of time
     * @param refreshToken token obtained from previous method
     * @return temporal access token
     */
    public AccessToken updateAccessToken(String refreshToken) {
        Call<AccessToken> wrapper = mAuthApi.updateAccessToken(
                AuthApiHelper.getAccessTokenQuery(refreshToken,
                        mAppService.getClientId(),
                        mAppService.getClientSecret())
        );
        return RetrofitHelper.getWithErrors(wrapper);
    }

    public AccessToken updateAccessTokenRaw(String rawJsonAuthData) {
        Call<AccessToken> wrapper = mAuthApi.updateAccessToken(rawJsonAuthData);
        return RetrofitHelper.get(wrapper);
    }

    public AccessToken getAccessTokenWait(String deviceCode) throws InterruptedException {
        return getAccessTokenWait(deviceCode, 0, 0);
    }

    /**
     * Polls Google until the user approves or denies the device code, the code expires, or the
     * bounded wait ends. A denial or expiry ends the poll immediately instead of retrying until
     * the full timeout.
     */
    /** Lets the caller cancel a waiting poll promptly when the sign-in screen is left. */
    public interface Cancellation {
        boolean isCancelled();
    }

    public AccessToken getAccessTokenWait(String deviceCode, int intervalSeconds, int expiresInSeconds)
            throws InterruptedException {
        return getAccessTokenWait(deviceCode, intervalSeconds, expiresInSeconds, null);
    }

    public AccessToken getAccessTokenWait(String deviceCode, int intervalSeconds, int expiresInSeconds,
                                          @Nullable Cancellation cancellation)
            throws InterruptedException {
        long startMs = System.currentTimeMillis();
        int interval = DeviceCodePollPolicy.initialIntervalSeconds(intervalSeconds);
        long deadlineMs = DeviceCodePollPolicy.deadlineMs(startMs, expiresInSeconds, interval);
        return pollAccessToken(deviceCode, deadlineMs, interval, cancellation);
    }

    /**
     * Same poll as {@link #getAccessTokenWait(String, int, int, Cancellation)} but with an
     * absolute deadline, so a session saved before process death resumes with its original
     * expiry instead of getting a fresh ten-minute window.
     */
    public AccessToken pollAccessToken(String deviceCode, long deadlineMs, int intervalSeconds,
                                       @Nullable Cancellation cancellation)
            throws InterruptedException {
        int interval = DeviceCodePollPolicy.initialIntervalSeconds(intervalSeconds);
        AccessToken tokenResult = null;
        String lastError = null;

        for (int i = 0; i < DeviceCodePollPolicy.MAX_POLL_ATTEMPTS; i++) {
            checkCancelled(cancellation);

            long remainingMs = deadlineMs - System.currentTimeMillis();
            if (remainingMs <= 0) {
                break;
            }

            sleepInterruptibly(Math.min(interval * 1000L, remainingMs), cancellation);
            checkCancelled(cancellation);

            try {
                tokenResult = getAccessToken(deviceCode);
            } catch (IllegalStateException e) {
                // RetrofitHelper wraps IOException. A failed poll (e.g. network limited while the
                // browser is in front) must not end the wait: the user may already have approved.
                checkCancelled(cancellation);
                Log.e(TAG, "Token poll failed, retrying: " + e.getMessage());
                continue;
            }
            checkCancelled(cancellation);

            lastError = tokenResult != null ? tokenResult.getError() : null;
            DeviceCodePollPolicy.Decision decision = DeviceCodePollPolicy.decide(
                    tokenResult != null ? tokenResult.getRefreshToken() : null,
                    lastError);

            if (decision == DeviceCodePollPolicy.Decision.SUCCESS) {
                return tokenResult;
            }
            if (decision == DeviceCodePollPolicy.Decision.PENDING) {
                if (DeviceCodePollPolicy.ERROR_SLOW_DOWN.equals(lastError)) {
                    interval = DeviceCodePollPolicy.slowDownIntervalSeconds(interval);
                }
                continue;
            }

            String error = DeviceCodePollPolicy.terminalError(decision, lastError);
            Log.e(TAG, "Sign-in stopped: %s", error);
            throw new IllegalStateException(error);
        }

        Log.e(TAG, "Sign-in code expired before approval");
        throw new IllegalStateException(DeviceCodePollPolicy.ERROR_EXPIRED_TOKEN);
    }

    private static void checkCancelled(@Nullable Cancellation cancellation) throws InterruptedException {
        if (Thread.currentThread().isInterrupted()
                || (cancellation != null && cancellation.isCancelled())) {
            throw new InterruptedException("Sign-in cancelled");
        }
    }

    /** Sleeps in short chunks so cancellation stops the poll without waiting a full interval. */
    private static void sleepInterruptibly(long totalMs, @Nullable Cancellation cancellation)
            throws InterruptedException {
        long remaining = totalMs;
        while (remaining > 0) {
            checkCancelled(cancellation);
            long chunk = Math.min(remaining, 100L);
            Thread.sleep(chunk);
            remaining -= chunk;
        }
    }

    /**
     * NOTE: Requires the auth header to be set before the call
     */
    @Nullable
    public List<AccountInt> getAccounts() {
        Call<AccountsList> wrapper = mAuthApi.getAccountsList(AuthApiHelper.getAccountsListQuery());

        AccountsList accountsList = RetrofitHelper.get(wrapper);

        return accountsList != null ? accountsList.getAccounts() : null;
    }
}
