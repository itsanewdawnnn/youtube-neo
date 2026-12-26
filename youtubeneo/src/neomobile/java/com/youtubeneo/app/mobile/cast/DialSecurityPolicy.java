package com.youtubeneo.app.mobile.cast;

import java.net.InetAddress;
import java.net.URL;

/**
 * E-19 defense-in-depth for DIAL: the phone only needs to speak HTTP to a TV on the local
 * network. SSDP replies and TV headers are untrusted input, so every URL fetched or launched by
 * the Cast stack must use HTTP(S) and resolve only to a private, link-local or loopback address.
 * Public hosts stay blocked even though the app's base network policy still permits cleartext for
 * dynamic LAN DIAL/proxy endpoints.
 */
final class DialSecurityPolicy {
    private DialSecurityPolicy() {}

    static boolean isLocalAddress(InetAddress address) {
        if (address == null || address.isAnyLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        if (address.isLoopbackAddress() || address.isLinkLocalAddress() || address.isSiteLocalAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes != null && bytes.length == 16) {
            // IPv6 unique local addresses fc00::/7.
            if ((bytes[0] & 0xfe) == 0xfc) {
                return true;
            }
            // IPv4-mapped ::ffff:a.b.c.d.
            boolean mapped = true;
            for (int i = 0; i < 10; i++) {
                if (bytes[i] != 0) {
                    mapped = false;
                    break;
                }
            }
            if (mapped && (bytes[10] & 0xff) == 0xff && (bytes[11] & 0xff) == 0xff) {
                try {
                    return isLocalAddress(InetAddress.getByAddress(
                            new byte[]{bytes[12], bytes[13], bytes[14], bytes[15]}));
                } catch (Exception ignored) {
                    return false;
                }
            }
        }
        return false;
    }

    /** True only for http(s) URLs without userinfo whose host resolves entirely to local addresses. */
    static boolean isLocalHttpUrl(String raw) {
        if (raw == null || raw.isEmpty()) {
            return false;
        }
        try {
            URL url = new URL(raw);
            String protocol = url.getProtocol();
            if (!"http".equalsIgnoreCase(protocol) && !"https".equalsIgnoreCase(protocol)) {
                return false;
            }
            if (url.getUserInfo() != null) {
                return false;
            }
            String host = url.getHost();
            if (host == null || host.isEmpty()) {
                return false;
            }
            if (host.startsWith("[") && host.endsWith("]")) {
                host = host.substring(1, host.length() - 1);
            }
            InetAddress[] addresses = InetAddress.getAllByName(host);
            if (addresses == null || addresses.length == 0) {
                return false;
            }
            for (InetAddress address : addresses) {
                if (!isLocalAddress(address)) {
                    return false;
                }
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
