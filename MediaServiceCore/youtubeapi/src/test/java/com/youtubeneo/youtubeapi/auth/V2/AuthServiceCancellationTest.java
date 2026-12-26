package com.youtubeneo.youtubeapi.auth.V2;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * E-51: leaving the sign-in screen disposes the poll. The poll must stop promptly even while
 * it is sleeping between requests, instead of running until the device code expires.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class AuthServiceCancellationTest {

    @Test
    public void alreadyCancelledPollStopsBeforeSleepingOrCallingNetwork() throws Exception {
        long start = System.currentTimeMillis();
        try {
            AuthService.instance().getAccessTokenWait("device-code", 5, 600, () -> true);
            fail("cancelled poll must stop");
        } catch (InterruptedException expected) {
            // expected
        }
        assertTrue("returns at once", System.currentTimeMillis() - start < 1_000);
    }

    @Test
    public void cancelDuringPollWaitStopsWithinOneChunk() throws Exception {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        Thread canceller = new Thread(() -> {
            try {
                Thread.sleep(150);
            } catch (InterruptedException ignored) {
            }
            cancelled.set(true);
        });
        canceller.start();

        long start = System.currentTimeMillis();
        try {
            // 10 second interval: without cancellation this test would block far longer.
            AuthService.instance().getAccessTokenWait("device-code", 10, 600, cancelled::get);
            fail("cancelled poll must stop");
        } catch (InterruptedException expected) {
            // expected
        }
        long elapsed = System.currentTimeMillis() - start;
        canceller.join();
        assertTrue("stopped during sleep, elapsed=" + elapsed, elapsed < 3_000);
    }
}
