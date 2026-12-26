package com.youtubeneo.googlecommon.service.oauth;

import org.junit.Test;

import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class YouTubeAccountTest {
    @Test
    public void mergeCopiesMissingProfileFields() throws Exception {
        YouTubeAccount target = YouTubeAccount.fromToken("token");
        YouTubeAccount origin = YouTubeAccount.fromToken("token");
        set(origin, "mName", "Alice");
        set(origin, "mImageUrl", "https://yt4.ggpht.com/avatar");
        set(origin, "mChannelName", "Alice Channel");

        target.merge(origin);

        assertEquals("Alice", target.getName());
        assertEquals("https://yt4.ggpht.com/avatar", target.getAvatarImageUrl());
        assertEquals("Alice Channel", target.getChannelName());
    }

    @Test
    public void mergeKeepsExistingProfileFields() throws Exception {
        YouTubeAccount target = YouTubeAccount.fromToken("token");
        YouTubeAccount origin = YouTubeAccount.fromToken("token");
        set(target, "mName", "Target");
        set(target, "mImageUrl", "https://yt4.ggpht.com/target");
        set(origin, "mName", "Origin");
        set(origin, "mImageUrl", "https://yt4.ggpht.com/origin");

        target.merge(origin);

        assertEquals("Target", target.getName());
        assertEquals("https://yt4.ggpht.com/target", target.getAvatarImageUrl());
    }

    @Test
    public void mergeFillsEmptyAvatarFromOrigin() throws Exception {
        YouTubeAccount target = YouTubeAccount.fromToken("token");
        YouTubeAccount origin = YouTubeAccount.fromToken("token");
        set(target, "mImageUrl", "");
        set(origin, "mImageUrl", "https://yt4.ggpht.com/avatar");

        target.merge(origin);

        assertEquals("https://yt4.ggpht.com/avatar", target.getAvatarImageUrl());
    }

    @Test
    public void fromStringFixesAvatarHost() throws Exception {
        YouTubeAccount source = YouTubeAccount.fromToken("token");
        set(source, "mName", "Alice");
        set(source, "mImageUrl", "https://yt3.ggpht.com/avatar");

        YouTubeAccount parsed = YouTubeAccount.from(source.toString());

        assertEquals("https://yt4.ggpht.com/avatar", parsed.getAvatarImageUrl());
    }

    @Test
    public void fromTokenHasNoAvatar() {
        assertNull(YouTubeAccount.fromToken("token").getAvatarImageUrl());
    }

    @Test
    public void persistedAccountRoundTripKeepsRefreshTokenAndSelection() throws Exception {
        YouTubeAccount source = YouTubeAccount.fromToken("refresh-token");
        set(source, "mId", 7);
        set(source, "mName", "Alice");
        set(source, "mEmail", "alice@example.com");
        set(source, "mPageIdToken", "page-id");

        YouTubeAccount restored = YouTubeAccount.from(source.toString());

        assertEquals("refresh-token", restored.getRefreshToken());
        assertEquals("Alice", restored.getName());
        assertEquals("alice@example.com", restored.getEmail());
        assertEquals("page-id", restored.getPageIdToken());
        assertEquals(true, restored.isSelected());
        assertEquals(7, restored.getId());
    }

    private static void set(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
