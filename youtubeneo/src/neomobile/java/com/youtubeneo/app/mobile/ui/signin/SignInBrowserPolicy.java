package com.youtubeneo.app.mobile.ui.signin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Picks which package may open Google's sign-in activation page.
 *
 * The activation URL points at youtube.com. Android can hand such a link to the YouTube app
 * (verified app link) or to this app itself (its SplashActivity handles youtube.com VIEW
 * intents), which never reaches Google's approval page. Only real web browsers are allowed.
 */
public final class SignInBrowserPolicy {
    /** Browsers known to support Chrome Custom Tabs, in order of preference. */
    private static final List<String> PREFERRED = Collections.unmodifiableList(Arrays.asList(
            "com.android.chrome",
            "com.sec.android.app.sbrowser",
            "com.chrome.beta",
            "com.chrome.dev",
            "com.chrome.canary",
            "org.chromium.chrome",
            "com.brave.browser",
            "org.mozilla.firefox",
            "org.mozilla.firefox_beta",
            "com.microsoft.emmx",
            "com.opera.browser",
            "com.opera.mini.native",
            "com.duckduckgo.mobile.android",
            "com.vivaldi.browser",
            "org.mozilla.focus",
            "com.ecosia.android",
            "com.kiwibrowser.browser"
    ));

    /** Apps that resolve youtube.com links but are not browsers. */
    private static final List<String> BLOCKED = Collections.unmodifiableList(Arrays.asList(
            "com.google.android.youtube",
            "com.google.android.apps.youtube.music",
            "com.google.android.youtube.tv",
            "com.google.android.youtube.tvkids",
            "com.google.android.youtube.tvunplugged",
            "com.google.android.apps.youtube.kids",
            "com.google.android.apps.youtube.creator",
            "com.google.android.apps.youtube.vr",
            "com.google.android.projection.gearhead"
    ));

    private SignInBrowserPolicy() {
    }

    public static List<String> preferredPackages() {
        return new ArrayList<>(PREFERRED);
    }

    /** True when the package is a real browser: in the preferred list and not a blocked app. */
    public static boolean isAllowed(String packageName, String ownPackage) {
        if (packageName == null || packageName.isEmpty()) {
            return false;
        }
        if (packageName.equals(ownPackage) || BLOCKED.contains(packageName)) {
            return false;
        }
        return PREFERRED.contains(packageName);
    }

    /** True for apps that must never open the activation link, even if the OS offers them. */
    public static boolean isBlocked(String packageName, String ownPackage) {
        return packageName == null || packageName.isEmpty()
                || packageName.equals(ownPackage) || BLOCKED.contains(packageName);
    }

    /**
     * Chooses a browser from the packages that can handle an https VIEW intent.
     * Preferred browsers win; otherwise the first handler that is not blocked (own app,
     * YouTube apps) is used. Returns null when no usable browser exists.
     */
    public static String choose(List<String> handlerPackages, String ownPackage) {
        if (handlerPackages == null || handlerPackages.isEmpty()) {
            return null;
        }
        for (String preferred : PREFERRED) {
            if (handlerPackages.contains(preferred) && !preferred.equals(ownPackage)) {
                return preferred;
            }
        }
        for (String pkg : handlerPackages) {
            if (!isBlocked(pkg, ownPackage)) {
                return pkg;
            }
        }
        return null;
    }
}
