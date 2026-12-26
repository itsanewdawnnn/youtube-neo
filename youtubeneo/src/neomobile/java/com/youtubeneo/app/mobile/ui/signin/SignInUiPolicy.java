package com.youtubeneo.app.mobile.ui.signin;

/**
 * E-46: a completed phone sign-in should not pop the account picker over Home when there is only
 * one account (the service already selected it). Two or more accounts still show the picker.
 */
final class SignInUiPolicy {
    private SignInUiPolicy() {}

    static boolean shouldSuppressAccountPicker(int accountCount) {
        return accountCount <= 1;
    }
}
