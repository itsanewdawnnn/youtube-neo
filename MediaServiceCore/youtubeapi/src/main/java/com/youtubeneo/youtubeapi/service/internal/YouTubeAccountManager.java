package com.youtubeneo.youtubeapi.service.internal;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.youtubeneo.googlecommon.common.models.auth.AccessToken;
import com.youtubeneo.mediaserviceinterfaces.SignInService.OnAccountChange;
import com.youtubeneo.mediaserviceinterfaces.oauth.Account;
import com.youtubeneo.sharedutils.helpers.Helpers;
import com.youtubeneo.sharedutils.misc.WeakHashSet;
import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.sharedutils.prefs.GlobalPreferences;
import com.youtubeneo.youtubeapi.app.AppService;
import com.youtubeneo.youtubeapi.auth.V2.AuthService;
import com.youtubeneo.youtubeapi.auth.V2.DeviceCodePollPolicy;
import com.youtubeneo.youtubeapi.auth.V2.DeviceCodeSessionStore;
import com.youtubeneo.googlecommon.common.models.auth.UserCode;
import com.youtubeneo.googlecommon.common.models.auth.info.AccountInt;
import com.youtubeneo.sharedutils.rx.RxHelper;
import com.youtubeneo.youtubeapi.service.YouTubeSignInService;
import com.youtubeneo.googlecommon.service.oauth.YouTubeAccount;
import com.youtubeneo.googlecommon.common.helpers.YouTubeHelper;

import io.reactivex.Observable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class YouTubeAccountManager {
    private static final String TAG = YouTubeAccountManager.class.getSimpleName();
    private static YouTubeAccountManager sInstance;
    /** Error message when Google approved the code but the account couldn't be read afterwards */
    public static final String ACCOUNTS_LOAD_FAILED = "Google approved the sign-in, but your account couldn't be loaded. Please try again.";
    private static final int ACCOUNTS_ATTEMPTS = 3;
    private static final long ACCOUNTS_ATTEMPT_INTERVAL_MS = 2_000;
    private volatile boolean mInitialized;
    private volatile boolean mStorageSynced;
    private volatile boolean mStorageSyncing;
    private volatile int mStorageSyncGeneration;
    private final YouTubeSignInService mSignInService;
    private final WeakHashSet<OnAccountChange> mListeners = new WeakHashSet<>();
    /**
     * Fix ConcurrentModificationException when using {@link #getSelectedAccount()}
     */
    private final List<Account> mAccounts = new CopyOnWriteArrayList<Account>() {
        @Override
        public boolean add(Account account) {
            if (account == null) {
                return false;
            }

            mergeAndRemove(account);

            return super.add(account);
        }

        private void mergeAndRemove(Account account) {
            int index = indexOf(account);

            if (index != -1) {
                Account matched = get(index);

                // Don't remove these lines or you won't be able to enter to the account.
                while (contains(account)) {
                    remove(account);
                }

                // Do merge after the remove not before!!!
                ((YouTubeAccount) account).merge(matched);
            }
        }
    };

    private YouTubeAccountManager(YouTubeSignInService signInService) {
        mSignInService = signInService;
    }

    public static YouTubeAccountManager instance(YouTubeSignInService signInService) {
        if (sInstance == null) {
            sInstance = new YouTubeAccountManager(signInService);
        }

        return sInstance;
    }

    public Observable<String> signInObserve() {
        return RxHelper.createLong(emitter -> {
            try {
                init();
                if (emitter.isDisposed()) {
                    return;
                }

                // Resume a device-code session saved before the process was killed. It is
                // cleared on expiry, corruption, success, terminal OAuth error or cancellation.
                long nowMs = System.currentTimeMillis();
                DeviceCodeSessionStore.Session pending =
                        DeviceCodeSessionStore.loadValid(nowMs);

                String deviceCode;
                String userCode;
                int intervalSeconds;
                long deadlineMs;

                if (pending != null) {
                    deviceCode = pending.getDeviceCode();
                    userCode = pending.getUserCode();
                    intervalSeconds = pending.getIntervalSeconds();
                    deadlineMs = pending.getExpiresAtMs();
                    Log.d(TAG, "Resuming pending sign-in session");
                } else {
                    UserCode userCodeResult = getAuthService().getUserCode();

                    if (emitter.isDisposed()) {
                        return;
                    }
                    if (userCodeResult == null || userCodeResult.getUserCode() == null
                            || userCodeResult.getDeviceCode() == null) {
                        RxHelper.onError(emitter, "User code result is empty");
                        return;
                    }

                    deviceCode = userCodeResult.getDeviceCode();
                    userCode = userCodeResult.getUserCode();
                    intervalSeconds = DeviceCodePollPolicy.initialIntervalSeconds(
                            userCodeResult.getInterval());
                    deadlineMs = DeviceCodePollPolicy.deadlineMs(nowMs,
                            userCodeResult.getExpiresIn(), intervalSeconds);

                    DeviceCodeSessionStore.save(new DeviceCodeSessionStore.Session(
                            deviceCode, userCode, intervalSeconds, deadlineMs));
                    if (emitter.isDisposed()) {
                        DeviceCodeSessionStore.clear();
                        return;
                    }
                }

                emitter.onNext(userCode);

                AccessToken token = getAuthService().pollAccessToken(
                        deviceCode, deadlineMs, intervalSeconds, emitter::isDisposed);

                if (emitter.isDisposed()) {
                    DeviceCodeSessionStore.clear();
                    return;
                }
                if (token == null || token.getRefreshToken() == null) {
                    DeviceCodeSessionStore.clear();
                    RxHelper.onError(emitter, "Refresh token is empty");
                    return;
                }

                // The device code is single-use. Forget it before storing the account so a
                // later process start can never poll the consumed code again.
                DeviceCodeSessionStore.clear();
                persistRefreshToken(token.getRefreshToken());

                if (emitter.isDisposed()) {
                    return;
                }
                emitter.onComplete();
            } catch (InterruptedException e) {
                // Disposed/cancelled: the abandoned code must not be resumed later.
                DeviceCodeSessionStore.clear();
            } catch (RuntimeException e) {
                // Denied/expired/invalid OAuth errors and failed account loads end this session.
                DeviceCodeSessionStore.clear();
                if (!emitter.isDisposed()) {
                    emitter.tryOnError(e);
                }
            }
        });
    }

    @Nullable
    public List<Account> getAccounts() {
        init();
        return mAccounts;
    }

    /**
     * Set selected account token<br/>
     * Throws if no account could be saved, so a sign-in never "succeeds" while leaving the user signed out.
     */
    private void persistRefreshToken(String refreshToken) throws InterruptedException {
        if (refreshToken == null) {
            throw new IllegalStateException("Refresh token is null");
        }

        Account previousAccount = getSelectedAccount();

        // Create initial account (with only refresh key)
        YouTubeAccount tempAccount = YouTubeAccount.fromToken(refreshToken);
        addAccount(tempAccount);

        List<AccountInt> accountsInt = null;

        try {
            accountsInt = loadAccounts();
        } finally {
            // Remove initial account (with only refresh key)
            mAccounts.remove(tempAccount); // multi thread fix

            if (accountsInt == null) { // failed or cancelled: stay on the account used before
                if (previousAccount != null) {
                    ((YouTubeAccount) previousAccount).setSelected(true);
                }
                mSignInService.invalidateCache(); // drop the new token's auth header
            }
        }

        for (AccountInt accountInt : accountsInt) {
            YouTubeAccount account = YouTubeAccount.from(accountInt);
            account.setRefreshToken(refreshToken);
            addAccount(account);
        }

        fixSelectedAccount();
        persistAccounts();
        onAccountChanged(previousAccount);
        // loadAccounts() already fetched the full profile list. Mark storage synced before
        // rebuilding the auth header so checkAuth's syncStorage() cannot trigger a second
        // accounts request (and a redundant token refresh) right after sign-in.
        mStorageSynced = true;
        mSignInService.invalidateCache();
        mSignInService.checkAuth();
    }

    /**
     * Accounts behind the selected (initial) account's token. Never returns an empty list.
     */
    @NonNull
    private List<AccountInt> loadAccounts() throws InterruptedException {
        IllegalStateException lastError = null;

        for (int i = 0; i < ACCOUNTS_ATTEMPTS; i++) {
            if (i > 0) {
                Thread.sleep(ACCOUNTS_ATTEMPT_INTERVAL_MS);
            }

            try {
                // Use initial account to create auth header and fetch the accounts below
                mSignInService.invalidateCache();
                mSignInService.checkAuth();

                List<AccountInt> accounts = getAuthService().getAccounts(); // runs under auth header from above

                if (accounts != null && !accounts.isEmpty()) {
                    return accounts;
                }

                Log.e(TAG, "Account list is empty, attempt %s", i + 1);
            } catch (IllegalStateException e) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException(); // disposed during the request
                }
                Log.e(TAG, "Account list failed, attempt %s: %s", i + 1, e.getMessage());
                lastError = e;
            }
        }

        throw new IllegalStateException(ACCOUNTS_LOAD_FAILED, lastError);
    }

    private void addAccount(Account newAccount) {
        if (newAccount.isSelected()) {
            for (Account account : mAccounts) {
                ((YouTubeAccount) account).setSelected(false);
            }
        }

        mAccounts.add(newAccount);
    }

    public void selectAccount(Account newAccount) {
        init();
        Account previousAccount = getSelectedAccount();
        if (Helpers.equals(newAccount, previousAccount)) {
            return;
        }

        // Switching accounts (including signing out to None) abandons any pending sign-in.
        DeviceCodeSessionStore.clear();

        for (Account account : mAccounts) {
            ((YouTubeAccount) account).setSelected(newAccount != null && newAccount.equals(account));
        }

        persistAccounts();

        onAccountChanged(previousAccount);
        scheduleStorageSync();
    }

    public void removeAccount(Account account) {
        init();
        if (account != null && mAccounts.contains(account)) {
            // Removing an account (logout) must never leave a device-code session to resume.
            DeviceCodeSessionStore.clear();
            Account previousAccount = getSelectedAccount();
            mAccounts.remove(account);
            persistAccounts();
            if (!Helpers.equals(previousAccount, getSelectedAccount())) {
                onAccountChanged(previousAccount);
                scheduleStorageSync();
            } else {
                // Removing a non-selected account changes only the account list. The selected
                // account and its auth header stay valid, so no token refresh or profile sync.
                notifyListeners();
            }
        }
    }

    public Account getSelectedAccount() {
        init();
        for (Account account : mAccounts) {
            if (account != null && account.isSelected()) {
                return account;
            }
        }

        return null;
    }

    private void persistAccounts() {
        setAccountManagerData(Helpers.mergeArray(mAccounts.toArray()));
    }

    private void restoreAccounts() {
        String data = getAccountManagerData();

        if (data != null) {
            String[] split = Helpers.splitArray(data);
            mAccounts.clear();

            for (String spec : split) {
                mAccounts.add(YouTubeAccount.from(spec));
            }
        }

        //notifyListeners();
    }

    private void setAccountManagerData(String data) {
        // We don't have context, so can't create instance here.
        // Let's hope someone already created one for us.
        if (GlobalPreferences.sInstance == null) {
            Log.e(TAG, "GlobalPreferences is null!");
            return;
        }

        GlobalPreferences.sInstance.setMediaServiceAccountData(data);
    }

    private String getAccountManagerData() {
        // We don't have context, so can't create instance here.
        // Let's hope someone already created one for us.
        if (GlobalPreferences.sInstance == null) {
            Log.e(TAG, "GlobalPreferences is null!");
            return null;
        }

        return GlobalPreferences.sInstance.getMediaServiceAccountData();
    }

    public synchronized void init() {
        if (mInitialized || GlobalPreferences.sInstance == null) {
            return;
        }

        restoreAccounts();
        mInitialized = true;
    }

    public void addOnAccountChange(OnAccountChange listener) {
        if (!mListeners.contains(listener)) {
            if (listener instanceof MediaServicePrefs) {
                mListeners.add(0, listener);
            } else {
                mListeners.add(listener);
            }
        }
    }

    /**
     * Fix situations when there is no selected account<br/>
     * Mark first one as selected.
     */
    private void fixSelectedAccount() {
        if (mAccounts.isEmpty()) {
            return;
        }

        if (getSelectedAccount() == null) {
            selectAccount(mAccounts.get(0));
        }
    }

    private void onAccountChanged(Account previousSelected) {
        Account selected = getSelectedAccount();
        if (!Helpers.equals(previousSelected, selected)) {
            mSignInService.invalidateCache();
            AppService.instance().invalidateCache(); // regenerate visitor data
            FormatInfoWrapper.resetClient();
            mStorageSyncGeneration++;
            mStorageSynced = false;
            // Only the newly selected avatar needs a fresh fetch; all other cached avatars stay.
            if (selected != null) {
                YouTubeHelper.invalidateAvatarCache(selected.getAvatarImageUrl());
            }
        }

        notifyListeners();
    }

    /**
     * Refresh the selected account's profile without waiting for the next screen request.
     * Runs off the main thread; checkAuth rebuilds the auth header for the newly selected
     * account before syncStorage talks to Google, so old-account data is never mixed in.
     */
    private void scheduleStorageSync() {
        final int generation = ++mStorageSyncGeneration;
        RxHelper.runAsync(() -> {
            if (generation != mStorageSyncGeneration || mStorageSynced || mStorageSyncing) {
                return;
            }
            try {
                // Rebuild the auth header for the selected account. When checkAuth refreshes the
                // token it also calls syncStorage() once; the second call below is then a no-op.
                mSignInService.checkAuth();
                syncStorage(generation);
            } catch (RuntimeException e) {
                Log.e(TAG, "Storage sync failed: %s", e.getMessage());
                mStorageSynced = false;
            }
        });
    }

    /**
     * Sync avatars, names and emails
     */
    public void syncStorage() {
        syncStorage(mStorageSyncGeneration);
    }

    private synchronized void syncStorage(int generation) {
        if (mStorageSynced || mStorageSyncing || generation != mStorageSyncGeneration) {
            return;
        }

        mStorageSyncing = true;
        boolean updated = false;
        try {
            Account selectedBefore = getSelectedAccount();
            List<Account> storedAccounts = getAccounts();

            if (storedAccounts != null && !storedAccounts.isEmpty()) {
                List<AccountInt> newAccounts = getAuthService().getAccounts();

                if (generation != mStorageSyncGeneration) {
                    return; // account changed while request was in flight
                }

                if (newAccounts != null) {
                    for (AccountInt newAccount : newAccounts) {
                        YouTubeAccount account = YouTubeAccount.from(newAccount);
                        boolean selected = account.equals(selectedBefore);
                        account.setSelected(selected);
                        int oldIndex = mAccounts.indexOf(account);
                        Account oldAccount = oldIndex >= 0 ? mAccounts.get(oldIndex) : null;
                        String oldAvatar = oldAccount != null ? oldAccount.getAvatarImageUrl() : null;
                        String oldName = oldAccount != null ? oldAccount.getName() : null;
                        boolean avatarChanged = oldAccount != null
                                && !Helpers.equals(oldAvatar, account.getAvatarImageUrl());
                        boolean profileChanged = oldAccount == null
                                || avatarChanged
                                || !Helpers.equals(oldName, account.getName());
                        addAccount(account);
                        if (profileChanged) {
                            updated = true;
                            // Refresh only the avatar of the account whose profile changed. Other
                            // cached avatars (and all video thumbnails) stay in Glide's cache.
                            if (account.getAvatarImageUrl() != null) {
                                YouTubeHelper.invalidateAvatarCache(account.getAvatarImageUrl());
                            }
                        }
                    }
                    if (updated) {
                        persistAccounts();
                    }
                }
            }

            if (generation == mStorageSyncGeneration) {
                mStorageSynced = true;
            }
        } finally {
            mStorageSyncing = false;
        }

        if (updated) {
            notifyListeners();
        }
    }

    private void notifyListeners() {
        Account account = getSelectedAccount();

        // Fix sign in bug
        mListeners.forEach(listener -> {
            if (listener instanceof MediaServicePrefs) {
                listener.onAccountChanged(account);
            } else {
                RxHelper.runUser(() -> listener.onAccountChanged(account));
            }
        });
    }

    @NonNull
    private static AuthService getAuthService() {
        return AuthService.instance();
    }
}
