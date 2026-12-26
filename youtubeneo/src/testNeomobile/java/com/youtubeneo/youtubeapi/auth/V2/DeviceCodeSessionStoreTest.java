package com.youtubeneo.youtubeapi.auth.V2;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;

import com.youtubeneo.sharedutils.prefs.GlobalPreferences;
import com.youtubeneo.sharedutils.security.TokenCipher;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.ConscryptMode;

import java.security.KeyPair;
import java.security.KeyPairGenerator;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/**
 * Pending device-code session persistence: encrypted at rest, rejected when expired, corrupted
 * or outside the polling window, never saved in plaintext when encryption fails.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class DeviceCodeSessionStoreTest {
    private static final String PREFS = "youtube_neo_device_session";
    private static final String KEY = "session";

    private static final class FakeProvider implements TokenCipher.KeyProvider {
        final SecretKey aesKey;
        final KeyPair rsaKey;

        FakeProvider() throws Exception {
            KeyGenerator generator = KeyGenerator.getInstance("AES");
            generator.init(256);
            aesKey = generator.generateKey();
            KeyPairGenerator rsa = KeyPairGenerator.getInstance("RSA");
            rsa.initialize(2048);
            rsaKey = rsa.generateKeyPair();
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
            return rsaKey;
        }
    }

    private static final class FailingProvider implements TokenCipher.KeyProvider {
        @Override
        public boolean useAesGcm() {
            return true;
        }

        @Override
        public SecretKey aesKey() throws Exception {
            throw new Exception("keystore unavailable");
        }

        @Override
        public KeyPair rsaKey() throws Exception {
            throw new Exception("keystore unavailable");
        }
    }

    private Context mContext;

    @Before
    public void setUp() throws Exception {
        mContext = RuntimeEnvironment.getApplication();
        GlobalPreferences.sInstance = null;
        GlobalPreferences.instance(mContext);
        mContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        TokenCipher.setKeyProviderForTests(new FakeProvider());
    }

    @After
    public void tearDown() {
        mContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().commit();
        TokenCipher.resetKeyProviderForTests();
        GlobalPreferences.sInstance = null;
    }

    private String storedValue() {
        return mContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null);
    }

    @Test
    public void savesEncryptedAndLoadsWhileInsideWindow() {
        long now = 1_000_000L;
        DeviceCodeSessionStore.save(new DeviceCodeSessionStore.Session(
                "device-secret-code", "ABCD-EFGH", 5, now + 300_000L));

        String stored = storedValue();
        assertNotNull(stored);
        assertTrue(TokenCipher.isProtected(stored));
        assertFalse(stored.contains("device-secret-code"));
        assertFalse(stored.contains("ABCD-EFGH"));

        DeviceCodeSessionStore.Session loaded =
                DeviceCodeSessionStore.loadValid(now + 1_000L);
        assertNotNull(loaded);
        assertEquals("device-secret-code", loaded.getDeviceCode());
        assertEquals("ABCD-EFGH", loaded.getUserCode());
        assertEquals(5, loaded.getIntervalSeconds());
        assertEquals(now + 300_000L, loaded.getExpiresAtMs());
    }

    @Test
    public void expiredSessionIsRejectedAndCleared() {
        long now = 1_000_000L;
        DeviceCodeSessionStore.save(new DeviceCodeSessionStore.Session(
                "device-code", "ABCD-EFGH", 5, now + 5_000L));

        assertNull(DeviceCodeSessionStore.loadValid(now + 6_000L));
        assertNull(storedValue());
        assertFalse(DeviceCodeSessionStore.hasValidSession(now + 6_000L));
    }

    @Test
    public void deadlineBeyondPollWindowIsTreatedAsCorrupt() {
        long now = 1_000_000L;
        long tooFar = now + DeviceCodePollPolicy.MAX_POLL_SECONDS * 1000L + 1_000L;
        DeviceCodeSessionStore.save(new DeviceCodeSessionStore.Session(
                "device-code", "ABCD-EFGH", 5, tooFar));

        assertNull(DeviceCodeSessionStore.loadValid(now));
        assertNull(storedValue());
    }

    @Test
    public void corruptStoredValueIsRejectedAndCleared() {
        mContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY, "not-a-valid-session").commit();

        assertNull(DeviceCodeSessionStore.loadValid(1_000_000L));
        assertNull(storedValue());
    }

    @Test
    public void encryptionFailureNeverStoresPlaintext() {
        TokenCipher.setKeyProviderForTests(new FailingProvider());

        DeviceCodeSessionStore.save(new DeviceCodeSessionStore.Session(
                "device-secret-code", "ABCD-EFGH", 5, 9_999_999L));

        assertNull(storedValue());
    }

    @Test
    public void clearForgetsSession() {
        DeviceCodeSessionStore.save(new DeviceCodeSessionStore.Session(
                "device-code", "ABCD-EFGH", 5, 2_000_000L));
        assertNotNull(storedValue());

        DeviceCodeSessionStore.clear();

        assertNull(storedValue());
        assertNull(DeviceCodeSessionStore.loadValid(1_000_000L));
    }
}
