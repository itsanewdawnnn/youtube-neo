package com.youtubeneo.app.mobile.cast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.app.Application;
import android.os.Looper;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * E-47 regression: stale connect attempts, cancellation and stopCasting must not affect a newer
 * Cast session. Uses fake clients so no TV or network is needed.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class CastControllerRaceTest {

    private static final class FakeClient implements CastClient {
        LoungeClient.Listener listener;
        int closed;
        final List<Map<String, String>> sent = new ArrayList<>();

        @Override
        public void connect(LoungeProtocol.Screen screen, LoungeClient.Listener listener) {
            this.listener = listener;
        }

        @Override
        public void send(Map<String, String> command) {
            sent.add(command);
        }

        @Override
        public void close() {
            closed++;
        }
    }

    private static final class CountsCallback implements CastController.Callback {
        int success;
        int failure;

        @Override
        public void onSuccess() {
            success++;
        }

        @Override
        public void onFailure(String message) {
            failure++;
        }
    }

    private static CastController controller(List<FakeClient> clients) {
        Application app = RuntimeEnvironment.getApplication();
        return new CastController(app, (id, name) -> {
            FakeClient client = new FakeClient();
            clients.add(client);
            return client;
        });
    }

    private static LoungeProtocol.Screen screen() {
        return new LoungeProtocol.Screen("screen-1", "token-1", "TV");
    }

    private static void idleMain() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    @Test
    public void staleAttemptCannotBecomeConnectedOrNotifyOldCallback() {
        List<FakeClient> clients = new ArrayList<>();
        CastController cast = controller(clients);
        CountsCallback firstCb = new CountsCallback();
        CountsCallback secondCb = new CountsCallback();

        int attempt1 = cast.begin("TV 1");
        cast.startSession(screen(), "TV 1", "video-1", "First", 0, firstCb, attempt1);
        assertEquals(1, clients.size());
        FakeClient first = clients.get(0);
        assertNotNull(first.listener);

        // User starts a second connect before the first finishes.
        int attempt2 = cast.begin("TV 2");
        assertEquals(1, first.closed);
        cast.startSession(screen(), "TV 2", "video-2", "Second", 0, secondCb, attempt2);
        assertEquals(2, clients.size());
        FakeClient second = clients.get(1);
        assertNotNull(second.listener);

        // Bound callback from the cancelled attempt must be ignored.
        first.listener.onBound();
        idleMain();
        assertEquals(CastController.State.CONNECTING, cast.state());
        assertEquals(0, firstCb.success);

        second.listener.onBound();
        idleMain();
        assertEquals(CastController.State.CONNECTED, cast.state());
        assertEquals(1, secondCb.success);
        assertEquals(0, firstCb.success);

        // An event from the old client must not overwrite the new session's video.
        first.listener.onEvent(event("nowPlaying", "old-video"));
        idleMain();
        assertEquals("video-2", cast.videoId());
    }

    @Test
    public void staleStartSessionDoesNotCreateClient() {
        List<FakeClient> clients = new ArrayList<>();
        CastController cast = controller(clients);

        int attempt = cast.begin("TV");
        cast.disconnect();
        cast.startSession(screen(), "TV", "video", "Title", 0, new CountsCallback(), attempt);

        assertEquals(0, clients.size());
        assertEquals(CastController.State.DISCONNECTED, cast.state());
    }

    @Test
    public void closedStreamReleasesClient() {
        List<FakeClient> clients = new ArrayList<>();
        CastController cast = controller(clients);

        int attempt = cast.begin("TV");
        cast.startSession(screen(), "TV", "video", "Title", 0, new CountsCallback(), attempt);
        FakeClient client = clients.get(0);
        client.listener.onBound();
        idleMain();
        assertEquals(CastController.State.CONNECTED, cast.state());

        client.listener.onClosed(false);
        idleMain();

        assertEquals(1, client.closed);
        assertEquals(CastController.State.DISCONNECTED, cast.state());
    }

    @Test
    public void disconnectCancelsInFlightConnect() {
        List<FakeClient> clients = new ArrayList<>();
        CastController cast = controller(clients);
        CountsCallback callback = new CountsCallback();

        int attempt = cast.begin("TV");
        cast.startSession(screen(), "TV", "video", "Title", 0, callback, attempt);
        FakeClient client = clients.get(0);

        cast.disconnect();
        assertEquals(CastController.State.DISCONNECTED, cast.state());
        assertEquals(1, client.closed);

        client.listener.onBound();
        idleMain();
        assertEquals(CastController.State.DISCONNECTED, cast.state());
        assertEquals(0, callback.success);
        assertEquals(0, callback.failure);
    }

    @Test
    public void delayedStopCastingDoesNotDisconnectNewSession() {
        List<FakeClient> clients = new ArrayList<>();
        CastController cast = controller(clients);
        CountsCallback firstCb = new CountsCallback();
        CountsCallback secondCb = new CountsCallback();

        int attempt1 = cast.begin("TV 1");
        cast.startSession(screen(), "TV 1", "video-1", "First", 0, firstCb, attempt1);
        FakeClient first = clients.get(0);
        first.listener.onBound();
        idleMain();
        assertEquals(CastController.State.CONNECTED, cast.state());

        int sentBeforeStop = first.sent.size();
        cast.stopCasting(); // sends stopVideo, then schedules a delayed disconnect
        assertEquals(sentBeforeStop + 1, first.sent.size());

        int attempt2 = cast.begin("TV 2");
        cast.startSession(screen(), "TV 2", "video-2", "Second", 0, secondCb, attempt2);
        FakeClient second = clients.get(1);
        second.listener.onBound();
        idleMain();

        Shadows.shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);

        assertEquals(0, second.closed);
        assertEquals(CastController.State.CONNECTED, cast.state());
        assertEquals(1, secondCb.success);
    }

    private static LoungeProtocol.Event event(String name, String videoId) {
        String json = "[\"" + name + "\",{\"videoId\":\"" + videoId
                + "\",\"currentTime\":\"1\",\"duration\":\"10\",\"state\":\"1\"}]";
        return new LoungeProtocol.EventStreamParser().feed("[[1," + json + "]]\n").get(0);
    }
}
