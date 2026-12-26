package com.youtubeneo.app.mobile.ui.playback;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import com.youtubeneo.sharedutils.mylogger.Log;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.models.playback.manager.PlayerUI;
import com.youtubeneo.app.common.app.presenters.PlaybackPresenter;
import com.youtubeneo.app.common.app.views.PlaybackView;
import com.youtubeneo.app.common.utils.Utils;
import com.youtubeneo.app.tv.R;

/**
 * The phone player's Share action: one Android Sharesheet for every video, Short or not, like the
 * Shorts rail button. The link is the canonical one ({@code /shorts/<id>} for a Short, otherwise
 * {@code youtu.be/<id>}); a regular video that has played past the start keeps the current time in
 * the link ({@code ?t=}), which is what the TV dialog used to offer as a separate entry.
 * neomobile-only, so shared {@code common} code stays untouched.
 */
final class MobileShareDialog {
    private static final String TAG = MobileShareDialog.class.getSimpleName();

    private MobileShareDialog() {
    }

    static void show(Context context) {
        PlaybackPresenter presenter = PlaybackPresenter.instance(context);
        Video video = presenter.getVideo();

        if (video == null || video.videoId == null) {
            // Nothing to time-stamp (e.g. no video yet): fall back to the TV dialog.
            presenter.onButtonClicked(R.id.action_share, PlayerUI.BUTTON_OFF);
            return;
        }

        PlaybackView view = presenter.getView();
        int positionSec = Utils.toSec(view != null ? view.getPositionMs() : video.getPositionMs());
        share(context, Uri.parse(shareUrl(video.videoId, video.isShorts, positionSec)));
    }

    static String shortsUrl(String videoId) {
        return "https://www.youtube.com/shorts/" + videoId;
    }

    /** Canonical link for the share sheet; the start time only applies to a regular video. */
    static String shareUrl(String videoId, boolean isShorts, int positionSec) {
        if (isShorts) {
            return shortsUrl(videoId);
        }
        return positionSec > 0
                ? "https://youtu.be/" + videoId + "?t=" + positionSec
                : "https://youtu.be/" + videoId;
    }

    private static void share(Context context, Uri url) {
        Log.d(TAG, "Sharing %s", url);
        // Standard Android Sharesheet (ACTION_SEND + EXTRA_TEXT) so the link can be opened
        // again from the receiving app.
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, url.toString());
        Intent chooser = Intent.createChooser(send, context.getString(R.string.mobile_player_share));
        chooser.addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        context.startActivity(chooser);
    }
}
