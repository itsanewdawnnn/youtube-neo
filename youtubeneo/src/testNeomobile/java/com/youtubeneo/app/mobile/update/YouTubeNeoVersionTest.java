package com.youtubeneo.app.mobile.update;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.youtubeneo.app.mobile.update.YouTubeNeoVersion.Channel;

import org.junit.Test;

/**
 * Unit tests for {@link YouTubeNeoVersion} — the parsing/comparison contract.
 * Pure JUnit, no Android needed.
 *
 * Run with: gradlew :youtubeneo:testNeomobileDebugUnitTest
 */
public class YouTubeNeoVersionTest {

    // ---- Parsing of the new scheme ----

    @Test
    public void parsesNewSchemeBeta() {
        YouTubeNeoVersion v = YouTubeNeoVersion.parse("v0.4.0-beta.1+neo1");
        assertEquals(0, v.getMajor());
        assertEquals(4, v.getMinor());
        assertEquals(0, v.getPatch());
        assertEquals(Channel.BETA, v.getChannel());
        assertEquals(1, v.getChannelNumber());
        assertEquals("neo1", v.getBuildMetadata());
        assertFalse(v.isLegacy());
    }

    @Test
    public void parsesNewSchemeBeta2() {
        YouTubeNeoVersion v = YouTubeNeoVersion.parse("v0.4.0-beta.2+neo1");
        assertEquals(2, v.getChannelNumber());
        assertEquals(Channel.BETA, v.getChannel());
    }

    @Test
    public void parsesNewSchemeDifferentUpstream() {
        YouTubeNeoVersion v = YouTubeNeoVersion.parse("v0.4.1-beta.1+neo2");
        assertEquals("0.4.1", v.getProductVersion());
        assertEquals("neo2", v.getBuildMetadata());
    }

    @Test
    public void parsesReleaseCandidate() {
        YouTubeNeoVersion v = YouTubeNeoVersion.parse("v1.0.0-rc.1+neo4");
        assertEquals(Channel.RC, v.getChannel());
        assertEquals(1, v.getChannelNumber());
        assertEquals("neo4", v.getBuildMetadata());
    }

    @Test
    public void parsesStableWithNoChannelSuffix() {
        YouTubeNeoVersion v = YouTubeNeoVersion.parse("v1.0.0+neo4");
        assertEquals(Channel.STABLE, v.getChannel());
        assertEquals(0, v.getChannelNumber());
        assertFalse(v.isLegacy());
    }

    @Test
    public void parsesBareReleaseVersion() {
        YouTubeNeoVersion v = YouTubeNeoVersion.parse("1.0.0");
        assertEquals("1.0.0", v.getProductVersion());
        assertEquals(Channel.STABLE, v.getChannel());
        assertFalse(v.isLegacy());
        assertNull(v.getBuildMetadata());
    }

    @Test
    public void parsesUpstreamBetaTail() {
        YouTubeNeoVersion v = YouTubeNeoVersion.parse("v0.4.3-beta.1+neo2-beta");
        assertEquals("neo2-beta", v.getBuildMetadata());
    }

    // ---- Ordering ----

    @Test
    public void alphaIsOlderThanBeta() {
        assertTrue(lt("v0.5.0-alpha.1+neo3", "v0.5.0-beta.1+neo3"));
    }

    @Test
    public void betaIsOlderThanRc() {
        assertTrue(lt("v1.0.0-beta.1+neo4", "v1.0.0-rc.1+neo4"));
    }

    @Test
    public void rcIsOlderThanStable() {
        assertTrue(lt("v1.0.0-rc.1+neo4", "v1.0.0+neo4"));
    }

    @Test
    public void beta2IsNewerThanBeta1() {
        assertTrue(lt("v0.4.0-beta.1+neo1", "v0.4.0-beta.2+neo1"));
    }

    @Test
    public void patchBumpIsNewer() {
        assertTrue(lt("v0.4.0-beta.1+neo1", "v0.4.1-beta.1+neo1"));
    }

    @Test
    public void buildMetadataDoesNotAffectPrecedence() {
        // Same product version, different build metadata -> equal precedence.
        YouTubeNeoVersion a = YouTubeNeoVersion.parse("v0.4.0-beta.1+neo1");
        YouTubeNeoVersion b = YouTubeNeoVersion.parse("v0.4.0-beta.1+neo2");
        assertEquals(0, a.compareTo(b));
    }

    @Test
    public void newerUpstreamDoesNotBeatOlderProductVersion() {
        // 0.4.1-beta.1 (older upstream) must still be newer than 0.4.0-beta.9 (newer upstream).
        assertTrue(lt("v0.4.0-beta.9+neo2", "v0.4.1-beta.1+neo1"));
    }

    // ---- Legacy migration ----

    @Test
    public void legacyTagIsRecognised() {
        YouTubeNeoVersion v = YouTubeNeoVersion.parse("31.93-mobile-1.4");
        assertTrue(v.isLegacy());
        assertEquals("31.93", v.getBuildMetadata());
        assertEquals(Channel.BETA, v.getChannel());
    }

    @Test
    public void legacyBeta1Recognised() {
        YouTubeNeoVersion v = YouTubeNeoVersion.parse("31.77-mobile-beta1");
        assertTrue(v.isLegacy());
        assertEquals("31.77", v.getBuildMetadata());
    }

    @Test
    public void legacyIsOlderThanBetaReset() {
        assertTrue(lt("31.93-mobile-1.4", "v0.4.0-beta.1+neo1"));
    }

    @Test
    public void legacyDespite10LabelStillOlderThanBetaReset() {
        assertTrue(lt("31.88-mobile-1.0", "v0.4.0-beta.1+neo1"));
    }

    // ---- Safe handling of unrelated tags ----

    @Test
    public void upstreamTvTagIsIgnored() {
        // Plain legacy version, not a YouTube Neo release.
        assertNull(YouTubeNeoVersion.parse("31.93"));
        assertNull(YouTubeNeoVersion.parse("v31.93-beta"));
    }

    @Test
    public void malformedTagsAreIgnored() {
        assertNull(YouTubeNeoVersion.parse(null));
        assertNull(YouTubeNeoVersion.parse(""));
        assertNull(YouTubeNeoVersion.parse("   "));
        assertNull(YouTubeNeoVersion.parse("not-a-version"));
        assertNull(YouTubeNeoVersion.parse("v0.4-beta.1+neo1")); // missing patch
        assertNull(YouTubeNeoVersion.parse("v0.4.0-beta+neo1"));  // missing channel number
        assertNull(YouTubeNeoVersion.parse("0.4-beta.1+neo1"));   // missing minor/patch
    }

    // ---- Channel visibility ----

    @Test
    public void stableChannelSeesStableOnly() {
        assertTrue(visible("v1.0.0+neo4", Channel.STABLE));
        assertFalse(visible("v1.0.0-rc.1+neo4", Channel.STABLE));
        assertFalse(visible("v0.4.0-beta.1+neo1", Channel.STABLE));
        assertFalse(visible("v0.5.0-alpha.1+neo3", Channel.STABLE));
    }

    @Test
    public void betaChannelSeesBetaRcStable() {
        assertTrue(visible("v0.4.0-beta.1+neo1", Channel.BETA));
        assertTrue(visible("v1.0.0-rc.1+neo4", Channel.BETA));
        assertTrue(visible("v1.0.0+neo4", Channel.BETA));
        assertFalse(visible("v0.5.0-alpha.1+neo3", Channel.BETA));
    }

    @Test
    public void alphaChannelSeesEverything() {
        assertTrue(visible("v0.5.0-alpha.1+neo3", Channel.ALPHA));
        assertTrue(visible("v0.4.0-beta.1+neo1", Channel.ALPHA));
        assertTrue(visible("v1.0.0-rc.1+neo4", Channel.ALPHA));
        assertTrue(visible("v1.0.0+neo4", Channel.ALPHA));
    }

    @Test
    public void legacyVisibleToBetaAndAlphaButNotStable() {
        assertTrue(visible("31.93-mobile-1.4", Channel.BETA));
        assertTrue(visible("31.93-mobile-1.4", Channel.ALPHA));
        assertFalse(visible("31.93-mobile-1.4", Channel.STABLE));
    }

    // ---- helpers ----

    private static boolean lt(String older, String newer) {
        return YouTubeNeoVersion.parse(older).compareTo(YouTubeNeoVersion.parse(newer)) < 0;
    }

    private static boolean visible(String tag, Channel userChannel) {
        return YouTubeNeoVersion.parse(tag).isVisibleTo(userChannel);
    }
}
