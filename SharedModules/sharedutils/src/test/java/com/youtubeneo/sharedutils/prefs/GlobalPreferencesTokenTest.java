package com.youtubeneo.sharedutils.prefs;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;

import com.youtubeneo.sharedutils.helpers.FileHelpers;
import com.youtubeneo.sharedutils.security.TokenCipher;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.File;
import java.security.KeyPair;
import java.security.KeyPairGenerator;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/**
 * E-52: stored refresh tokens are encrypted at rest and old plaintext sessions migrate
 * without a new sign-in.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class GlobalPreferencesTokenTest {
    private static final String REFRESH_TOKEN = "test-refresh-token";

    private static final class TestProvider implements TokenCipher.KeyProvider {
        final SecretKey aesKey;

        TestProvider() throws Exception {
            KeyGenerator generator = KeyGenerator.getInstance("AES");
            generator.init(256);
            aesKey = generator.generateKey();
        }

        @Override
        public boolean useAesGcm() {
            return true;
        }

        @Override
        public SecretKey aesKey() {
            return aesKey;
        }

        @Override
        public KeyPair rsaKey() {
            return null;
        }
    }

    private Application mApp;
    private GlobalPreferences mPrefs;
    private File mFile;

    @Before
    public void setUp() throws Exception {
        TokenCipher.setKeyProviderForTests(new TestProvider());
        GlobalPreferences.sInstance = null;
        mApp = RuntimeEnvironment.getApplication();
        mPrefs = GlobalPreferences.instance(mApp);
        mFile = new File(new File(mApp.getFilesDir(), "global_prefs"), "media_service_account_data");
    }

    @After
    public void tearDown() {
        TokenCipher.resetKeyProviderForTests();
        GlobalPreferences.sInstance = null;
    }

    @Test
    public void legacyPlaintextSessionIsReadAndMigratedToCiphertext() {
        String legacy = "1|Name|avatar|true|" + REFRESH_TOKEN + "|mail|true";
        FileHelpers.stringToFile(legacy, mFile);

        assertEquals(legacy, mPrefs.getMediaServiceAccountData());

        String stored = FileHelpers.getFileContents(mFile);
        assertTrue(stored.startsWith(TokenCipher.PREFIX_AES));
        assertFalse(stored.contains(REFRESH_TOKEN));
        assertEquals(legacy, mPrefs.getMediaServiceAccountData());
    }

    @Test
    public void newSessionIsStoredEncryptedAndReadBack() {
        String accounts = "1|Name|avatar|true|" + REFRESH_TOKEN + "|mail|true";

        mPrefs.setMediaServiceAccountData(accounts);

        String stored = FileHelpers.getFileContents(mFile);
        assertTrue(stored.startsWith(TokenCipher.PREFIX_AES));
        assertFalse(stored.contains(REFRESH_TOKEN));
        assertEquals(accounts, mPrefs.getMediaServiceAccountData());
    }

    @Test
    public void undecryptableValueReturnsNullInsteadOfCrashing() {
        FileHelpers.stringToFile(TokenCipher.PREFIX_AES + "not-valid-base64", mFile);

        assertNull(mPrefs.getMediaServiceAccountData());
    }

    @Test
    public void oauth2AccountDataIsProtectedToo() {
        mPrefs.setOAuth2AccountData("refresh=" + REFRESH_TOKEN);
        assertFalse(mPrefs.getOAuth2AccountData().isEmpty());
        File file = new File(new File(mApp.getFilesDir(), "global_prefs"), "oauth2_account_data");
        String stored = FileHelpers.getFileContents(file);
        assertTrue(stored.startsWith(TokenCipher.PREFIX_AES));
        assertFalse(stored.contains(REFRESH_TOKEN));
    }
}
