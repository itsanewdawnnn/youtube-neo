package com.youtubeneo.app.mobile.ui.channel;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** E-44 / E-45 regression: failed subscribe/unsubscribe and sort requests roll back UI state. */
public class ChannelActionStateTest {

    @Test
    public void failedSubscribeRollsBackAndNextAttemptUsesConfirmedState() {
        ChannelSubscriptionState state = new ChannelSubscriptionState();
        state.reset(false);
        assertFalse(state.isSubscribed());

        boolean attempted = state.beginToggle(); // optimistic subscribe
        assertTrue(attempted);
        assertTrue(state.isSubscribed());

        boolean reverted = state.rollback(attempted); // request failed
        assertFalse(reverted);
        assertFalse(state.isSubscribed());

        boolean attemptedAgain = state.beginToggle(); // retry subscribe, not unsubscribe
        assertTrue(attemptedAgain);
        state.confirm(attemptedAgain);
        assertTrue(state.isSubscribed());

        boolean unsubscribe = state.beginToggle();
        assertFalse(unsubscribe);
        boolean afterFailure = state.rollback(unsubscribe); // failed unsubscribe -> still subscribed
        assertTrue(afterFailure);
        assertTrue(state.isSubscribed());
    }

    @Test
    public void metadataConfirmationOverridesProvisionalState() {
        ChannelSubscriptionState state = new ChannelSubscriptionState();
        state.reset(false);
        state.confirm(true);
        assertTrue(state.isSubscribed());
        state.confirm(false);
        assertFalse(state.isSubscribed());
    }

    @Test
    public void failedSortRestoresAppliedHighlight() {
        ChannelSortState state = new ChannelSortState();
        state.reset();
        assertEquals(0, state.requested());
        assertEquals(0, state.applied());

        state.markApplied(1);
        assertEquals(1, state.requested());
        assertEquals(1, state.applied());

        state.select(2);
        assertEquals(2, state.requested());
        assertEquals(1, state.applied());

        assertEquals(1, state.rollback()); // request failed: highlight back to applied sort
        assertEquals(1, state.requested());
        assertEquals(1, state.applied());

        state.select(0);
        state.markApplied(0); // success commits the new sort
        assertEquals(0, state.applied());
        assertEquals(0, state.requested());
    }

    @Test
    public void resetClearsBothSortPositions() {
        ChannelSortState state = new ChannelSortState();
        state.select(3);
        state.markApplied(3);
        state.reset();
        assertEquals(0, state.requested());
        assertEquals(0, state.applied());
    }
}
