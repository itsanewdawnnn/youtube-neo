package com.youtubeneo.app.mobile.ui.search;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.app.Application;
import android.view.LayoutInflater;
import android.view.View;

import com.youtubeneo.app.tv.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** E-43 regression: programmatic search text updates (tag/voice/startSearch) sync the buttons. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class SearchButtonSyncTest {

    @Test
    public void policyRules() {
        assertFalse(SearchFieldPolicy.showClear(0));
        assertTrue(SearchFieldPolicy.showClear(3));
        assertTrue(SearchFieldPolicy.showVoice(0));
        assertFalse(SearchFieldPolicy.showVoice(3));
        assertFalse(SearchFieldPolicy.showFilter(false, 3));
        assertTrue(SearchFieldPolicy.showFilter(true, 3));
        assertFalse(SearchFieldPolicy.showFilter(true, 0));
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = MobileSearchFragment.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static void setSearchText(MobileSearchFragment fragment, String text) throws Exception {
        Method method = MobileSearchFragment.class.getDeclaredMethod("setSearchText", String.class);
        method.setAccessible(true);
        method.invoke(fragment, text);
    }

    @Test
    public void programmaticTextSyncsClearMicAndFilterButtons() throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        MobileSearchFragment fragment = new MobileSearchFragment();
        View view = fragment.onCreateView(LayoutInflater.from(activity), null, null);
        View clear = view.findViewById(R.id.btn_clear);
        View voice = view.findViewById(R.id.btn_voice);
        View filter = view.findViewById(R.id.btn_filter);
        setField(fragment, "mSearchInput", view.findViewById(R.id.search_input));
        setField(fragment, "mClearButton", clear);
        setField(fragment, "mVoiceButton", voice);
        setField(fragment, "mFilterButton", filter);
        setField(fragment, "mSuppressWatcher", false);

        setSearchText(fragment, "cats");
        assertEquals(View.VISIBLE, clear.getVisibility());
        assertEquals(View.GONE, voice.getVisibility());
        assertEquals(View.GONE, filter.getVisibility()); // filter only after a submitted search

        setField(fragment, "mSearchSubmitted", true);
        setSearchText(fragment, "cats");
        assertEquals(View.VISIBLE, clear.getVisibility());
        assertEquals(View.GONE, voice.getVisibility());
        assertEquals(View.VISIBLE, filter.getVisibility());

        setSearchText(fragment, "");
        assertEquals(View.GONE, clear.getVisibility());
        assertEquals(View.VISIBLE, voice.getVisibility());
        assertEquals(View.GONE, filter.getVisibility());
    }
}
