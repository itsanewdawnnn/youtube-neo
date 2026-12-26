package com.youtubeneo.sharedutils.security;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.os.Build;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class TokenCipherTest {

    private static final class InMemoryProvider implements TokenCipher.KeyProvider {
        final boolean aes;
        final SecretKey aesKey;
        final KeyPair rsaKey;

        InMemoryProvider(boolean aes) throws Exception {
            this.aes = aes;
            KeyGenerator generator = KeyGenerator.getInstance("AES");
            generator.init(256);
            this.aesKey = generator.generateKey();
            KeyPairGenerator rsaGenerator = KeyPairGenerator.getInstance("RSA");
            rsaGenerator.initialize(2048);
            this.rsaKey = rsaGenerator.generateKeyPair();
        }

        @Override
        public boolean useAesGcm() {
            return aes;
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

    private InMemoryProvider mProvider;

    @Before
    public void setUp() throws Exception {
        mProvider = new InMemoryProvider(true);
        TokenCipher.setKeyProviderForTests(mProvider);
    }

    @After
    public void tearDown() {
        TokenCipher.resetKeyProviderForTests();
    }

    @Test
    public void aesGcmRoundTripHidesTokenAndUsesRandomIv() {
        String token = "test-refresh-token";

        String first = TokenCipher.protect(token);
        String second = TokenCipher.protect(token);

        assertTrue(first.startsWith(TokenCipher.PREFIX_AES));
        assertFalse(first.contains(token));
        assertNotEquals("random IV per value", first, second);
        assertEquals(token, TokenCipher.unprotect(first));
        assertEquals(token, TokenCipher.unprotect(second));
    }

    @Test
    public void aesGcmRejectsTamperedCiphertext() {
        String protectedValue = TokenCipher.protect("secret-access-token");
        char last = protectedValue.charAt(protectedValue.length() - 2);
        char replacement = last == 'A' ? 'B' : 'A';
        String tampered = protectedValue.substring(0, protectedValue.length() - 2) + replacement
                + protectedValue.charAt(protectedValue.length() - 1);

        assertNull(TokenCipher.unprotect(tampered));
    }

    @Test
    public void aesGcmRejectsValueEncryptedWithAnotherKey() throws Exception {
        String protectedValue = TokenCipher.protect("secret-access-token");
        TokenCipher.setKeyProviderForTests(new InMemoryProvider(true));

        assertNull(TokenCipher.unprotect(protectedValue));
    }

    @Test
    public void rsaHybridRoundTripSupportsLongAccountList() throws Exception {
        TokenCipher.setKeyProviderForTests(new InMemoryProvider(false));
        StringBuilder accounts = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            accounts.append("account-").append(i).append("|1//refresh-token-").append(i).append("||");
        }
        String plaintext = accounts.toString();

        String protectedValue = TokenCipher.protect(plaintext);

        assertTrue(protectedValue.startsWith(TokenCipher.PREFIX_RSA));
        assertFalse(protectedValue.contains("refresh-token-0"));
        assertEquals(plaintext, TokenCipher.unprotect(protectedValue));
    }

    @Test
    public void legacyPlaintextIsAcceptedForMigration() {
        assertFalse(TokenCipher.isProtected("legacy-account-data"));
        assertEquals("legacy-account-data", TokenCipher.unprotect("legacy-account-data"));
    }

    @Test
    public void alreadyProtectedValueIsNotEncryptedTwice() {
        String once = TokenCipher.protect("secret");

        assertEquals(once, TokenCipher.protect(once));
    }

    @Test
    public void keystoreFailureReturnsNullInsteadOfPlaintext() {
        TokenCipher.setKeyProviderForTests(new FailingProvider());

        assertNull(TokenCipher.protect("secret"));
    }

    @Test
    public void nullPassesThrough() {
        assertNull(TokenCipher.protect(null));
        assertNull(TokenCipher.unprotect(null));
    }

    @Test
    public void api17PassesPlaintextThroughWithoutKeystore() {
        TokenCipher.resetKeyProviderForTests();
        int oldSdk = Build.VERSION.SDK_INT;
        try {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", 17);
            assertEquals("legacy-secret", TokenCipher.protect("legacy-secret"));
            assertNull(TokenCipher.unprotect(TokenCipher.PREFIX_AES + "AAAA"));
        } finally {
            ReflectionHelpers.setStaticField(Build.VERSION.class, "SDK_INT", oldSdk);
        }
    }
}
