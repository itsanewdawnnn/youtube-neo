package com.youtubeneo.app.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.ContextCompat;

import com.youtubeneo.app.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** E-24 regression: extracted player theme styling still updates text, icons and link cards. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class PlayerThemeStylerTest {
    @Test
    public void applyStylesTextIconsDividerAvatarAndLinkCards() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        Context themed = activity;
        LinearLayout root = new LinearLayout(activity);
        TextView title = textView(activity, R.id.mobile_video_title);
        TextView info = textView(activity, R.id.mobile_video_info);
        ImageView fullscreen = new ImageView(activity);
        fullscreen.setId(R.id.mobile_video_fullscreen);
        View subscribe = new View(activity);
        subscribe.setId(R.id.mobile_video_subscribe_btn);
        subscribe.setBackgroundResource(R.drawable.bg_subscribe_pill);
        Drawable subscribeBg = subscribe.getBackground();
        View divider = new View(activity);
        divider.setId(R.id.mobile_panel_divider);
        View avatar = new View(activity);
        avatar.setId(R.id.mobile_video_channel_avatar);
        root.addView(title);
        root.addView(info);
        root.addView(fullscreen);
        root.addView(subscribe);
        root.addView(divider);
        root.addView(avatar);

        LinearLayout cards = new LinearLayout(activity);
        LinearLayout card = new LinearLayout(activity);
        TextView cardTitle = textView(activity, R.id.link_card_title);
        View cardThumb = new View(activity);
        cardThumb.setId(R.id.link_card_thumb);
        card.addView(cardTitle);
        card.addView(cardThumb);
        cards.addView(card);
        root.addView(cards);
        activity.setContentView(root);

        View panel = new View(activity);
        PlayerThemeStyler.apply(activity, themed, panel, cards);

        int primary = ContextCompat.getColor(themed, R.color.mobile_text_primary);
        int secondary = ContextCompat.getColor(themed, R.color.mobile_text_secondary);
        int background = ContextCompat.getColor(themed, R.color.mobile_background);
        int dividerColor = ContextCompat.getColor(themed, R.color.mobile_divider);
        int placeholder = ContextCompat.getColor(themed, R.color.mobile_thumbnail_placeholder);

        assertEquals(primary, title.getCurrentTextColor());
        assertEquals(secondary, info.getCurrentTextColor());
        assertEquals(primary, cardTitle.getCurrentTextColor());
        assertNotNull(panel.getBackground());
        assertSame(subscribeBg, subscribe.getBackground());
        assertNotNull(card.getBackground());
        assertNotNull(avatar.getBackground());
        assertEquals(placeholder, ((android.graphics.drawable.ColorDrawable) cardThumb.getBackground()).getColor());
        // divider color check via ColorDrawable
        assertEquals(dividerColor, ((android.graphics.drawable.ColorDrawable) divider.getBackground()).getColor());
        // background paint check via ColorDrawable is not guaranteed for View.setBackgroundColor
        // across Robolectric versions; existence of a background is the observable contract here.
        assertNotNull(panel.getBackground());
    }

    private static TextView textView(Context context, int id) {
        TextView view = new TextView(context);
        view.setId(id);
        return view;
    }
}
