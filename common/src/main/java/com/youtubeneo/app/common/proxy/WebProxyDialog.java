package com.youtubeneo.app.common.proxy;

import android.content.Context;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.EditText;
import android.widget.RadioGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.RequiresApi;
import androidx.appcompat.app.AlertDialog;
import com.youtubeneo.sharedutils.helpers.Helpers;
import com.youtubeneo.sharedutils.helpers.KeyHelpers;
import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.sharedutils.rx.RxHelper;
import com.youtubeneo.app.common.R;
import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.Credentials;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class WebProxyDialog {
    public static final String TAG = WebProxyDialog.class.getSimpleName();

    public interface OnProxyStateChangedListener {
        void onProxyStateChanged(boolean enabled);
    }

    private final Context mContext;
    private AlertDialog mProxyConfigDialog;
    private final ProxyManager mProxyManager;
    private final Handler mProxyTestHandler;
    private final List<Call> mUrlTests;
    private OnProxyStateChangedListener mListener;
    private boolean mApplyProxyOnDismiss;
    private boolean mPreviewApplied;
    private volatile int mTestGeneration;

    public WebProxyDialog(Context context) {
        mContext = context;
        mProxyManager = new ProxyManager(mContext);
        mProxyTestHandler = new Handler(Looper.getMainLooper());
        mUrlTests = new ArrayList<>();
    }

    public boolean isSupported() {
        return mProxyManager.isProxySupported();
    }

    public boolean isEnabled() {
        return mProxyManager.isProxyEnabled();
    }

    public void enable(boolean checked) {
        enable(checked, null);
    }

    public void enable(boolean checked, OnProxyStateChangedListener listener) {
        if (!isSupported()) {
            return;
        }

        mListener = listener;

        if (checked) {
            showProxyConfigDialog();
        } else {
            mProxyManager.saveProxyInfoToPrefs(null, false);
            mProxyManager.configureSystemProxy();
            notifyStateChanged(false);
        }
    }

    private void notifyStateChanged(boolean enabled) {
        if (mListener != null) {
            mListener.onProxyStateChanged(enabled);
        }
    }

    protected void appendStatusMessage(String msgFormat, Object ...args) {
        if (mProxyConfigDialog == null || !mProxyConfigDialog.isShowing()) {
            return;
        }
        TextView statusView = mProxyConfigDialog.findViewById(R.id.proxy_config_message);
        String message = String.format(msgFormat, args);
        if (statusView.getText().toString().isEmpty())
            statusView.append(message);
        else
            statusView.append("\n"+message);
    }

    protected void appendStatusMessage(int resId, Object ...args) {
        appendStatusMessage(mContext.getString(resId), args);
    }

    protected Proxy validateProxyConfigFields() {
        boolean isConfigValid = true;
        int proxyTypeId = ((RadioGroup) mProxyConfigDialog.findViewById(R.id.proxy_type)).getCheckedRadioButtonId();
        if (proxyTypeId == -1) {
            isConfigValid = false;
            appendStatusMessage(R.string.proxy_type_invalid);
            mProxyConfigDialog.findViewById(R.id.proxy_type_http).requestFocus();
        }
        String proxyHost = ((EditText) mProxyConfigDialog.findViewById(R.id.proxy_host)).getText().toString();
        if (proxyHost.isEmpty()) {
            isConfigValid = false;
            appendStatusMessage(R.string.proxy_host_invalid);
        }
        String proxyPortString = ((EditText) mProxyConfigDialog.findViewById(R.id.proxy_port)).getText().toString();
        int proxyPort = proxyPortString.isEmpty() ? 0 : Helpers.parseInt(proxyPortString);
        if (proxyPort <= 0) {
            isConfigValid = false;
            appendStatusMessage(R.string.proxy_port_invalid);
        }
        String proxyUser = ((EditText) mProxyConfigDialog.findViewById(R.id.proxy_username)).getText().toString();
        String proxyPassword = ((EditText) mProxyConfigDialog.findViewById(R.id.proxy_password)).getText().toString();
        if (proxyUser.isEmpty() != proxyPassword.isEmpty()) {
            isConfigValid = false;
            appendStatusMessage(R.string.proxy_credentials_invalid);
        }
        if (!isConfigValid) {
            return null;
        }
        Proxy.Type proxyType = proxyTypeId == R.id.proxy_type_http ? Proxy.Type.HTTP : Proxy.Type.SOCKS;
        return new Proxy(proxyType, PasswdInetSocketAddress.createUnresolved(proxyHost, proxyPort, proxyUser, proxyPassword));
    }

    @RequiresApi(19)
    protected void testProxyConnections() {
        if (mProxyConfigDialog == null) {
            return;
        }
        ((TextView) mProxyConfigDialog.findViewById(R.id.proxy_config_message)).setText("");

        Proxy proxy;
        try {
            proxy = validateProxyConfigFields();
        } catch (IllegalArgumentException e) { // port out of range
            appendStatusMessage(R.string.proxy_application_aborted);
            return;
        }
        if (proxy == null) {
            appendStatusMessage(R.string.proxy_test_aborted);
            return;
        }

        cancelUrlTests();
        final int generation = mTestGeneration;
        mPreviewApplied = mProxyManager.previewSystemProxy(proxy);

        // Run async: building the temporary client and connecting must not block the UI thread.
        RxHelper.runAsync(() -> testProxyConnectionsInt(proxy, generation));
    }

    @RequiresApi(19)
    private OkHttpClient createTestClient(Proxy proxy) {
        OkHttpClient.Builder builder = new OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS);

        if (proxy == null || proxy.type() == Proxy.Type.DIRECT
                || !(proxy.address() instanceof PasswdInetSocketAddress)) {
            return builder.build();
        }

        final PasswdInetSocketAddress addr = (PasswdInetSocketAddress) proxy.address();
        final java.net.Proxy.Type type = proxy.type() == Proxy.Type.SOCKS
                ? java.net.Proxy.Type.SOCKS : java.net.Proxy.Type.HTTP;
        builder.proxy(new java.net.Proxy(type,
                InetSocketAddress.createUnresolved(addr.getHostString(), addr.getPort())));

        final String username = addr.getUsername();
        final String password = addr.getPassword();
        if (username != null && password != null) {
            builder.proxyAuthenticator((route, response) -> {
                if (response.request().header("Proxy-Authorization") != null) {
                    return null; // credentials were already rejected
                }
                return response.request().newBuilder()
                        .header("Proxy-Authorization", Credentials.basic(username, password))
                        .build();
            });
        }
        return builder.build();
    }

    @RequiresApi(19)
    private void testProxyConnectionsInt(Proxy proxy, int generation) {
        if (generation != mTestGeneration) {
            return;
        }

        String[] testUrls = mContext.getString(R.string.proxy_test_urls).split("\\r?\\n");
        // A dedicated client built with the entered proxy. The cached OkHttpManager client may
        // have been built earlier with another proxy and would test the wrong configuration.
        OkHttpClient okHttpClient = createTestClient(proxy);

        int serialNo = 0;
        for (String rawUrl : testUrls) {
            if (generation != mTestGeneration) {
                return;
            }
            String urlString = rawUrl != null ? rawUrl.trim() : "";
            if (urlString.isEmpty()) {
                continue;
            }
            final int serial = ++serialNo;
            final String testUrl = urlString;
            Request request = new Request.Builder().url(testUrl).head().build();
            mProxyTestHandler.post(() -> {
                if (generation == mTestGeneration) {
                    appendStatusMessage(R.string.proxy_test_start, serial, testUrl);
                }
            });
            final Call call = okHttpClient.newCall(request);
            synchronized (mUrlTests) {
                if (generation != mTestGeneration) {
                    call.cancel();
                    return;
                }
                mUrlTests.add(call);
            }
            call.enqueue(new Callback() {
                @Override
                public void onFailure(@NonNull Call call, @NonNull IOException e) {
                    boolean canceled = call.isCanceled();
                    mProxyTestHandler.post(() -> {
                        if (generation != mTestGeneration) {
                            return;
                        }
                        if (canceled) {
                            appendStatusMessage(R.string.proxy_test_cancelled, serial);
                        } else {
                            appendStatusMessage(R.string.proxy_test_error, serial, e);
                        }
                    });
                }

                @Override
                public void onResponse(@NonNull Call call, @NonNull Response response) {
                    try (Response ignored = response) {
                        String protocol = response.protocol().toString().toUpperCase();
                        int code = response.code();
                        String status = response.message();
                        mProxyTestHandler.post(() -> {
                            if (generation != mTestGeneration) {
                                return;
                            }
                            appendStatusMessage(R.string.proxy_test_status,
                                    serial, protocol, code, status == null || status.isEmpty() ? "OK" : status);
                        });
                    }
                }
            });
        }
    }

    private void cancelUrlTests() {
        mTestGeneration++;
        List<Call> calls;
        synchronized (mUrlTests) {
            calls = new ArrayList<>(mUrlTests);
            mUrlTests.clear();
        }
        for (Call call: calls) {
            call.cancel();
        }
    }

    @RequiresApi(api = Build.VERSION_CODES.KITKAT)
    protected void showProxyConfigDialog() {
        if (mProxyConfigDialog != null && mProxyConfigDialog.isShowing()) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(mContext, R.style.AppDialog);
        LayoutInflater inflater = LayoutInflater.from(mContext);
        View contentView = inflater.inflate(R.layout.web_proxy_dialog, null);

        KeyHelpers.fixShowKeyboard(
                contentView.findViewById(R.id.proxy_host),
                contentView.findViewById(R.id.proxy_port),
                contentView.findViewById(R.id.proxy_username),
                contentView.findViewById(R.id.proxy_password)
        );

        if (mProxyManager.getProxyType() == Proxy.Type.DIRECT) {
            ((EditText) contentView.findViewById(R.id.proxy_host)).setText("");
            ((EditText) contentView.findViewById(R.id.proxy_port)).setText("");
            ((RadioGroup) contentView.findViewById(R.id.proxy_type)).clearCheck();
        } else {
            ((EditText) contentView.findViewById(R.id.proxy_host)).setText(mProxyManager.getProxyHost());
            ((EditText) contentView.findViewById(R.id.proxy_port)).setText(String.valueOf(mProxyManager.getProxyPort()));
            ((EditText) contentView.findViewById(R.id.proxy_username)).setText(mProxyManager.getProxyUsername());
            ((EditText) contentView.findViewById(R.id.proxy_password)).setText(mProxyManager.getProxyPassword());
            int proxyTypeId = mProxyManager.getProxyType() == Proxy.Type.HTTP ? R.id.proxy_type_http : R.id.proxy_type_socks;
            ((RadioGroup) contentView.findViewById(R.id.proxy_type)).check(proxyTypeId);
        }

        mApplyProxyOnDismiss = false;
        mPreviewApplied = false;
        cancelUrlTests();

        // keep empty, will override below.
        // https://stackoverflow.com/a/15619098/5379584
        mProxyConfigDialog = builder
                .setTitle(R.string.proxy_settings_title)
                .setView(contentView)
                .setNeutralButton(R.string.proxy_test_btn, (dialog, which) -> { })
                .setPositiveButton(android.R.string.ok, (dialog, which) -> { })
                .setNegativeButton(android.R.string.cancel, (dialog, which) -> { })
                .create();

        mProxyConfigDialog.show();

        mProxyConfigDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener((view) -> {
            ((TextView) mProxyConfigDialog.findViewById(R.id.proxy_config_message)).setText("");
            Proxy proxy = null;
            try {
                proxy = validateProxyConfigFields();
            } catch (IllegalArgumentException e) { // port out of range
                Log.w(TAG, "Invalid proxy settings: %s", e.getMessage());
            }
            if (proxy == null) {
                appendStatusMessage(R.string.proxy_application_aborted);
            } else {
                Log.d(TAG, "Saving %s proxy settings", proxy.type());
                cancelUrlTests();
                mProxyManager.saveProxyInfoToPrefs(proxy, true);
                mApplyProxyOnDismiss = true;
                // Proxy applied on dismiss
                //mProxyManager.configureSystemProxy();
                mProxyConfigDialog.dismiss();
            }
        });

        mProxyConfigDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener((view) -> {
            testProxyConnections();
        });

        mProxyConfigDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener((view) -> {
            cancelUrlTests();
            mProxyConfigDialog.dismiss();
        });

        mProxyConfigDialog.setOnDismissListener(dialog -> {
            cancelUrlTests();
            mProxyTestHandler.removeCallbacksAndMessages(null);
            if (mApplyProxyOnDismiss) {
                mProxyManager.configureSystemProxy();
            } else if (mPreviewApplied) {
                // Restore the saved proxy state after an unconfirmed connection test.
                mProxyManager.configureSystemProxy();
            }
            boolean enabled = mProxyManager.isProxyEnabled();
            mApplyProxyOnDismiss = false;
            mPreviewApplied = false;
            mProxyConfigDialog = null;
            notifyStateChanged(enabled);
        });
    }
}
