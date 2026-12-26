package com.youtubeneo.app.mobile.ui.browse;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.youtubeneo.mediaserviceinterfaces.data.MediaGroup;

import com.youtubeneo.app.common.app.models.data.BrowseSection;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

/** E-48 regression: re-adding a section keeps it at the requested index. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class SectionAdapterTest {

    private static BrowseSection section(int id) {
        return new BrowseSection(id, "s" + id, BrowseSection.TYPE_GRID, -1);
    }

    @Test
    public void addReplacingEarlierEntryKeepsTargetIndex() {
        SectionAdapter adapter = new SectionAdapter(null);
        adapter.add(0, section(1));
        adapter.add(1, section(2));
        adapter.add(2, section(3));
        assertEquals(0, adapter.indexOfId(1));

        // Move section 1 to index 2 (after 2 and 3): removing it shifts the target by one.
        adapter.add(2, section(1));

        assertEquals(3, adapter.getItemCount());
        assertEquals(2, adapter.indexOfId(1));
        assertEquals(0, adapter.indexOfId(2));
        assertEquals(1, adapter.indexOfId(3));
    }

    @Test
    public void addReplacingLaterEntryKeepsTargetIndex() {
        SectionAdapter adapter = new SectionAdapter(null);
        adapter.add(0, section(1));
        adapter.add(1, section(2));
        adapter.add(2, section(3));

        adapter.add(0, section(3));

        assertEquals(3, adapter.getItemCount());
        assertEquals(0, adapter.indexOfId(3));
        assertEquals(1, adapter.indexOfId(1));
        assertEquals(2, adapter.indexOfId(2));
    }

    @Test
    public void librarySectionsAreHiddenFromHomeChips() {
        assertTrue(SectionAdapter.isHiddenChip(MediaGroup.TYPE_CHANNEL_UPLOADS));
        assertTrue(SectionAdapter.isHiddenChip(MediaGroup.TYPE_SUBSCRIPTIONS));
        assertTrue(SectionAdapter.isHiddenChip(MediaGroup.TYPE_HISTORY));
        assertTrue(SectionAdapter.isHiddenChip(MediaGroup.TYPE_USER_PLAYLISTS));
        assertTrue(SectionAdapter.isHiddenChip(MediaGroup.TYPE_MY_VIDEOS));

        assertFalse(SectionAdapter.isHiddenChip(MediaGroup.TYPE_HOME));
        assertFalse(SectionAdapter.isHiddenChip(MediaGroup.TYPE_SHORTS));
        assertFalse(SectionAdapter.isHiddenChip(MediaGroup.TYPE_KIDS_HOME));
        assertFalse(SectionAdapter.isHiddenChip(MediaGroup.TYPE_SPORTS));
        assertFalse(SectionAdapter.isHiddenChip(MediaGroup.TYPE_LIVE));
        assertFalse(SectionAdapter.isHiddenChip(MediaGroup.TYPE_GAMING));
        assertFalse(SectionAdapter.isHiddenChip(MediaGroup.TYPE_NEWS));
        assertFalse(SectionAdapter.isHiddenChip(MediaGroup.TYPE_MUSIC));
    }
}
