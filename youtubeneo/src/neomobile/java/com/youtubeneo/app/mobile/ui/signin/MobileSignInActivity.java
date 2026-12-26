package com.youtubeneo.app.mobile.ui.signin;

import android.os.Bundle;

import androidx.annotation.Nullable;

import com.youtubeneo.app.mobile.ui.base.MobileActivity;
import com.youtubeneo.app.tv.R;

/**
 * Host for the native portrait sign-in screen. Replaces the TV Leanback SignInActivity
 * for the neomobile flavor (wired in MobileApplication).
 */
public class MobileSignInActivity extends MobileActivity {
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.mobile_signin_activity);

        // Visible way out of the waiting screen. finish() destroys the fragment, whose onDestroy
        // cancels the device-code poll, so closing never leaves a hidden sign-in running.
        findViewById(R.id.signin_close).setOnClickListener(v -> finish());

        if (getSupportFragmentManager().findFragmentById(R.id.mobile_signin_root) == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.mobile_signin_root, new MobileSignInFragment())
                    .commit();
        }
    }
}
