package com.youtubeneo.app.mobile.ui.browse;

import static org.junit.Assert.assertEquals;

import android.app.Application;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import com.youtubeneo.app.common.app.models.data.Video;
import com.youtubeneo.app.common.app.models.data.VideoGroup;
import com.youtubeneo.app.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.util.Collections;

/** Home shelves repeat the section title ("Beranda"/"Home"); ShelfAdapter hides that duplicate. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class ShelfAdapterTitleTest {

    private static VideoGroup group(String title, String videoId, int id) {
        Video video = new Video();
        video.title = "Video";
        video.videoId = videoId;
        VideoGroup group = VideoGroup.from(Collections.singletonList(video));
        group.setId(id);
        group.setTitle(title);
        return group;
    }

    private static View bind(ShelfAdapter adapter, int position) {
        FrameLayout parent = new FrameLayout(RuntimeEnvironment.application);
        ShelfAdapter.ViewHolder holder = adapter.onCreateViewHolder(parent, 0);
        adapter.onBindViewHolder(holder, position);
        return holder.itemView;
    }

    @Test
    public void hidesShelfTitleThatMatchesHomeSection() {
        ShelfAdapter adapter = new ShelfAdapter(300, null, null);
        adapter.setSectionTitle("Beranda");
        adapter.appendGroup(group("Beranda", "home1", 1));
        adapter.appendGroup(group("Musik trending", "music1", 2));

        View homeShelf = bind(adapter, 0);
        // A duplicate/empty shelf title collapses the whole header row: no leftover strip.
        assertEquals(View.GONE, homeShelf.findViewById(R.id.shelf_header).getVisibility());

        View namedShelf = bind(adapter, 1);
        assertEquals(View.VISIBLE, namedShelf.findViewById(R.id.shelf_header).getVisibility());
        assertEquals(View.VISIBLE, namedShelf.findViewById(R.id.shelf_title).getVisibility());
        assertEquals("Musik trending",
                ((TextView) namedShelf.findViewById(R.id.shelf_title)).getText().toString());
    }
}
