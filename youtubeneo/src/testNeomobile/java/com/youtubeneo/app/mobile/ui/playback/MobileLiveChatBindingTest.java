package com.youtubeneo.app.mobile.ui.playback;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.youtubeneo.mediaserviceinterfaces.data.ChatItem;
import com.youtubeneo.app.common.app.models.playback.ui.ChatReceiver;
import com.youtubeneo.app.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/**
 * E-40 regression: release() must drop the old view references and allow bind() to attach the
 * recreated player views (mini-player expand / fragment view recreation).
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class MobileLiveChatBindingTest {

    private static final class FakeReceiver implements ChatReceiver {
        Callback callback;

        @Override
        public void addChatItem(ChatItem chatItem) {
        }

        @Override
        public void setCallback(Callback callback) {
            this.callback = callback;
        }
    }

    private static View buildTree(Activity activity) {
        FrameLayout root = new FrameLayout(activity);
        root.addView(buildPanel(activity, R.id.mobile_live_chat_portrait));
        root.addView(buildPanel(activity, R.id.mobile_live_chat_landscape));
        return root;
    }

    private static View buildPanel(Activity activity, int panelId) {
        FrameLayout panel = new FrameLayout(activity);
        panel.setId(panelId);
        RecyclerView list = new RecyclerView(activity);
        list.setId(R.id.live_chat_list);
        panel.addView(list);
        TextView empty = new TextView(activity);
        empty.setId(R.id.live_chat_empty);
        panel.addView(empty);
        TextView jump = new TextView(activity);
        jump.setId(R.id.live_chat_jump);
        panel.addView(jump);
        return panel;
    }

    @Test
    public void bindsRecreatedViewsAfterRelease() {
        MobileLiveChat chat = new MobileLiveChat();
        FakeReceiver receiver = new FakeReceiver();

        Activity first = Robolectric.buildActivity(Activity.class).setup().get();
        first.setContentView(buildTree(first));
        chat.bind(first);
        chat.layout(true, false, false);
        chat.setReceiver(receiver);

        View firstPortrait = first.findViewById(R.id.mobile_live_chat_portrait);
        assertNotNull(receiver.callback);
        assertEquals(View.VISIBLE, firstPortrait.getVisibility());

        // View destroyed (onDestroyView): release drops receiver and old views.
        chat.release();
        assertNull(receiver.callback);
        assertEquals(View.GONE, firstPortrait.getVisibility());

        // View recreated: the new views must be attached again.
        Activity second = Robolectric.buildActivity(Activity.class).setup().get();
        second.setContentView(buildTree(second));
        chat.bind(second);
        chat.layout(true, false, false);
        chat.setReceiver(receiver);

        View secondPortrait = second.findViewById(R.id.mobile_live_chat_portrait);
        assertTrue(chat.isActive());
        assertNotNull(receiver.callback);
        assertEquals(View.VISIBLE, secondPortrait.getVisibility());
    }

    @Test
    public void releaseHidesBothPanelsAndDropsReceiverCallback() {
        MobileLiveChat chat = new MobileLiveChat();
        FakeReceiver receiver = new FakeReceiver();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setContentView(buildTree(activity));

        chat.bind(activity);
        chat.layout(false, true, false); // landscape overlay panel
        chat.setReceiver(receiver);
        View portrait = activity.findViewById(R.id.mobile_live_chat_portrait);
        View overlay = activity.findViewById(R.id.mobile_live_chat_landscape);
        assertEquals(View.VISIBLE, overlay.getVisibility());

        chat.release();

        assertNull(receiver.callback);
        assertFalse(chat.isActive());
        assertEquals(View.GONE, portrait.getVisibility());
        assertEquals(View.GONE, overlay.getVisibility());
    }

    @Test
    public void suspendedLayoutDetachesAndHidesChatUntilResumed() {
        MobileLiveChat chat = new MobileLiveChat();
        FakeReceiver receiver = new FakeReceiver();
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setContentView(buildTree(activity));

        chat.bind(activity);
        chat.layout(false, true, false);
        chat.setReceiver(receiver);
        View overlay = activity.findViewById(R.id.mobile_live_chat_landscape);
        assertNotNull(receiver.callback);
        assertEquals(View.VISIBLE, overlay.getVisibility());

        // Minimised / PiP: stop collecting messages and hide the panel while keeping the session.
        chat.layout(false, true, true);
        assertNull(receiver.callback);
        assertTrue(chat.isActive());
        assertEquals(View.GONE, overlay.getVisibility());

        // Back in the player: callback is attached again and the panel returns.
        chat.layout(false, true, false);
        assertNotNull(receiver.callback);
        assertEquals(View.VISIBLE, overlay.getVisibility());
    }
}
