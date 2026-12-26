package com.youtubeneo.app.mobile.ui.subscriptions;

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
import com.youtubeneo.app.tv.R;

import java.util.ArrayList;
import java.util.List;

/** Rows of subscribed channels for the "All subscriptions" screen. */
class SubscriptionAdapter extends RecyclerView.Adapter<SubscriptionAdapter.ViewHolder> {
    interface OnChannelAction {
        void onChannel(SubscriptionsListPolicy.Channel channel);
    }

    private final OnChannelAction mClick;
    private final List<SubscriptionsListPolicy.Channel> mChannels = new ArrayList<>();

    SubscriptionAdapter(OnChannelAction click) {
        mClick = click;
    }

    void setChannels(List<SubscriptionsListPolicy.Channel> channels) {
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
                .inflate(R.layout.mobile_subscription_row, parent, false);
        return new ViewHolder(view);
    }

    @Override
    public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
        SubscriptionsListPolicy.Channel channel = mChannels.get(position);
        holder.name.setText(channel.title);

        holder.info.setText(channel.info);
        holder.info.setVisibility(TextUtils.isEmpty(channel.info) ? View.GONE : View.VISIBLE);

        String avatarUrl = channel.avatarUrl;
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
        final TextView info;

        ViewHolder(View itemView) {
            super(itemView);
            avatar = itemView.findViewById(R.id.subs_avatar);
            name = itemView.findViewById(R.id.subs_name);
            info = itemView.findViewById(R.id.subs_info);
        }
    }
}
