package com.youtubeneo.app.common.app.presenters.dialogs.menu.providers.channelgroup;

import android.content.Context;
import android.net.Uri;

import androidx.annotation.NonNull;

import com.youtubeneo.mediaserviceinterfaces.data.ItemGroup;
import com.youtubeneo.sharedutils.helpers.Helpers;
import com.youtubeneo.sharedutils.helpers.MessageHelpers;
import com.youtubeneo.sharedutils.rx.RxHelper;
import com.youtubeneo.app.common.R;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.models.playback.ui.OptionItem;
import com.youtubeneo.app.common.app.models.playback.ui.UiOptionItem;
import com.youtubeneo.app.common.app.presenters.AppDialogPresenter;
import com.youtubeneo.app.common.app.presenters.BrowsePresenter;
import com.youtubeneo.app.common.app.presenters.dialogs.menu.VideoMenuPresenter.VideoMenuCallback;
import com.youtubeneo.app.common.app.presenters.dialogs.menu.providers.ContextMenuProvider;
import com.youtubeneo.app.common.misc.MediaServiceManager;
import com.youtubeneo.app.common.utils.SimpleEditDialog;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ChannelGroupMenuProvider extends ContextMenuProvider {
    private final ChannelGroupServiceWrapper mService;

    public ChannelGroupMenuProvider(@NonNull Context context, int idx) {
        super(context, idx);
        mService = ChannelGroupServiceWrapper.instance(context);
    }

    @Override
    public int getTitleResId() {
        return R.string.add_to_subscriptions_group;
    }

    @Override
    public void onClicked(Video item, VideoMenuCallback callback) {
        showGroupDialogAndFetchChannel(item, callback);
    }

    @Override
    public boolean isEnabled(Video item) {
        return item != null && (item.channelId != null || item.videoId != null);
    }

    @Override
    public int getMenuType() {
        return MENU_TYPE_VIDEO;
    }

    private void showGroupDialogAndFetchChannel(Video item, VideoMenuCallback callback) {
        if (item.hasChannel()) {
            showGroupDialog(item, callback);
        } else {
            MessageHelpers.showMessage(getContext(), R.string.wait_data_loading);

            MediaServiceManager.instance().loadMetadata(item, metadata -> {
                item.sync(metadata);
                showGroupDialog(item, callback);
            });
        }
    }

    private void showGroupDialog(Video item, VideoMenuCallback callback) {
        if (item == null || item.channelId == null) {
            return;
        }

        AppDialogPresenter dialogPresenter = AppDialogPresenter.instance(getContext());

        List<ItemGroup> groups = mService.getChannelGroups();

        List<OptionItem> options = new ArrayList<>();

        // Create new group or enter url
        String editDialogTitle = getContext().getString(R.string.new_subscriptions_group);
        options.add(UiOptionItem.from(editDialogTitle, optionItem -> {
            dialogPresenter.closeDialog();
            SimpleEditDialog.show(getContext(), editDialogTitle,
                    null,
                    newValue -> {
                        if (mService.findChannelGroupByTitle(newValue) != null) {
                            return false;
                        }

                        if (Helpers.contains(newValue, "/") && !Helpers.startsWith(newValue, "http")) {
                            newValue = String.format("https://%s", newValue);
                        }

                        if (Helpers.startsWith(newValue, "http")) {
                            RxHelper.execute(mService.importGroupsObserve(Uri.parse(newValue)), this::pinGroups,
                                    error -> MessageHelpers.showLongMessage(getContext(), error.getMessage()));
                        } else {
                            ItemGroup group = mService.createChannelGroup(newValue, null,
                                    Collections.singletonList(mService.createChannel(item.getAuthor(), item.cardImageUrl, item.channelId)));
                            mService.addChannelGroup(group);
                            BrowsePresenter.instance(getContext()).pinItem(Video.from(group));
                            MessageHelpers.showMessage(getContext(), getContext().getString(R.string.pinned_to_sidebar));
                        }
                        return true;
                    });
        }, false));

        for (ItemGroup group : groups) {
            options.add(UiOptionItem.from(group.getTitle(), optionItem -> {
                BrowsePresenter presenter = BrowsePresenter.instance(getContext());

                if (optionItem.isSelected()) {
                    group.add(mService.createChannel(item.getAuthor(), item.cardImageUrl, item.channelId));
                } else {
                    group.remove(item.channelId);
                    Object data = presenter.getCurrentSection() != null ? presenter.getCurrentSection().getData() : null;
                    if (callback != null && (data instanceof Video) && Helpers.equals(((Video) data).channelGroupId, group.getId())) {
                        callback.onItemAction(item, VideoMenuCallback.ACTION_REMOVE_AUTHOR);
                    }
                }

                if (!group.isEmpty()) {
                    mService.addChannelGroup(group);
                    presenter.pinItem(Video.from(group));
                } else {
                    mService.removeChannelGroup(group);
                    presenter.unpinItem(Video.from(group));
                }
            }, group.contains(item.channelId)));
        }

        dialogPresenter.appendCheckedCategory(getContext().getString(getTitleResId()), options);
        dialogPresenter.showDialog(getContext().getString(getTitleResId()));
    }

    private void pinGroups(@NonNull List<ItemGroup> newGroups) {
        if (newGroups.isEmpty()) {
            return;
        }

        for (ItemGroup group : newGroups) {
            BrowsePresenter.instance(getContext()).pinItem(Video.from(group));
        }
        MessageHelpers.showMessage(getContext(), getContext().getString(R.string.pinned_to_sidebar));
    }
}
