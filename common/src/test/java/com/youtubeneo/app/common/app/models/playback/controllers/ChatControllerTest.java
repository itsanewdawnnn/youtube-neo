package com.youtubeneo.app.common.app.models.playback.controllers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.youtubeneo.app.common.app.models.playback.ui.ChatReceiver;
import com.youtubeneo.app.common.app.views.PlaybackView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import io.reactivex.disposables.Disposables;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ChatControllerTest {
    @Test
    public void engineReleaseClearsBoundChatReceiver() throws Exception {
        List<ChatReceiver> receivers = new ArrayList<>();
        PlaybackView player = (PlaybackView) Proxy.newProxyInstance(
                PlaybackView.class.getClassLoader(),
                new Class<?>[]{PlaybackView.class},
                (proxy, method, args) -> {
                    if ("setChatReceiver".equals(method.getName())) {
                        receivers.add((ChatReceiver) args[0]);
                    }
                    return null;
                });
        TestChatController controller = new TestChatController(player);
        Field action = ChatController.class.getDeclaredField("mChatAction");
        action.setAccessible(true);
        action.set(controller, Disposables.disposed());

        controller.onEngineReleased();

        assertEquals(1, receivers.size());
        assertNull(receivers.get(0));
        assertNull(action.get(controller));
    }

    private static class TestChatController extends ChatController {
        private final PlaybackView mPlayer;

        private TestChatController(PlaybackView player) {
            mPlayer = player;
        }

        @Override
        public PlaybackView getPlayer() {
            return mPlayer;
        }
    }
}
