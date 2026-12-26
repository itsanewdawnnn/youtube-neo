package com.youtubeneo.app.mobile.ui.browse;

import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.signature.ObjectKey;
import com.youtubeneo.googlecommon.common.helpers.YouTubeHelper;
import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.tv.R;

import java.util.ArrayList;
import java.util.List;

/**
 * Horizontal strip of subscribed channel avatars at the top of the Subscriptions tab
 * (YouTube Original layout). Tapping an avatar opens the channel page.
 */
class SubscriptionsChannelAdapter extends RecyclerView.Adapter<SubscriptionsChannelAdapter.ViewHolder> {
    interface OnChannelAction {
        void onChannel(Video channel);
    }

    private final OnChannelAction mClick;
    private final List<Video> mChannels = new ArrayList<>();

    SubscriptionsChannelAdapter(OnChannelAction click) {
        mClick = click;
    }

    void setChannels(List<Video> channels) {
        mChannels.clear();
        if (channels != null) {
            mChannels.addAll(channels);
        }
        notifyDataSetChanged();
    }

    @Override
    public int getItemCount() {
        return mChannels.size();
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.mobile_subs_channel_item, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        Video channel = mChannels.get(position);
        holder.name.setText(channel.title != null ? channel.title : "");
        holder.newDot.setVisibility(channel.hasNewContent ? View.VISIBLE : View.GONE);

        String avatarUrl = channel.getCardImageUrl();
        if (!TextUtils.isEmpty(avatarUrl)) {
            Glide.with(holder.avatar.getContext())
                    .load(avatarUrl)
                    .placeholder(R.drawable.mobile_avatar_placeholder)
                    .error(R.drawable.mobile_avatar_placeholder)
                    .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)
                    .signature(new ObjectKey(YouTubeHelper.getAvatarCacheKey(avatarUrl)))
                    .circleCrop()
                    .into(holder.avatar);
        } else {
            Glide.with(holder.avatar.getContext()).clear(holder.avatar);
            holder.avatar.setImageResource(R.drawable.mobile_avatar_placeholder);
        }

        holder.itemView.setOnClickListener(v -> {
            if (mClick != null) {
                mClick.onChannel(channel);
            }
        });
    }

    static class ViewHolder extends RecyclerView.ViewHolder {
        final ImageView avatar;
        final TextView name;
        final View newDot;

        ViewHolder(View itemView) {
            super(itemView);
            avatar = itemView.findViewById(R.id.subs_channel_avatar);
            name = itemView.findViewById(R.id.subs_channel_name);
            newDot = itemView.findViewById(R.id.subs_channel_new_dot);
        }
    }
}
