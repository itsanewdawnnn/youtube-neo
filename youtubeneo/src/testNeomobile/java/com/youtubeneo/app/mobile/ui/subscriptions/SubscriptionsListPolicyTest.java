package com.youtubeneo.app.mobile.ui.subscriptions;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** "All subscriptions" list logic: id-based de-duplication and local search. */
public class SubscriptionsListPolicyTest {
    private static SubscriptionsListPolicy.Channel channel(String id, String title, String info) {
        return new SubscriptionsListPolicy.Channel(id, title, info, "https://img/" + id);
    }

    @Test
    public void dropsChannelsWithoutIdAndDuplicates() {
        List<SubscriptionsListPolicy.Channel> input = new ArrayList<>(Arrays.asList(
                null,
                channel("", "No id", "1M subscribers"),
                channel("UC1", "Alpha", "10K subscribers"),
                channel("UC1", "Alpha duplicate", "10K subscribers"),
                channel("UC2", "Beta", null)));

        List<SubscriptionsListPolicy.Channel> result = SubscriptionsListPolicy.uniqueById(input);

        assertEquals(2, result.size());
        assertEquals("UC1", result.get(0).channelId);
        assertEquals("Alpha", result.get(0).title);
        assertEquals("UC2", result.get(1).channelId);
    }

    @Test
    public void filterMatchesTitleAndInfoIgnoringCaseAndSpaces() {
        List<SubscriptionsListPolicy.Channel> input = Arrays.asList(
                channel("UC1", "Music World", "1.2M subscribers"),
                channel("UC2", "Gaming Daily", "200K subscribers"),
                channel("UC3", "Music Live", null));

        assertEquals(3, SubscriptionsListPolicy.filter(input, "   ").size());
        assertEquals(2, SubscriptionsListPolicy.filter(input, " music ").size());
        assertEquals(1, SubscriptionsListPolicy.filter(input, "GAMING").size());
        assertEquals(1, SubscriptionsListPolicy.filter(input, "1.2m").size());
        assertEquals(0, SubscriptionsListPolicy.filter(input, "cooking").size());
    }

    @Test
    public void nullInputsAreSafe() {
        assertEquals(0, SubscriptionsListPolicy.uniqueById(null).size());
        assertEquals(0, SubscriptionsListPolicy.filter(null, "x").size());
    }
}
