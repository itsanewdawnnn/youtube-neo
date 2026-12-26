package com.youtubeneo.app.mobile.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.youtubeneo.app.mobile.update.MobileUpdateChecker.Asset;
import com.youtubeneo.app.mobile.update.MobileUpdateChecker.ReleaseInfo;
import com.youtubeneo.app.mobile.update.MobileUpdateChecker.Result;
import com.youtubeneo.app.mobile.update.MobileUpdateChecker.Status;
import com.youtubeneo.app.mobile.update.YouTubeNeoVersion.Channel;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Unit tests for the pure {@link MobileUpdateChecker#selectFrom} selection logic — release
 * discovery/ordering/channel/ABI rules, exercised
 * without any network. Run with: gradlew :youtubeneo:testNeomobileDebugUnitTest
 */
public class MobileUpdateCheckerTest {
    private static final String ABI = "arm64-v8a";

    @Test
    public void offersNewerBetaWithMatchingAbi() {
        List<ReleaseInfo> releases = Arrays.asList(
                release("v0.4.0-beta.1+neo1", true),
                release("v0.4.1-beta.1+neo1", true));
        Result r = MobileUpdateChecker.selectFrom(releases, "v0.4.0-beta.1+neo1", ABI, Channel.BETA);
        assertEquals(Status.UPDATE_AVAILABLE, r.status);
        assertEquals("v0.4.1-beta.1+neo1", r.latestTag);
        assertNotNull(r.assetUrl);
        assertTrue(r.assetUrl.contains("arm64-v8a"));
    }

    @Test
    public void reportsUpToDateWhenCurrentIsLatest() {
        List<ReleaseInfo> releases = Collections.singletonList(release("v0.4.0-beta.1+neo1", true));
        Result r = MobileUpdateChecker.selectFrom(releases, "v0.4.0-beta.1+neo1", ABI, Channel.BETA);
        assertEquals(Status.UP_TO_DATE, r.status);
    }

    @Test
    public void betaUserDoesNotSeeAlpha() {
        List<ReleaseInfo> releases = Arrays.asList(
                release("v0.4.0-beta.1+neo1", true),
                release("v0.5.0-alpha.1+neo3", true));
        Result r = MobileUpdateChecker.selectFrom(releases, "v0.4.0-beta.1+neo1", ABI, Channel.BETA);
        // The only newer release is an alpha, hidden from beta users -> nothing to offer.
        assertEquals(Status.UP_TO_DATE, r.status);
    }

    @Test
    public void alphaUserSeesAlpha() {
        List<ReleaseInfo> releases = Arrays.asList(
                release("v0.4.0-beta.1+neo1", true),
                release("v0.5.0-alpha.1+neo3", true));
        Result r = MobileUpdateChecker.selectFrom(releases, "v0.4.0-beta.1+neo1", ABI, Channel.ALPHA);
        assertEquals(Status.UPDATE_AVAILABLE, r.status);
        assertEquals("v0.5.0-alpha.1+neo3", r.latestTag);
    }

    @Test
    public void legacyCurrentBuildIsOfferedTheBetaReset() {
        // A user still on the legacy 31.93-mobile-1.4 build should be offered the beta reset.
        List<ReleaseInfo> releases = Collections.singletonList(release("v0.4.0-beta.1+neo1", true));
        Result r = MobileUpdateChecker.selectFrom(releases, "31.93-mobile-1.4", ABI, Channel.BETA);
        assertEquals(Status.UPDATE_AVAILABLE, r.status);
        assertEquals("v0.4.0-beta.1+neo1", r.latestTag);
    }

    @Test
    public void ignoresUpstreamAndMalformedTags() {
        List<ReleaseInfo> releases = Arrays.asList(
                release("31.94", false),          // legacy TV release
                release("not-a-release", false),  // malformed
                release("v0.4.1-beta.1+neo1", true));
        Result r = MobileUpdateChecker.selectFrom(releases, "v0.4.0-beta.1+neo1", ABI, Channel.BETA);
        assertEquals(Status.UPDATE_AVAILABLE, r.status);
        assertEquals("v0.4.1-beta.1+neo1", r.latestTag);
    }

    @Test
    public void noUpdateWhenProductVersionOlderDespiteNewerUpstream() {
        // Latest available has a newer build metadata but an OLDER product version.
        List<ReleaseInfo> releases = Collections.singletonList(release("v0.4.0-beta.9+neo2", true));
        Result r = MobileUpdateChecker.selectFrom(releases, "v0.4.1-beta.1+neo1", ABI, Channel.BETA);
        assertEquals(Status.UP_TO_DATE, r.status);
    }

    @Test
    public void noCompatibleAssetWhenAbiMissing() {
        ReleaseInfo onlyX86 = new ReleaseInfo("v0.4.1-beta.1+neo1", true,
                "https://github.com/itsanewdawnnn/youtube-neo/releases/tag/x",
                Collections.singletonList(new Asset("YouTube Neo-v0.4.1-beta.1-neo1-x86.apk", "http://x/x86.apk")));
        Result r = MobileUpdateChecker.selectFrom(
                Collections.singletonList(onlyX86), "v0.4.0-beta.1+neo1", ABI, Channel.BETA);
        assertEquals(Status.NO_COMPATIBLE_ASSET, r.status);
        assertNotNull(r.releaseUrl);
    }

    @Test
    public void parsesGitHubReleasesJson() {
        String json = "[{\"tag_name\":\"v0.4.1-beta.1+neo1\",\"prerelease\":true,"
                + "\"html_url\":\"https://github.com/itsanewdawnnn/youtube-neo/releases/tag/v0.4.1\","
                + "\"assets\":[{\"name\":\"YouTube Neo-v0.4.1-beta.1-neo1-arm64-v8a.apk\","
                + "\"browser_download_url\":\"http://x/arm64.apk\"}]}]";
        List<ReleaseInfo> releases = MobileUpdateChecker.parseReleases(json);
        assertEquals(1, releases.size());
        assertEquals("v0.4.1-beta.1+neo1", releases.get(0).tag);
        assertEquals(1, releases.get(0).assets.size());
    }

    @Test
    public void parseReleasesToleratesGarbage() {
        // A GitHub error object (not an array) must yield no releases, not a crash.
        assertTrue(MobileUpdateChecker.parseReleases("{\"message\":\"Not Found\"}").isEmpty());
        assertTrue(MobileUpdateChecker.parseReleases(null).isEmpty());
        assertTrue(MobileUpdateChecker.parseReleases("garbage").isEmpty());
    }

    // ---- helpers ----

    /** A release carrying universal + arm64 + armeabi APK assets named per the doc convention. */
    @Test
    public void findsInstalledReleaseIgnoringLegacyBase() {
        List<ReleaseInfo> releases = Arrays.asList(
                release("v0.6.1-beta.1+neo5", false),
                release("v0.7.0-beta.1+neo5", false),
                release("v0.8.0-beta.1+neo6", false));
        Result r = MobileUpdateChecker.selectFrom(releases, "v0.7.0-beta.1+neo5", ABI, Channel.BETA);
        assertEquals(Status.UPDATE_AVAILABLE, r.status);
        assertNotNull(r.installedRelease);
        assertEquals("v0.7.0-beta.1+neo5", r.installedRelease.tag);
    }

    @Test
    public void noInstalledReleaseForUnreleasedBuild() {
        List<ReleaseInfo> releases = Collections.singletonList(release("v0.7.0-beta.1+neo5", false));
        Result r = MobileUpdateChecker.selectFrom(releases, "v0.7.1-beta.1+neo5", ABI, Channel.BETA);
        assertEquals(Status.UP_TO_DATE, r.status);
        assertEquals(null, r.installedRelease);
    }

    private static ReleaseInfo release(String tag, boolean prerelease) {
        String base = "YouTube Neo-" + tag.replace('+', '-');
        List<Asset> assets = new ArrayList<>();
        assets.add(new Asset(base + "-universal.apk", "http://x/" + tag + "/universal.apk"));
        assets.add(new Asset(base + "-arm64-v8a.apk", "http://x/" + tag + "/arm64-v8a.apk"));
        assets.add(new Asset(base + "-armeabi-v7a.apk", "http://x/" + tag + "/armeabi-v7a.apk"));
        return new ReleaseInfo(tag, prerelease,
                "https://github.com/itsanewdawnnn/youtube-neo/releases/tag/" + tag, assets);
    }
}
