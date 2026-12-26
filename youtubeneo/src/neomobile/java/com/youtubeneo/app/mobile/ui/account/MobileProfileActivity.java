package com.youtubeneo.app.mobile.ui.account;

import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.signature.ObjectKey;
import com.youtubeneo.googlecommon.common.helpers.YouTubeHelper;
import com.youtubeneo.mediaserviceinterfaces.oauth.Account;
import com.youtubeneo.app.common.app.presenters.YTSignInPresenter;
import com.youtubeneo.app.common.app.presenters.dialogs.AccountSelectionPresenter;
import com.youtubeneo.app.common.app.presenters.settings.AccountSettingsPresenter;
import com.youtubeneo.app.common.misc.MediaServiceManager;
import com.youtubeneo.app.mobile.ui.base.MobileActivity;
import com.youtubeneo.app.tv.R;

/**
 * E-37: dedicated Profile screen reached from the You tab header. Shows avatar, name and email,
 * and provides the account actions with the existing presenters: sign in, switch account, and
 * manage accounts/sign out. Signed-out users get the sign-in action; no new auth flow is added.
 */
public class MobileProfileActivity extends MobileActivity {
    private ImageView mAvatar;
    private TextView mName;
    private TextView mEmail;
    private View mSignIn;
    private View mSwitch;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.mobile_profile_activity);

        ((TextView) findViewById(R.id.profile_title)).setText(R.string.mobile_profile_title);
        findViewById(R.id.btn_back).setOnClickListener(v -> finish());
        mAvatar = findViewById(R.id.profile_avatar);
        mName = findViewById(R.id.profile_name);
        mEmail = findViewById(R.id.profile_email);
        mSignIn = findViewById(R.id.profile_sign_in);
        mSwitch = findViewById(R.id.profile_switch);
        mSignIn.setOnClickListener(v -> YTSignInPresenter.instance(this).start());
        mSwitch.setOnClickListener(v -> AccountSelectionPresenter.instance(this).show(true));
        findViewById(R.id.profile_manage).setOnClickListener(v ->
                AccountSettingsPresenter.instance(this).show());
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshAccount();
    }

    private void refreshAccount() {
        if (mName == null || mEmail == null || mAvatar == null) {
            return;
        }
        Account account = MediaServiceManager.instance().getSelectedAccount();
        boolean signedIn = account != null;
        mSignIn.setVisibility(signedIn ? View.GONE : View.VISIBLE);
        mSwitch.setVisibility(signedIn ? View.VISIBLE : View.GONE);
        if (signedIn) {
            mName.setText(account.getName() != null ? account.getName() : "");
            mEmail.setText(account.getEmail() != null ? account.getEmail() : "");
            String avatarUrl = account.getAvatarImageUrl();
            if (!TextUtils.isEmpty(avatarUrl)) {
                mAvatar.clearColorFilter();
                Glide.with(this)
                        .load(avatarUrl)
                        .placeholder(R.drawable.mobile_avatar_placeholder)
                        .error(R.drawable.mobile_avatar_placeholder)
                        .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
                        .signature(new ObjectKey(YouTubeHelper.getAvatarCacheKey(avatarUrl)))
                        .circleCrop()
                        .into(mAvatar);
            } else {
                showAvatarPlaceholder();
            }
        } else {
            mName.setText(R.string.yn_you_signed_out);
            mEmail.setText(R.string.yn_you_sign_in_prompt);
            showAvatarPlaceholder();
        }
    }

    private void showAvatarPlaceholder() {
        Glide.with(this).clear(mAvatar);
        mAvatar.clearColorFilter();
        mAvatar.setColorFilter(ContextCompat.getColor(this, R.color.mobile_text_secondary));
        mAvatar.setImageResource(R.drawable.ic_shorts_nav_you);
    }
}
