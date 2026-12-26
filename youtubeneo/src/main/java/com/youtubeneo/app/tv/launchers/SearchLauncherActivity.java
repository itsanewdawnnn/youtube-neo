package com.youtubeneo.app.tv.launchers;

import android.os.Bundle;
import com.youtubeneo.app.common.app.presenters.SearchPresenter;
import com.youtubeneo.app.common.misc.MotherActivity;

public class SearchLauncherActivity extends MotherActivity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        SearchPresenter.instance(this).startSearch(null);

        finish();
    }
}
