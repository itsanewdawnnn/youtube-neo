package com.youtubeneo.app.mobile.ui.playback;

import android.content.Context;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.fragment.app.Fragment;

import com.bumptech.glide.Glide;
import com.youtubeneo.mediaserviceinterfaces.MediaItemService;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItemMetadata;
import com.youtubeneo.sharedutils.rx.RxHelper;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.mobile.ui.base.TextLinks;
import com.youtubeneo.app.tv.R;

import java.util.ArrayList;
import java.util.List;

import io.reactivex.disposables.Disposable;

/**
 * E-24: description link cards controller extracted from {@link MobilePlaybackFragment}.
 * Owns the card container, the per-video request key and the in-flight metadata subscriptions so
 * the player fragment only has to call {@link #load(Video)} and {@link #release()}.
 */
final class PlaybackLinkCards {
    interface Host {
        boolean isAdded();

        Context getContext();

        Context getThemedContext();

        Fragment getFragment();

        boolean isDescriptionExpanded();

        String[] secondTitleParts(CharSequence secondTitle);

        MediaItemService getItemService();

        void openUrl(String url);
    }

    private final Host mHost;
    private final List<Disposable> mActions = new ArrayList<>();
    private LinearLayout mContainer;
    private String mKey;

    PlaybackLinkCards(Host host) {
        mHost = host;
    }

    /** Called whenever the player views are (re)created. */
    void attach(LinearLayout container) {
        mContainer = container;
        if (mContainer != null) {
            mContainer.removeAllViews();
            mContainer.setVisibility(View.GONE);
        }
        mKey = null;
    }

    LinearLayout getContainer() {
        return mContainer;
    }

    void load(Video video) {
        LinearLayout container = mContainer;
        if (container == null || video == null) {
            return;
        }
        String key = video.videoId + "|" + (video.description != null ? video.description.hashCode() : 0);
        if (key.equals(mKey)) {
            return;
        }
        mKey = key;
        disposeActions();
        container.removeAllViews();
        container.setVisibility(View.GONE);

        MediaItemService itemService = mHost.getItemService();
        if (itemService == null) {
            return;
        }
        for (String[] link : TextLinks.youtubeVideoLinks(video.description, 3)) {
            if (TextUtils.equals(link[1], video.videoId)) {
                continue; // link to the video being watched
            }
            final String url = link[0];
            final String id = link[1];
            final String forKey = key;
            mActions.add(RxHelper.execute(itemService.getMetadataObserve(id, null, -1, null),
                    (MediaItemMetadata md) -> addCard(container, forKey, url, id, md),
                    error -> {}));
        }
    }

    private void addCard(LinearLayout container, String forKey, String url, String id,
                         MediaItemMetadata md) {
        if (!mHost.isAdded() || container != mContainer || !forKey.equals(mKey)
                || md == null || TextUtils.isEmpty(md.getTitle())) {
            return;
        }
        Context context = mHost.getContext();
        Context themed = mHost.getThemedContext();
        if (context == null) {
            return;
        }
        // After a view recreation this callback belongs to the old container and is stale.

        View card = LayoutInflater.from(themed != null ? themed : context)
                .inflate(R.layout.mobile_link_card, container, false);
        ((TextView) card.findViewById(R.id.link_card_title)).setText(md.getTitle());
        String[] parts = mHost.secondTitleParts(md.getSecondTitle());
        String age = parts.length >= 3 ? parts[1].trim() : null;
        StringBuilder sub = new StringBuilder("YouTube");
        if (!TextUtils.isEmpty(md.getAuthor())) sub.append(" \u2022 ").append(md.getAuthor());
        if (!TextUtils.isEmpty(age)) sub.append(" \u2022 ").append(age);
        ((TextView) card.findViewById(R.id.link_card_sub)).setText(sub);
        Fragment fragment = mHost.getFragment();
        if (fragment != null) {
            Glide.with(fragment)
                    .load("https://i.ytimg.com/vi/" + id + "/mqdefault.jpg")
                    .into((ImageView) card.findViewById(R.id.link_card_thumb));
        }
        card.setOnClickListener(v -> mHost.openUrl(url));
        container.addView(card);
        container.setVisibility(mHost.isDescriptionExpanded() ? View.VISIBLE : View.GONE);
    }

    /** View destroyed: stop pending lookups and drop view references. */
    void release() {
        disposeActions();
        mKey = null;
        if (mContainer != null) {
            mContainer.removeAllViews();
            mContainer = null;
        }
    }

    private void disposeActions() {
        for (Disposable action : mActions) {
            if (action != null && !action.isDisposed()) {
                action.dispose();
            }
        }
        mActions.clear();
    }
}
