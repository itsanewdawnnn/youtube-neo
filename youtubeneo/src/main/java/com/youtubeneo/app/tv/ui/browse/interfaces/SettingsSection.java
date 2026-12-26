package com.youtubeneo.app.tv.ui.browse.interfaces;

import com.youtubeneo.app.common.app.models.data.SettingsGroup;

public interface SettingsSection extends Section {
    void update(SettingsGroup items);
}
