package com.youtubeneo.youtubeapi.formatbuilders.hlsbuilder;

import com.youtubeneo.mediaserviceinterfaces.data.MediaItemFormatInfo;
import com.youtubeneo.mediaserviceinterfaces.ServiceManager;
import com.youtubeneo.googlecommon.common.helpers.tests.TestHelpers;
import com.youtubeneo.sharedutils.helpers.Helpers;
import com.youtubeneo.sharedutils.prefs.GlobalPreferences;
import com.youtubeneo.youtubeapi.common.helpers.AppClient;
import com.youtubeneo.youtubeapi.service.YouTubeServiceManager;

import org.junit.Before;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import androidx.test.platform.app.InstrumentationRegistry;

public class YouTubeUrlListBuilderTest {
    private ServiceManager mService;

    @Before
    public void setUp() throws Exception {
        // Fix temp video url ban
        Thread.sleep(3_000);

        GlobalPreferences.instance(InstrumentationRegistry.getInstrumentation().getContext());
        mService = YouTubeServiceManager.instance();
        mService.invalidateCache();
    }

    @Test
    public void testThatUrlListNotEmpty() {
        testUrlList(TestHelpers.VIDEO_ID_CAPTIONS);
    }

    @Test
    public void testThatCipheredUrlListNotEmpty() {
        testUrlList(TestHelpers.VIDEO_ID_MUSIC_2);
    }

    private void testUrlList(String videoId) {
        MediaItemFormatInfo mediaItemDetails = mService.getMediaItemService().getFormatInfo(videoId);

        boolean isMusicVideo = Helpers.equals(videoId, TestHelpers.VIDEO_ID_MUSIC_2);
        boolean isTVClient = mediaItemDetails.getClientInfo() == AppClient.TV;
        assertTrue("Ciphered URL list is supported only for non-TV clients", !isMusicVideo || !isTVClient);

        List<String> urlList = mediaItemDetails.createUrlList();

        assertNotNull("Url list not empty", urlList);

        for (String url : urlList) {
            assertTrue("Video url is working. Client: " + mediaItemDetails.getClientInfo().getClientName() + " Url: "  + url, TestHelpers.urlExists(url));
        }
    }
}