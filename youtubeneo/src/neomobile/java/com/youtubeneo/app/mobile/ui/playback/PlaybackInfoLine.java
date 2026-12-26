package com.youtubeneo.app.mobile.ui.playback;

import android.text.TextUtils;

import com.youtubeneo.sharedutils.helpers.Helpers;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.mobile.ui.base.TextLinks;

/**
 * E-24: stats-line formatting extracted from {@link MobilePlaybackFragment}. Collapsed:
 * "31k views  20 hr ago  #tag". Expanded: exact view count + absolute upload date + up to three
 * hashtags, matching YouTube. Listing cards order author, views, age; metadata order is author,
 * age, views.
 */
final class PlaybackInfoLine {
    private PlaybackInfoLine() {}

    static String[] secondTitleParts(CharSequence secondTitle) {
        return Video.splitSecondTitle(secondTitle);
    }

    /** Views/date: the first non-author segment of "Author • views • date". */
    static String extractViews(Video video) {
        String second = Helpers.toString(video.getSecondTitle());
        String author = video.getAuthor();
        if (second != null) {
            for (String segment : Video.splitSecondTitle(second)) {
                if (author == null || !segment.equals(author.trim())) {
                    return segment;
                }
            }
        }
        return "";
    }

    static String format(Video video, boolean expanded, String exactViews, String uploadDate) {
        if (video == null) {
            return "";
        }
        String views = null;
        String age = null;

        String[] card = secondTitleParts(video.getSecondTitle());
        int a = card.length < 4 ? 0 : 1; // leading label (4K, Stream...) shifts the author
        if (card.length >= a + 3) {
            views = card[a + 1].trim();
            age = card[a + 2].trim();
        } else {
            String[] meta = secondTitleParts(video.getSecondTitleFull());
            int m = meta.length < 4 ? 0 : 1;
            if (meta.length >= m + 3) {
                age = meta[m + 1].trim();
                views = meta[m + 2].trim();
            }
        }
        if (views == null || views.isEmpty()) {
            views = extractViews(video);
        }

        if (expanded) {
            if (!TextUtils.isEmpty(exactViews)) views = exactViews;
            if (!TextUtils.isEmpty(uploadDate)) age = uploadDate;
        }

        StringBuilder sb = new StringBuilder();
        for (String part : new String[]{views, age, TextLinks.hashtags(video.description, expanded ? 3 : 1)}) {
            if (!TextUtils.isEmpty(part)) {
                if (sb.length() > 0) sb.append("   ");
                sb.append(part);
            }
        }
        return sb.toString();
    }
}
