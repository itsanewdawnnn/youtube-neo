package com.youtubeneo.youtubeapi.auth.V2;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Regression tests for device-code polling: denial/expiry must stop at once, not poll for 10 min. */
public class DeviceCodePollPolicyTest {
    @Test
    public void refreshTokenMeansSuccess() {
        assertEquals(DeviceCodePollPolicy.Decision.SUCCESS,
                DeviceCodePollPolicy.decide("refresh-token", null));
        assertEquals(DeviceCodePollPolicy.Decision.SUCCESS,
                DeviceCodePollPolicy.decide("refresh-token", "authorization_pending"));
    }

    @Test
    public void pendingAndSlowDownKeepWaiting() {
        assertEquals(DeviceCodePollPolicy.Decision.PENDING,
                DeviceCodePollPolicy.decide(null, null));
        assertEquals(DeviceCodePollPolicy.Decision.PENDING,
                DeviceCodePollPolicy.decide(null, ""));
        assertEquals(DeviceCodePollPolicy.Decision.PENDING,
                DeviceCodePollPolicy.decide(null, DeviceCodePollPolicy.ERROR_AUTHORIZATION_PENDING));
        assertEquals(DeviceCodePollPolicy.Decision.PENDING,
                DeviceCodePollPolicy.decide(null, DeviceCodePollPolicy.ERROR_SLOW_DOWN));
    }

    @Test
    public void denialAndExpiryAreTerminal() {
        assertEquals(DeviceCodePollPolicy.Decision.DENIED,
                DeviceCodePollPolicy.decide(null, DeviceCodePollPolicy.ERROR_ACCESS_DENIED));
        assertEquals(DeviceCodePollPolicy.Decision.EXPIRED,
                DeviceCodePollPolicy.decide(null, DeviceCodePollPolicy.ERROR_EXPIRED_TOKEN));
        assertEquals("access_denied",
                DeviceCodePollPolicy.terminalError(
                        DeviceCodePollPolicy.Decision.DENIED, null));
        assertEquals("expired_token",
                DeviceCodePollPolicy.terminalError(
                        DeviceCodePollPolicy.Decision.EXPIRED, null));
    }

    @Test
    public void otherErrorsAreTerminal() {
        assertEquals(DeviceCodePollPolicy.Decision.FAILED,
                DeviceCodePollPolicy.decide(null, "invalid_grant"));
        assertEquals("invalid_grant",
                DeviceCodePollPolicy.terminalError(
                        DeviceCodePollPolicy.Decision.FAILED, "invalid_grant"));
    }

    @Test
    public void intervalAndDeadlineAreBounded() {
        assertEquals(5, DeviceCodePollPolicy.initialIntervalSeconds(0));
        assertEquals(5, DeviceCodePollPolicy.initialIntervalSeconds(-1));
        assertEquals(7, DeviceCodePollPolicy.initialIntervalSeconds(7));
        assertEquals(10, DeviceCodePollPolicy.slowDownIntervalSeconds(5));

        long start = 1_000_000L;
        assertEquals(start + 600_000L, DeviceCodePollPolicy.deadlineMs(start, 0, 5));
        assertEquals(start + 600_000L, DeviceCodePollPolicy.deadlineMs(start, 3600, 5));
        assertEquals(start + 120_000L, DeviceCodePollPolicy.deadlineMs(start, 120, 5));
        // 200 attempts * 2 s = 400 s is shorter than the 10 min cap.
        assertEquals(start + 400_000L, DeviceCodePollPolicy.deadlineMs(start, 0, 2));
    }

    @Test
    public void savedSessionIsValidOnlyInsidePollWindow() {
        long now = 10_000_000L;
        assertTrue(DeviceCodePollPolicy.isSessionValid(now + 60_000L, 5, now));
        assertTrue(DeviceCodePollPolicy.isSessionValid(
                now + DeviceCodePollPolicy.MAX_POLL_SECONDS * 1000L, 5, now));
        assertFalse(DeviceCodePollPolicy.isSessionValid(now, 5, now));
        assertFalse(DeviceCodePollPolicy.isSessionValid(now - 1L, 5, now));
        assertFalse(DeviceCodePollPolicy.isSessionValid(
                now + DeviceCodePollPolicy.MAX_POLL_SECONDS * 1000L + 1L, 5, now));
        assertFalse(DeviceCodePollPolicy.isSessionValid(now + 60_000L, 0, now));
    }
}
