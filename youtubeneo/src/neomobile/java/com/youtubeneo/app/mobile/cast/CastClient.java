package com.youtubeneo.app.mobile.cast;

import java.util.Map;

/**
 * E-47: the part of {@link LoungeClient} that {@link CastController} uses. Extracted as an
 * interface so the controller's attempt/cancellation rules can be unit-tested without a TV or
 * network access.
 */
interface CastClient {
    void connect(LoungeProtocol.Screen screen, LoungeClient.Listener listener);

    void send(Map<String, String> command);

    void close();
}
