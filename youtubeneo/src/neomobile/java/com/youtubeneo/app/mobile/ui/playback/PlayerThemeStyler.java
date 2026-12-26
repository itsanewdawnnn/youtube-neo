package com.youtubeneo.app.mobile.ui.playback;

import android.app.Activity;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.youtubeneo.app.tv.R;

/**
 * E-24: theme-dependent colouring of the phone player portrait panel and up-next rows extracted
 * from {@link MobilePlaybackFragment#refreshTheme()}. Pure view styling so it can be verified
 * without creating the fragment or touching playback state.
 */
final class PlayerThemeStyler {
    private PlayerThemeStyler() {}

    static void apply(Activity activity, Context themed, View panel, ViewGroup linkCards) {
        int primary = ContextCompat.getColor(themed, R.color.mobile_text_primary);
        int secondary = ContextCompat.getColor(themed, R.color.mobile_text_secondary);
        int background = ContextCompat.getColor(themed, R.color.mobile_background);
        int divider = ContextCompat.getColor(themed, R.color.mobile_divider);
        int placeholder = ContextCompat.getColor(themed, R.color.mobile_thumbnail_placeholder);

        if (panel != null) {
            panel.setBackgroundColor(background);
        }
        setTextColor(activity, R.id.mobile_video_title, primary);
        setTextColor(activity, R.id.mobile_video_info, secondary);
        setTextColor(activity, R.id.mobile_video_description, primary);
        setTextColor(activity, R.id.mobile_video_expand, secondary);
        setTextColor(activity, R.id.mobile_video_channel, primary);
        setTextColor(activity, R.id.mobile_video_subs, secondary);
        setTextColor(activity, R.id.mobile_video_views, primary);
        setTextColor(activity, R.id.mobile_video_like_count, secondary);
        setTextColor(activity, R.id.mobile_video_dislike_count, secondary);
        setTextColor(activity, R.id.mobile_video_share_btn, primary);
        setTextColor(activity, R.id.mobile_video_save_btn, primary);
        setTextColor(activity, R.id.mobile_video_queue_btn, primary);
        setTextColor(activity, R.id.mobile_video_comments_title, primary);
        setTextColor(activity, R.id.mobile_video_comments_arrow, secondary);
        tintView(activity, R.id.mobile_video_fullscreen, secondary);
        tintView(activity, R.id.mobile_video_settings, secondary);
        tintView(activity, R.id.mobile_video_bell_btn, primary);
        applyPill(activity, themed, R.id.mobile_video_bell_btn);
        applyPill(activity, themed, R.id.mobile_video_share_btn);
        applyPill(activity, themed, R.id.mobile_video_save_btn);
        applyPill(activity, themed, R.id.mobile_video_queue_btn);
        applyPill(activity, themed, R.id.mobile_video_comments_card);
        View dividerView = activity.findViewById(R.id.mobile_panel_divider);
        if (dividerView != null) {
            dividerView.setBackgroundColor(divider);
        }
        View avatar = activity.findViewById(R.id.mobile_video_channel_avatar);
        if (avatar != null) {
            Drawable avatarBg = ContextCompat.getDrawable(themed, R.drawable.avatar_circle_bg);
            if (avatarBg != null) {
                avatar.setBackground(avatarBg.mutate());
            }
        }
        if (linkCards != null) {
            Drawable pill = ContextCompat.getDrawable(themed, R.drawable.bg_mobile_panel_pill);
            for (int i = 0; i < linkCards.getChildCount(); i++) {
                View card = linkCards.getChildAt(i);
                if (pill != null) {
                    card.setBackground(pill.mutate());
                }
                setTextColor(card, R.id.link_card_title, primary);
                setTextColor(card, R.id.link_card_sub, secondary);
                View thumb = card.findViewById(R.id.link_card_thumb);
                if (thumb != null) {
                    thumb.setBackgroundColor(placeholder);
                }
            }
        }
    }

    static void setTextColor(Activity activity, int id, int color) {
        View view = activity.findViewById(id);
        if (view instanceof TextView) {
            ((TextView) view).setTextColor(color);
        }
    }

    static void setTextColor(View root, int id, int color) {
        if (root == null) {
            return;
        }
        View view = root.findViewById(id);
        if (view instanceof TextView) {
            ((TextView) view).setTextColor(color);
        }
    }

    static void tintView(Activity activity, int id, int color) {
        View view = activity.findViewById(id);
        if (view instanceof ImageView) {
            ((ImageView) view).setColorFilter(color);
        }
    }

    static void applyPill(Activity activity, Context themed, int id) {
        View view = activity.findViewById(id);
        if (view == null) {
            return;
        }
        Drawable bg = ContextCompat.getDrawable(themed, R.drawable.bg_mobile_panel_pill);
        if (bg != null) {
            view.setBackground(bg.mutate());
        }
    }
}
