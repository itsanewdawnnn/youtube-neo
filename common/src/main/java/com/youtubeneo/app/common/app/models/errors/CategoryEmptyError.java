package com.youtubeneo.app.common.app.models.errors;

import android.content.Context;

import androidx.annotation.Nullable;

import com.youtubeneo.sharedutils.helpers.Helpers;
import com.youtubeneo.app.common.R;
import com.youtubeneo.app.common.app.presenters.YTSignInPresenter;

public class CategoryEmptyError implements ErrorFragmentData {
    private final Context mContext;
    private final Throwable mError;

    public CategoryEmptyError(Context context, @Nullable Throwable error) {
        mContext = context;
        mError = error;
    }

    public boolean hasError() {
        return mError != null;
    }

    @Override
    public void onAction() {
        YTSignInPresenter.instance(mContext).start();
    }

    @Override
    public String getMessage() {
        return mContext.getString(R.string.msg_cant_load_content);
    }

    @Override
    public String getActionText() {
        return mError != null && Helpers.startsWith(mError.getMessage(), "AuthError") ? mContext.getString(R.string.action_signin) : null;
    }
}
