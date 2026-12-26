package com.youtubeneo.youtubeapi.service;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.youtubeneo.mediaserviceinterfaces.SignInService;
import com.youtubeneo.mediaserviceinterfaces.oauth.Account;
import com.youtubeneo.sharedutils.helpers.Helpers;
import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.sharedutils.prefs.GlobalPreferences;
import com.youtubeneo.youtubeapi.auth.V2.AuthService;
import com.youtubeneo.googlecommon.common.models.auth.AccessToken;
import com.youtubeneo.googlecommon.common.models.auth.AuthHeader;
import com.youtubeneo.googlecommon.common.helpers.RetrofitOkHttpHelper;
import com.youtubeneo.googlecommon.service.oauth.YouTubeAccount;
import com.youtubeneo.youtubeapi.service.internal.KeptTokens;
import com.youtubeneo.youtubeapi.service.internal.YouTubeAccountManager;
import io.reactivex.Observable;

import java.util.List;
import java.util.Map;

public class YouTubeSignInService implements SignInService {
    private static final String TAG = YouTubeSignInService.class.getSimpleName();
    private static YouTubeSignInService sInstance;
    private final YouTubeAccountManager mAccountManager;
    private volatile AuthHeader mAuthHeader;

    private YouTubeSignInService() {
        mAccountManager = YouTubeAccountManager.instance(this);

        GlobalPreferences.setOnInit(() -> {
            mAccountManager.init();
            try {
                updateAuthHeadersIfNeeded();
            } catch (Exception e) {
                // Host not found
                e.printStackTrace();
            }
        });
    }

    public static synchronized YouTubeSignInService instance() {
        if (sInstance == null) {
            sInstance = new YouTubeSignInService();
        }

        return sInstance;
    }

    @Override
    public Observable<String> signInObserve() {
        return mAccountManager.signInObserve();
    }

    public void checkAuth() {
        updateAuthHeadersIfNeeded();
    }

    private synchronized void updateAuthHeadersIfNeeded() {
        if (mAuthHeader != null && mAuthHeader.isFresh()
                && Helpers.equals(mAuthHeader.header, RetrofitOkHttpHelper.getAuthHeaders().get("Authorization"))) {
            return;
        }

        updateAuthHeaders();
    }

    private void updateAuthHeaders() {
        Account account = mAccountManager.getSelectedAccount();
        String refreshToken = account != null ? ((YouTubeAccount) account).getRefreshToken() : null;

        // Reuse a fresh access token kept from the previous process (encrypted at rest) to avoid
        // a mandatory network refresh at startup, so a signed-in session also works offline.
        mAuthHeader = loadKeptAuthHeader(refreshToken);

        if (mAuthHeader == null) {
            // get or create authorization on fly
            try {
                AccessToken token = obtainAccessToken(refreshToken);
                if (token != null && token.getError() != null) {
                    Log.e(TAG, "Access token refresh failed: %s", token.getError());
                }
                mAuthHeader = token != null && token.getError() == null
                        ? AuthHeader.from(token, System.currentTimeMillis()) : null;
            } catch (RuntimeException e) {
                // Invalid/revoked refresh tokens and temporary network failures must not crash the
                // app. Drop the stale header so the next checkAuth() retries instead of reusing an
                // expired token for up to an hour.
                Log.e(TAG, "Access token refresh failed: %s", e.getMessage());
                mAuthHeader = null;
                if (isInvalidRefreshToken(e)) {
                    // Google revoked/expired the refresh token: this session can't be recovered.
                    // Remove its accounts so the UI asks the user to sign in again instead of
                    // silently browsing as an anonymous user while still showing a profile.
                    removeAccountsWithRefreshToken(refreshToken);
                }
            }
        }

        if (mAuthHeader != null && refreshToken != null) {
            storeKeptAuthHeader(refreshToken, mAuthHeader);
        }

        syncWithRetrofit();
        if (mAuthHeader != null) {
            try {
                mAccountManager.syncStorage();
            } catch (RuntimeException e) {
                Log.e(TAG, "Account sync failed: %s", e.getMessage());
            }
        }
    }

    @Override
    public boolean isSigned() {
        // Condition created for the case when a device in offline mode.
        return mAccountManager.getSelectedAccount() != null;
    }

    @Override
    public List<Account> getAccounts() {
        return mAccountManager.getAccounts();
    }

    @Nullable
    @Override
    public Account getSelectedAccount() {
        return mAccountManager.getSelectedAccount();
    }

    public synchronized void invalidateCache() {
        mAuthHeader = null;
        syncWithRetrofit();
    }

    private AuthHeader loadKeptAuthHeader(String refreshToken) {
        if (refreshToken == null) {
            return null;
        }
        try {
            return KeptTokens.loadAuthHeader(refreshToken);
        } catch (RuntimeException e) {
            Log.e(TAG, "Can't load kept auth header: %s", e.getMessage());
            return null;
        }
    }

    private void storeKeptAuthHeader(String refreshToken, AuthHeader authHeader) {
        try {
            KeptTokens.storeAuthHeader(refreshToken, authHeader);
        } catch (RuntimeException e) {
            Log.e(TAG, "Can't store auth header: %s", e.getMessage());
        }
    }

    // Fix empty content when quickly switch accounts???
    @Override
    public synchronized void selectAccount(Account account) {
        mAccountManager.selectAccount(account);
    }

    @Override
    public synchronized void removeAccount(Account account) {
        mAccountManager.removeAccount(account);
    }

    @Override
    public String printDebugInfo() {
        String name = "none";
        String header = "none";
        String token = "none";

        if (mAuthHeader != null) {
            header = "ok";
        }

        Account account = getSelectedAccount();

        if (account instanceof YouTubeAccount) {
            if (account.getName() != null) {
                name = "ok";
            }
            if (((YouTubeAccount) account).getRefreshToken() != null) {
                token = "ok";
            }
        }

        return String.format("name=%s;header=%s;token=%s", name, header, token);
    }

    private static boolean isInvalidRefreshToken(Throwable error) {
        String message = error != null ? error.getMessage() : null;
        return message != null && (message.contains("invalid_grant") || message.contains("invalid_token"));
    }

    private void removeAccountsWithRefreshToken(String refreshToken) {
        if (refreshToken == null) {
            return;
        }
        List<Account> accounts = mAccountManager.getAccounts();
        if (accounts == null) {
            return;
        }
        for (Account account : accounts.toArray(new Account[0])) {
            if (account instanceof YouTubeAccount
                    && Helpers.equals(((YouTubeAccount) account).getRefreshToken(), refreshToken)) {
                mAccountManager.removeAccount(account);
            }
        }
    }

    private AccessToken obtainAccessToken(String refreshToken) {
        // We don't have context, so can't create instance here.
        // Let's hope someone already created one for us.
        if (GlobalPreferences.sInstance == null) {
            Log.e(TAG, "GlobalPreferences is null!");
            return null;
        }

        AccessToken token = null;

        if (refreshToken != null) {
            token = getAuthService().updateAccessToken(refreshToken);
        }

        return token;
    }

    private void syncWithRetrofit() {
        if (Helpers.isJUnitTest()) {
            return;
        }

        Map<String, String> headers = RetrofitOkHttpHelper.getAuthHeaders();
        headers.clear();

        Account selectedAccount = getSelectedAccount();

        if (mAuthHeader != null && selectedAccount != null) {
            headers.put("Authorization", mAuthHeader.header);
            String pageIdToken = ((YouTubeAccount) selectedAccount).getPageIdToken();
            if (pageIdToken != null) {
                // Apply branded account rights (restricted videos). Branded refresh token with current account page id.
                headers.put("X-Goog-Pageid", pageIdToken);
            }
        }
    }

    @Override
    public void addOnAccountChange(OnAccountChange listener) {
        mAccountManager.addOnAccountChange(listener);
    }

    @NonNull
    private static AuthService getAuthService() {
        return AuthService.instance();
    }
}
