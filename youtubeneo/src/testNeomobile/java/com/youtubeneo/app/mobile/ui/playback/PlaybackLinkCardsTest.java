package com.youtubeneo.app.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.view.View;
import android.widget.LinearLayout;

import androidx.fragment.app.Fragment;

import com.youtubeneo.mediaserviceinterfaces.MediaItemService;
import com.youtubeneo.mediaserviceinterfaces.data.MediaItemMetadata;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;

import io.reactivex.Observable;

/** E-24 / E-41 regression: link cards are built once per video and released with the view. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PlaybackLinkCardsTest {

    private static MediaItemMetadata metadata(String title) {
        return (MediaItemMetadata) Proxy.newProxyInstance(
                MediaItemMetadata.class.getClassLoader(),
                new Class<?>[]{MediaItemMetadata.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getTitle": return title;
                        case "getAuthor": return "Channel";
                        case "getSecondTitle": return "Channel \u2022 2 hr ago \u2022 views";
                        case "toString": return "metadata(" + title + ")";
                        case "hashCode": return System.identityHashCode(proxy);
                        case "equals": return proxy == args[0];
                        default: return null;
                    }
                });
    }

    @Test
    public void loadsCardsOncePerVideoAndReleasesThem() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        AtomicInteger metadataCalls = new AtomicInteger();
        MediaItemService service = (MediaItemService) Proxy.newProxyInstance(
                MediaItemService.class.getClassLoader(),
                new Class<?>[]{MediaItemService.class},
                (proxy, method, args) -> {
                    if ("getMetadataObserve".equals(method.getName())) {
                        metadataCalls.incrementAndGet();
                        String id = args[0] != null ? args[0].toString() : "?";
                        return Observable.just(metadata("Title " + id));
                    }
                    return null;
                });

        final boolean[] expanded = {true};
        PlaybackLinkCards.Host host = new PlaybackLinkCards.Host() {
            @Override public boolean isAdded() { return true; }
            @Override public Context getContext() { return activity; }
            @Override public Context getThemedContext() { return activity; }
            @Override public Fragment getFragment() { return null; }
            @Override public boolean isDescriptionExpanded() { return expanded[0]; }
            @Override public String[] secondTitleParts(CharSequence secondTitle) {
                return secondTitle == null ? new String[0] : secondTitle.toString().split(" \u2022 ");
            }
            @Override public MediaItemService getItemService() { return service; }
            @Override public void openUrl(String url) { }
        };

        LinearLayout container = new LinearLayout(activity);
        container.setId(R.id.mobile_video_link_cards);
        PlaybackLinkCards cards = new PlaybackLinkCards(host);
        cards.attach(container);

        Video video = new Video();
        video.videoId = "currentvid1";
        video.description = "See https://youtu.be/abcdefghijk and https://youtu.be/zzzzzzzzzzz and the current https://youtu.be/currentvid1";
        cards.load(video);

        assertEquals(2, container.getChildCount());
        assertEquals(2, metadataCalls.get());
        assertEquals(View.VISIBLE, container.getVisibility());

        // Same video/description: no new metadata requests, no duplicate cards.
        cards.load(video);
        assertEquals(2, metadataCalls.get());
        assertEquals(2, container.getChildCount());

        cards.release();
        assertEquals(0, container.getChildCount());
        assertNull(cards.getContainer());
    }
}
