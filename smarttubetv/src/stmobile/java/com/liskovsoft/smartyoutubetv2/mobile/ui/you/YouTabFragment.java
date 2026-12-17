package com.liskovsoft.smartyoutubetv2.mobile.ui.you;

import android.content.Intent;
import android.os.Bundle;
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
import com.liskovsoft.mediaserviceinterfaces.data.MediaGroup;
import com.liskovsoft.mediaserviceinterfaces.oauth.Account;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.YTSignInPresenter;
import com.liskovsoft.smartyoutubetv2.common.app.presenters.settings.AccountSettingsPresenter;
import com.liskovsoft.smartyoutubetv2.common.misc.MediaServiceManager;
import com.liskovsoft.smartyoutubetv2.mobile.offline.MobileOfflineActivity;
import com.liskovsoft.smartyoutubetv2.mobile.offline.OfflineSupport;
import com.liskovsoft.smartyoutubetv2.mobile.ui.about.MobileAboutActivity;
import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.MobileBrowseActivity;
import com.liskovsoft.smartyoutubetv2.mobile.ui.browse.MobileSettingsActivity;
import com.liskovsoft.smartyoutubetv2.tv.R;

/**
 * YouTube Neo "You" tab: profile header, shortcuts, account/settings rows and the
 * Explore rows that keep every legacy browse section reachable (Music, Gaming, News,
 * Sports, LIVE, Trending, Kids, Movies). Every row opens an existing screen or section.
 */
public class YouTabFragment extends Fragment {
    private ImageView mAvatar;
    private TextView mName;
    private TextView mEmail;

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

        view.findViewById(R.id.yn_you_header).setOnClickListener(v -> {
            if (MediaServiceManager.instance().getSelectedAccount() != null) {
                AccountSettingsPresenter.instance(getContext()).show();
            } else {
                YTSignInPresenter.instance(getContext()).start();
            }
        });

        view.findViewById(R.id.yn_shortcut_history).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_HISTORY, R.string.yn_history_title));
        view.findViewById(R.id.yn_shortcut_playlists).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_USER_PLAYLISTS, R.string.yn_playlists_title));
        view.findViewById(R.id.yn_shortcut_videos).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_MY_VIDEOS, R.string.yn_your_videos_title));
        view.findViewById(R.id.yn_shortcut_downloads).setOnClickListener(v -> openDownloads());

        view.findViewById(R.id.yn_row_notifications).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_NOTIFICATIONS, R.string.yn_notifications_title));
        view.findViewById(R.id.yn_row_subscriptions).setOnClickListener(v ->
                host().selectTab(MobileBrowseActivity.TAB_SUBSCRIPTIONS));
        view.findViewById(R.id.yn_row_settings).setOnClickListener(v ->
                MobileSettingsActivity.start(requireContext(), false));
        view.findViewById(R.id.yn_row_manage).setOnClickListener(v ->
                AccountSettingsPresenter.instance(getContext()).show());
        view.findViewById(R.id.yn_row_about).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), MobileAboutActivity.class)));

        view.findViewById(R.id.yn_row_music).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_MUSIC, R.string.yn_explore_music));
        view.findViewById(R.id.yn_row_gaming).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_GAMING, R.string.yn_explore_gaming));
        view.findViewById(R.id.yn_row_news).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_NEWS, R.string.yn_explore_news));
        view.findViewById(R.id.yn_row_sports).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_SPORTS, R.string.yn_explore_sports));
        view.findViewById(R.id.yn_row_live).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_LIVE, R.string.yn_explore_live));
        view.findViewById(R.id.yn_row_trending).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_TRENDING, R.string.yn_explore_trending));
        view.findViewById(R.id.yn_row_kids).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_KIDS_HOME, R.string.yn_explore_kids));
        view.findViewById(R.id.yn_row_movies).setOnClickListener(v ->
                openSection(MediaGroup.TYPE_MOVIES, R.string.yn_explore_movies));

        refreshAccount();
    }

    @Override
    public void onResume() {
        super.onResume();
        refreshAccount();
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
        if (mName == null || mEmail == null || mAvatar == null) {
            return;
        }
        Account account = MediaServiceManager.instance().getSelectedAccount();
        if (account != null) {
            mName.setText(account.getName());
            mEmail.setText(account.getEmail() != null ? account.getEmail() : "");
            if (account.getAvatarImageUrl() != null) {
                mAvatar.clearColorFilter();
                Glide.with(this)
                        .load(account.getAvatarImageUrl())
                        .placeholder(R.drawable.mobile_avatar_placeholder)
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
        mAvatar.setColorFilter(ContextCompat.getColor(requireContext(), R.color.mobile_text_secondary));
        mAvatar.setImageResource(R.drawable.mobile_avatar_placeholder);
    }
}
