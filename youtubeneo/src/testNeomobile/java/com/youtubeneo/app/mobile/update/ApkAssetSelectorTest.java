package com.youtubeneo.app.mobile.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Unit tests for {@link ApkAssetSelector}. Run with:
 * gradlew :youtubeneo:testNeomobileDebugUnitTest
 */
public class ApkAssetSelectorTest {

    private static final List<String> FULL_SET = Arrays.asList(
            "YouTube Neo-v0.4.0-beta.1-neo1-universal.apk",
            "YouTube Neo-v0.4.0-beta.1-neo1-arm64-v8a.apk",
            "YouTube Neo-v0.4.0-beta.1-neo1-armeabi-v7a.apk",
            "YouTube Neo-v0.4.0-beta.1-neo1-x86.apk");

    @Test
    public void picksExactAbiWhenPresent() {
        assertEquals("YouTube Neo-v0.4.0-beta.1-neo1-arm64-v8a.apk",
                ApkAssetSelector.select(FULL_SET, "arm64-v8a"));
        assertEquals("YouTube Neo-v0.4.0-beta.1-neo1-armeabi-v7a.apk",
                ApkAssetSelector.select(FULL_SET, "armeabi-v7a"));
        assertEquals("YouTube Neo-v0.4.0-beta.1-neo1-x86.apk",
                ApkAssetSelector.select(FULL_SET, "x86"));
    }

    @Test
    public void fallsBackToUniversalWhenNoExactAbi() {
        List<String> noArm64 = Arrays.asList(
                "YouTube Neo-v0.4.0-beta.1-neo1-universal.apk",
                "YouTube Neo-v0.4.0-beta.1-neo1-armeabi-v7a.apk");
        assertEquals("YouTube Neo-v0.4.0-beta.1-neo1-universal.apk",
                ApkAssetSelector.select(noArm64, "arm64-v8a"));
    }

    @Test
    public void prefersExactAbiOverUniversal() {
        // Universal is listed first, but the exact ABI must still win.
        assertEquals("YouTube Neo-v0.4.0-beta.1-neo1-arm64-v8a.apk",
                ApkAssetSelector.select(FULL_SET, "arm64-v8a"));
    }

    @Test
    public void returnsNullWhenNoCompatibleAsset() {
        List<String> onlyX86 = Collections.singletonList(
                "YouTube Neo-v0.4.0-beta.1-neo1-x86.apk");
        assertNull(ApkAssetSelector.select(onlyX86, "arm64-v8a"));
    }

    @Test
    public void returnsNullForEmptyOrNullInput() {
        assertNull(ApkAssetSelector.select(null, "arm64-v8a"));
        assertNull(ApkAssetSelector.select(Collections.emptyList(), "arm64-v8a"));
    }

    @Test
    public void ignoresNonApkEntries() {
        List<String> withNoise = Arrays.asList(
                "YouTube Neo-v0.4.0-beta.1-neo1.json",
                "checksums.txt",
                "YouTube Neo-v0.4.0-beta.1-neo1-arm64-v8a.apk");
        assertEquals("YouTube Neo-v0.4.0-beta.1-neo1-arm64-v8a.apk",
                ApkAssetSelector.select(withNoise, "arm64-v8a"));
    }

    @Test
    public void x86_64DoesNotMatchX86() {
        assertEquals("x86_64", ApkAssetSelector.abiOf("YouTube Neo-v0.4.0-beta.1-neo1-x86_64.apk"));
        assertEquals("x86", ApkAssetSelector.abiOf("YouTube Neo-v0.4.0-beta.1-neo1-x86.apk"));
    }
}
