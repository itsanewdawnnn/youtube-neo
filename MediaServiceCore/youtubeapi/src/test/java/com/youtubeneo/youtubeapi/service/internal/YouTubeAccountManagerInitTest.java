package com.youtubeneo.youtubeapi.service.internal;

import com.youtubeneo.googlecommon.service.oauth.YouTubeAccount;
import com.youtubeneo.mediaserviceinterfaces.oauth.Account;
import com.youtubeneo.sharedutils.prefs.GlobalPreferences;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;

import java.io.File;
import java.lang.reflect.Field;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

@RunWith(RobolectricTestRunner.class)
public class YouTubeAccountManagerInitTest {
    @Before
    public void setUp() throws Exception {
        GlobalPreferences.sInstance = null;
        GlobalPreferences.instance(RuntimeEnvironment.getApplication());
        Field instance = YouTubeAccountManager.class.getDeclaredField("sInstance");
        instance.setAccessible(true);
        instance.set(null, null);
        File data = new File(RuntimeEnvironment.getApplication().getFilesDir(),
                "global_prefs/media_service_account_data");
        if (data.exists()) {
            data.delete();
        }
        GlobalPreferences.sInstance.putString("media_service_account_data", null);
    }

    private static void storeAccounts(String data) {
        GlobalPreferences.sInstance.putString("media_service_account_data", data);
    }

    @Test
    public void restoredAccountIsVisibleBeforeAsyncInitRuns() {
        String data = YouTubeAccount.fromToken("refresh-1").toString();
        storeAccounts(data);
        assertEquals(data, GlobalPreferences.sInstance.getMediaServiceAccountData());

        YouTubeAccountManager manager = YouTubeAccountManager.instance(null);

        Account selected = manager.getSelectedAccount();
        assertNotNull(selected);
        assertEquals("refresh-1", ((YouTubeAccount) selected).getRefreshToken());
    }

    @Test
    public void initDoesNotEraseAccountsAddedAtRuntime() {
        storeAccounts(YouTubeAccount.fromToken("refresh-1").toString());
        YouTubeAccountManager manager = YouTubeAccountManager.instance(null);

        Account selected = manager.getSelectedAccount();
        storeAccounts(YouTubeAccount.fromToken("refresh-2").toString());
        manager.init();

        assertEquals("refresh-1", ((YouTubeAccount) manager.getSelectedAccount()).getRefreshToken());
        assertEquals(selected, manager.getSelectedAccount());
    }

    @Test
    public void noAccountMeansSignedOut() {
        YouTubeAccountManager manager = YouTubeAccountManager.instance(null);

        assertNull(manager.getSelectedAccount());
    }
}
