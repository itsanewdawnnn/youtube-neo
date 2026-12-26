package com.youtubeneo.app.mobile.ui.browse;

import com.youtubeneo.app.common.app.models.data.SettingsItem;

/** A group label in the phone Settings list: shown, never tapped, not a search result. */
final class SettingsHeader extends SettingsItem {
    SettingsHeader(String title) {
        super(title, null);
    }
}
