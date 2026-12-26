package com.youtubeneo.app.mobile.update;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses and compares YouTube Neo release identifiers.
 *
 * <p>New scheme:
 * <pre>[v]&lt;major&gt;.&lt;minor&gt;.&lt;patch&gt;[-&lt;channel&gt;.&lt;n&gt;][+&lt;metadata&gt;]</pre>
 * e.g. {@code 1.0.0}, {@code v1.1.0-beta.1}.
 *
 * <p>Legacy scheme:
 * <pre>&lt;base&gt;-mobile-&lt;suffix&gt;</pre>
 * e.g. {@code 31.93-mobile-1.4}, {@code 31.77-mobile-beta1}.
 *
 * <p>The YouTube Neo product version (major/minor/patch + channel) is the ordering value.
 * Optional build metadata is for display/diagnostics only and
 * never affects precedence. Legacy releases always sort older than any new-scheme release.
 *
 * <p>{@link #parse(String)} returns {@code null} for anything that is not a YouTube Neo release
 * (e.g. a plain TV tag such as {@code 31.93}) or is malformed, so callers can
 * safely ignore it rather than crash.
 *
 * <p>Pure Java, no Android dependencies — unit-testable in isolation.
 */
public final class YouTubeNeoVersion implements Comparable<YouTubeNeoVersion> {
    /** Release channel, ordered least to most stable: alpha &lt; beta &lt; rc &lt; stable. */
    public enum Channel {
        ALPHA(0, "alpha"),
        BETA(1, "beta"),
        RC(2, "rc"),
        STABLE(3, "stable");

        public final int rank;
        public final String id;

        Channel(int rank, String id) {
            this.rank = rank;
            this.id = id;
        }

        public static Channel fromId(String id) {
            if (id != null) {
                for (Channel c : values()) {
                    if (c.id.equalsIgnoreCase(id)) {
                        return c;
                    }
                }
            }
            return STABLE;
        }
    }

    // 1.0.0 / v1.0.0-beta.1+neo1 — leading v and channel suffix are optional (absent => stable).
    private static final Pattern NEW_SCHEME = Pattern.compile(
            "^v?(\\d+)\\.(\\d+)\\.(\\d+)(?:-(alpha|beta|rc)\\.(\\d+))?(?:\\+([A-Za-z0-9][A-Za-z0-9.-]*))?$");
    // 31.93-mobile-1.4 / 31.77-mobile-beta1
    private static final Pattern LEGACY_SCHEME = Pattern.compile(
            "^(\\d+\\.\\d+)-mobile-(.+)$");

    private final int major;
    private final int minor;
    private final int patch;
    private final Channel channel;
    private final int channelNumber; // N in "beta.N"; 0 for stable / legacy
    private final String buildMetadata; // optional metadata only, never compared
    private final boolean legacy;
    private final String raw;

    private YouTubeNeoVersion(int major, int minor, int patch, Channel channel, int channelNumber,
                              String buildMetadata, boolean legacy, String raw) {
        this.major = major;
        this.minor = minor;
        this.patch = patch;
        this.channel = channel;
        this.channelNumber = channelNumber;
        this.buildMetadata = buildMetadata;
        this.legacy = legacy;
        this.raw = raw;
    }

    /**
     * @return a parsed version, or {@code null} if {@code tag} is not a recognisable YouTube Neo
     *         release (legacy-only or malformed tags return null and must be ignored).
     */
    public static YouTubeNeoVersion parse(String tag) {
        if (tag == null) {
            return null;
        }
        String t = tag.trim();
        if (t.isEmpty()) {
            return null;
        }

        Matcher m = NEW_SCHEME.matcher(t);
        if (m.matches()) {
            int major = Integer.parseInt(m.group(1));
            int minor = Integer.parseInt(m.group(2));
            int patch = Integer.parseInt(m.group(3));
            String channelId = m.group(4); // null => stable
            Channel channel = channelId == null ? Channel.STABLE : Channel.fromId(channelId);
            int channelNumber = channelId == null ? 0 : Integer.parseInt(m.group(5));
            String metadata = m.group(6);
            return new YouTubeNeoVersion(major, minor, patch, channel, channelNumber, metadata, false, t);
        }

        Matcher lm = LEGACY_SCHEME.matcher(t);
        if (lm.matches()) {
            String legacyVersion = lm.group(1); // e.g. "31.93"
            // Every legacy "<x>-mobile-*" release was beta-quality regardless of any 1.x label.
            return new YouTubeNeoVersion(0, 0, 0, Channel.BETA, 0, legacyVersion, true, t);
        }

        return null; // not a YouTube Neo release / malformed -> ignore safely
    }

    public int getMajor() {
        return major;
    }

    public int getMinor() {
        return minor;
    }

    public int getPatch() {
        return patch;
    }

    public Channel getChannel() {
        return channel;
    }

    public int getChannelNumber() {
        return channelNumber;
    }

    /** Optional build metadata, e.g. {@code "neo1"}. Metadata only — for display/diagnostics. */
    public String getBuildMetadata() {
        return buildMetadata;
    }

    public boolean isLegacy() {
        return legacy;
    }

    public String getRaw() {
        return raw;
    }

    /** Product version without channel or build metadata, e.g. {@code "0.4.0"}. */
    public String getProductVersion() {
        return major + "." + minor + "." + patch;
    }

    /**
     * Channel visibility: a user on {@code userChannel} sees this release if it is at least as
     * stable as their channel allows.
     * <ul>
     *   <li>stable: stable only</li>
     *   <li>beta: beta, rc, stable</li>
     *   <li>rc: rc, stable</li>
     *   <li>alpha: everything</li>
     * </ul>
     */
    public boolean isVisibleTo(Channel userChannel) {
        if (userChannel == null) {
            return false;
        }
        switch (userChannel) {
            case STABLE:
                return channel == Channel.STABLE;
            case RC:
                return channel.rank >= Channel.RC.rank;
            case BETA:
                return channel.rank >= Channel.BETA.rank;
            case ALPHA:
            default:
                return true;
        }
    }

    @Override
    public int compareTo(YouTubeNeoVersion o) {
        // Legacy releases are always older than any new-scheme release.
        if (this.legacy != o.legacy) {
            return this.legacy ? -1 : 1;
        }
        if (this.legacy) {
            // Both legacy: best-effort ordering by legacy base then raw suffix. Not load-bearing
            // (versionCode drives Android install ordering); only needs legacy < new-scheme.
            int c = compareMetadata(this.buildMetadata, o.buildMetadata);
            return c != 0 ? c : this.raw.compareTo(o.raw);
        }
        // Both new-scheme: compare YouTube Neo product version only. metadata is
        // build metadata and MUST NOT affect precedence.
        int c = Integer.compare(major, o.major);
        if (c != 0) {
            return c;
        }
        c = Integer.compare(minor, o.minor);
        if (c != 0) {
            return c;
        }
        c = Integer.compare(patch, o.patch);
        if (c != 0) {
            return c;
        }
        c = Integer.compare(channel.rank, o.channel.rank);
        if (c != 0) {
            return c;
        }
        return Integer.compare(channelNumber, o.channelNumber);
    }

    private static int compareMetadata(String a, String b) {
        if (a == null && b == null) {
            return 0;
        }
        if (a == null) {
            return -1;
        }
        if (b == null) {
            return 1;
        }
        String[] pa = a.split("[.-]");
        String[] pb = b.split("[.-]");
        int n = Math.min(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            try {
                int c = Integer.compare(Integer.parseInt(pa[i]), Integer.parseInt(pb[i]));
                if (c != 0) {
                    return c;
                }
            } catch (NumberFormatException e) {
                int c = pa[i].compareTo(pb[i]);
                if (c != 0) {
                    return c;
                }
            }
        }
        return Integer.compare(pa.length, pb.length);
    }

    @Override
    public String toString() {
        return raw;
    }
}
