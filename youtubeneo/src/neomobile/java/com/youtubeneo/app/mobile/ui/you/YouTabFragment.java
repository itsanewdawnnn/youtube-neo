package com.youtubeneo.app.mobile.ui.you;

import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.signature.ObjectKey;
import com.youtubeneo.googlecommon.common.helpers.YouTubeHelper;
import com.youtubeneo.mediaserviceinterfaces.data.MediaGroup;
import com.youtubeneo.mediaserviceinterfaces.oauth.Account;
import com.youtubeneo.app.common.app.presenters.YTSignInPresenter;
import com.youtubeneo.app.common.misc.MediaServiceManager;
import com.youtubeneo.app.mobile.offline.MobileOfflineActivity;
import com.youtubeneo.app.mobile.offline.OfflineSupport;
import com.youtubeneo.app.mobile.ui.about.MobileAboutActivity;
import com.youtubeneo.app.mobile.ui.account.MobileProfileActivity;
import com.youtubeneo.app.mobile.ui.browse.MobileBrowseActivity;
import com.youtubeneo.app.mobile.ui.browse.MobileSettingsActivity;
import com.youtubeneo.app.tv.R;

/**
 * YouTube Neo "You" tab: profile header, shortcuts, account/settings rows and the
 * signed-in menu rows. Every row opens an existing screen or section. Music is reached
 * from the Home chip row; Shorts from the bottom navigation tab.
 */
public class YouTabFragment extends Fragment {
    private ImageView mAvatar;
    private TextView mName;
    private TextView mEmail;
    private final MediaServiceManager.AccountChangeListener mAccountListener = account -> {
        if (isAdded() && getActivity() != null) {
            requireActivity().runOnUiThread(this::refreshAccount);
        }
    };

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.mobile_you_row, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mAvatar = view.findViewById(R.id.yn_you_avatar);
        mName = view.findViewById(R.id.yn_you_name);
        mEmail = view.findViewById(R.id.yn_you_email);

        view.findViewById(R.id.yn_you_header).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), MobileProfileActivity.class)));

        view.findViewById(R.id.yn_shortcut_history).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_HISTORY, R.string.yn_history_title));
        view.findViewById(R.id.yn_shortcut_playlists).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_USER_PLAYLISTS, R.string.yn_playlists_title));
        view.findViewById(R.id.yn_shortcut_videos).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_MY_VIDEOS, R.string.yn_your_videos_title));
        view.findViewById(R.id.yn_shortcut_downloads).setOnClickListener(v -> openDownloads());
        view.findViewById(R.id.yn_row_downloads_guest).setOnClickListener(v -> openDownloads());

        view.findViewById(R.id.yn_row_notifications).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_NOTIFICATIONS, R.string.yn_notifications_title));
        view.findViewById(R.id.yn_row_subscriptions).setOnClickListener(v ->
                host().selectTab(MobileBrowseActivity.TAB_SUBSCRIPTIONS));
        view.findViewById(R.id.yn_row_settings).setOnClickListener(v ->
                MobileSettingsActivity.start(requireContext(), false));
        view.findViewById(R.id.yn_row_about).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), MobileAboutActivity.class)));
        view.findViewById(R.id.yn_you_empty_sign_in).setOnClickListener(v ->
                YTSignInPresenter.instance(requireContext()).start());

        MediaServiceManager.instance().addAccountListener(mAccountListener);
        refreshAccount();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshAccount();
    }

    @Override
    public void onDestroyView() {
        MediaServiceManager.instance().removeAccountListener(mAccountListener);
        super.onDestroyView();
    }

    private MobileBrowseActivity host() {
        return (MobileBrowseActivity) requireActivity();
    }

    private void openSection(int sectionId, int titleRes) {
        host().openSectionSubpage(sectionId, getString(titleRes));
    }

    private void openDownloads() {
        if (OfflineSupport.isSupported()) {
            startActivity(new Intent(requireContext(), MobileOfflineActivity.class));
        } else {
            Toast.makeText(requireContext(), R.string.yn_downloads_unsupported, Toast.LENGTH_SHORT).show();
        }
    }

    /** Re-read the selected account (called on resume, e.g. after sign-in or account switch). */
    public void refreshAccount() {
        if (!isAdded() || getView() == null || mName == null || mEmail == null || mAvatar == null) {
            return;
        }
        Account account = MediaServiceManager.instance().getSelectedAccount();
        applySignedInState(account != null);
        if (account != null) {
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

    private void applySignedInState(boolean signedIn) {
        View root = getView();
        if (root == null) {
            return;
        }
        View empty = root.findViewById(R.id.yn_you_empty);
        if (empty != null) {
            empty.setVisibility(signedIn ? View.GONE : View.VISIBLE);
        }
        View guestDownloads = root.findViewById(R.id.yn_row_downloads_guest);
        if (guestDownloads != null) {
            guestDownloads.setVisibility(signedIn ? View.GONE : View.VISIBLE);
        }
        int contentVisibility = signedIn ? View.VISIBLE : View.GONE;
        int[] contentIds = {R.id.yn_you_header, R.id.yn_you_shortcuts, R.id.yn_you_divider,
                R.id.yn_row_notifications, R.id.yn_row_subscriptions,
                R.id.yn_row_settings, R.id.yn_row_about};
        for (int id : contentIds) {
            View content = root.findViewById(id);
            if (content != null) {
                content.setVisibility(contentVisibility);
            }
        }
    }

    private void showAvatarPlaceholder() {
        Glide.with(this).clear(mAvatar);
        mAvatar.clearColorFilter();
        mAvatar.setColorFilter(ContextCompat.getColor(requireContext(), R.color.mobile_text_secondary));
        mAvatar.setImageResource(R.drawable.ic_shorts_nav_you);
    }
}
