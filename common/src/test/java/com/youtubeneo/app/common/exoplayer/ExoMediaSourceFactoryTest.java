package com.youtubeneo.app.common.exoplayer;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.app.Application;

import com.google.android.exoplayer2.source.MediaSource;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class ExoMediaSourceFactoryTest {
    @Test
    public void emptyUrlListReturnsNull() {
        ExoMediaSourceFactory factory = new ExoMediaSourceFactory(RuntimeEnvironment.getApplication());

        assertNull(factory.fromUrlList(null));
        assertNull(factory.fromUrlList(Collections.emptyList()));
        assertNull(factory.fromUrlList(Collections.singletonList(null)));
    }

    @Test
    public void urlListBuildsSourceForFirstUrl() {
        ExoMediaSourceFactory factory = new ExoMediaSourceFactory(RuntimeEnvironment.getApplication());

        MediaSource source = factory.fromUrlList(Arrays.asList(
                "https://example.com/first.mp4",
                "https://example.com/second.mp4"));

        assertNotNull(source);
    }
}
