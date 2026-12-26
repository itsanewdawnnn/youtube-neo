package com.youtubeneo.app.mobile.ui.search;

import android.os.Bundle;

import androidx.annotation.Nullable;

import com.youtubeneo.app.mobile.ui.base.MobileActivity;
import com.youtubeneo.app.tv.R;

/**
 * Host for the native portrait Search screen. Replaces the TV SearchTagsActivity for the
 * neomobile flavor (wired in {@link com.youtubeneo.app.mobile.ui.main.MobileApplication}).
 */
public class MobileSearchActivity extends MobileActivity {
    @Override
    protected boolean hostsMiniPlayer() {
        return true;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.mobile_search_activity);

        if (getSupportFragmentManager().findFragmentById(R.id.mobile_search_root) == null) {
            getSupportFragmentManager().beginTransaction()
                    .replace(R.id.mobile_search_root, new MobileSearchFragment())
                    .commit();
        }
    }
}
