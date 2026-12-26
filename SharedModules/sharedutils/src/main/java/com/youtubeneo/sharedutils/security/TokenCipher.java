package com.youtubeneo.sharedutils.security;

import android.os.Build;
import android.security.KeyPairGeneratorSpec;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import com.youtubeneo.sharedutils.mylogger.Log;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.SecureRandom;
import java.util.Calendar;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.security.auth.x500.X500Principal;

import android.util.Base64;

/**
 * Encrypts stored OAuth tokens with a key that never leaves Android Keystore.
 *
 * API 23+: AES-256/GCM key in Android Keystore (format {@code enc:v1:}).
 * API 18-22: RSA-OAEP key in Android Keystore wraps a random AES key per value
 * (format {@code enc:v1r:}). API 17 has no Android Keystore, so values stay in the
 * legacy plaintext format for compatibility.
 *
 * Decryption of a legacy plaintext value returns it unchanged, which lets callers migrate
 * old sessions without logging the user out.
 */
public final class TokenCipher {
    private static final String TAG = TokenCipher.class.getSimpleName();
    public static final String PREFIX_AES = "enc:v1:";
    public static final String PREFIX_RSA = "enc:v1r:";
    private static final String KEYSTORE = "AndroidKeyStore";
    private static final String AES_ALIAS = "youtube_neo_oauth_aes";
    private static final String RSA_ALIAS = "youtube_neo_oauth_rsa";
    private static final int GCM_IV_BYTES = 12;
    private static final int GCM_TAG_BITS = 128;
    private static final int CBC_IV_BYTES = 16;
    private static final int DATA_KEY_BYTES = 32;
    private static final int RSA_KEY_BITS = 2048;
    private static final int KEY_VALIDITY_YEARS = 30;

    /** Test seam: replaces Android Keystore with an in-memory key provider. */
    public interface KeyProvider {
        boolean useAesGcm();
        SecretKey aesKey() throws Exception;
        KeyPair rsaKey() throws Exception;
    }

    private static volatile KeyProvider sOverrideProvider;
    private static volatile KeyProvider sAndroidProvider;

    private TokenCipher() {
    }

    public static void setKeyProviderForTests(KeyProvider provider) {
        sOverrideProvider = provider;
    }

    public static void resetKeyProviderForTests() {
        sOverrideProvider = null;
    }

    public static boolean isProtected(String value) {
        return value != null && (value.startsWith(PREFIX_AES) || value.startsWith(PREFIX_RSA));
    }

    /**
     * @return protected string, the original value on API 17, or null when Keystore failed.
     * A null result must not be replaced with plaintext.
     */
    public static String protect(String plaintext) {
        if (plaintext == null || isProtected(plaintext)) {
            return plaintext;
        }

        KeyProvider provider = getProvider();
        if (provider == null) {
            // API 17 has no Android Keystore. Keep legacy plaintext compatibility there.
            return plaintext;
        }
        try {
            if (provider.useAesGcm()) {
                return PREFIX_AES + encryptAesGcm(provider, plaintext);
            }
            return PREFIX_RSA + encryptRsaHybrid(provider, plaintext);
        } catch (Exception e) {
            Log.e(TAG, "Token protection failed: %s", e.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * @return plaintext for a protected or legacy plaintext value; null when decryption fails.
     */
    public static String unprotect(String stored) {
        if (stored == null || !isProtected(stored)) {
            return stored;
        }

        KeyProvider provider = getProvider();
        if (provider == null) {
            Log.e(TAG, "Token decryption failed: Keystore not available");
            return null;
        }
        try {
            if (stored.startsWith(PREFIX_AES)) {
                return decryptAesGcm(provider, stored.substring(PREFIX_AES.length()));
            }
            return decryptRsaHybrid(provider, stored.substring(PREFIX_RSA.length()));
        } catch (Exception e) {
            Log.e(TAG, "Token decryption failed: %s", e.getClass().getSimpleName());
            return null;
        }
    }

    private static KeyProvider getProvider() {
        KeyProvider override = sOverrideProvider;
        if (override != null) {
            return override;
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN_MR2) {
            return null; // Android Keystore exists from API 18
        }
        KeyProvider provider = sAndroidProvider;
        if (provider == null) {
            synchronized (TokenCipher.class) {
                if (sAndroidProvider == null) {
                    sAndroidProvider = new AndroidKeyProvider();
                }
                provider = sAndroidProvider;
            }
        }
        return provider;
    }

    private static String encryptAesGcm(KeyProvider provider, String plaintext) throws Exception {
        // Let the provider/Android Keystore generate the IV. Android Keystore keys reject a
        // caller-supplied IV by default (InvalidAlgorithmParameterException) and expose the
        // generated IV through Cipher.getIV(). Standard AES/GCM providers accept this flow too.
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, provider.aesKey());
        byte[] iv = cipher.getIV();
        if (iv == null || iv.length == 0) {
            throw new IllegalStateException("Missing GCM IV");
        }
        byte[] encrypted = cipher.doFinal(plaintext.getBytes("UTF-8"));
        byte[] payload = new byte[iv.length + encrypted.length];
        System.arraycopy(iv, 0, payload, 0, iv.length);
        System.arraycopy(encrypted, 0, payload, iv.length, encrypted.length);
        return Base64.encodeToString(payload, Base64.NO_WRAP);
    }

    private static String decryptAesGcm(KeyProvider provider, String encoded) throws Exception {
        byte[] payload = Base64.decode(encoded, Base64.NO_WRAP);
        if (payload.length <= GCM_IV_BYTES) {
            throw new IllegalArgumentException("Short ciphertext");
        }
        byte[] iv = new byte[GCM_IV_BYTES];
        byte[] encrypted = new byte[payload.length - GCM_IV_BYTES];
        System.arraycopy(payload, 0, iv, 0, iv.length);
        System.arraycopy(payload, iv.length, encrypted, 0, encrypted.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, provider.aesKey(), new GCMParameterSpec(GCM_TAG_BITS, iv));
        return new String(cipher.doFinal(encrypted), "UTF-8");
    }

    private static String encryptRsaHybrid(KeyProvider provider, String plaintext) throws Exception {
        byte[] dataKey = new byte[DATA_KEY_BYTES];
        new SecureRandom().nextBytes(dataKey);
        byte[] iv = new byte[CBC_IV_BYTES];
        new SecureRandom().nextBytes(iv);

        Cipher aes = Cipher.getInstance("AES/CBC/PKCS5Padding");
        aes.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(dataKey, "AES"), new IvParameterSpec(iv));
        byte[] encrypted = aes.doFinal(plaintext.getBytes("UTF-8"));

        Cipher rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");
        rsa.init(Cipher.ENCRYPT_MODE, provider.rsaKey().getPublic());
        byte[] wrapped = rsa.doFinal(dataKey);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(iv.length);
        out.write(iv);
        out.write((wrapped.length >> 8) & 0xFF);
        out.write(wrapped.length & 0xFF);
        out.write(wrapped);
        out.write(encrypted);
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP);
    }

    private static String decryptRsaHybrid(KeyProvider provider, String encoded) throws Exception {
        byte[] payload = Base64.decode(encoded, Base64.NO_WRAP);
        if (payload.length < 1 + CBC_IV_BYTES + 2) {
            throw new IllegalArgumentException("Short ciphertext");
        }
        int offset = 0;
        int ivLength = payload[offset++] & 0xFF;
        if (ivLength != CBC_IV_BYTES || payload.length < offset + ivLength + 2) {
            throw new IllegalArgumentException("Bad IV");
        }
        byte[] iv = new byte[ivLength];
        System.arraycopy(payload, offset, iv, 0, ivLength);
        offset += ivLength;

        int wrappedLength = ((payload[offset] & 0xFF) << 8) | (payload[offset + 1] & 0xFF);
        offset += 2;
        if (wrappedLength <= 0 || payload.length < offset + wrappedLength) {
            throw new IllegalArgumentException("Bad wrapped key");
        }
        byte[] wrapped = new byte[wrappedLength];
        System.arraycopy(payload, offset, wrapped, 0, wrappedLength);
        offset += wrappedLength;

        Cipher rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-1AndMGF1Padding");
        rsa.init(Cipher.DECRYPT_MODE, provider.rsaKey().getPrivate());
        byte[] dataKey = rsa.doFinal(wrapped);

        Cipher aes = Cipher.getInstance("AES/CBC/PKCS5Padding");
        aes.init(Cipher.DECRYPT_MODE, new SecretKeySpec(dataKey, "AES"), new IvParameterSpec(iv));
        byte[] plain = aes.doFinal(payload, offset, payload.length - offset);
        return new String(plain, "UTF-8");
    }

    private static final class AndroidKeyProvider implements KeyProvider {
        @Override
        public boolean useAesGcm() {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.M;
        }

        @Override
        public SecretKey aesKey() throws Exception {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
                throw new IllegalStateException("AES Keystore key needs API 23");
            }
            KeyStore keyStore = KeyStore.getInstance(KEYSTORE);
            keyStore.load(null);
            if (keyStore.containsAlias(AES_ALIAS)) {
                return (SecretKey) keyStore.getKey(AES_ALIAS, null);
            }
            KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE);
            generator.init(new KeyGenParameterSpec.Builder(AES_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build());
            return generator.generateKey();
        }

        @Override
        @SuppressWarnings("deprecation")
        public KeyPair rsaKey() throws Exception {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN_MR2) {
                throw new IllegalStateException("Android Keystore needs API 18");
            }
            KeyStore keyStore = KeyStore.getInstance(KEYSTORE);
            keyStore.load(null);
            if (keyStore.containsAlias(RSA_ALIAS)) {
                java.security.cert.Certificate certificate = keyStore.getCertificate(RSA_ALIAS);
                return new KeyPair(certificate.getPublicKey(),
                        (java.security.PrivateKey) keyStore.getKey(RSA_ALIAS, null));
            }
            KeyPairGenerator generator = KeyPairGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_RSA, KEYSTORE);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                generator.initialize(new KeyGenParameterSpec.Builder(RSA_ALIAS,
                        KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                        .setDigests(KeyProperties.DIGEST_SHA1)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                        .setKeySize(RSA_KEY_BITS)
                        .build());
            } else {
                Calendar start = Calendar.getInstance();
                Calendar end = Calendar.getInstance();
                end.add(Calendar.YEAR, KEY_VALIDITY_YEARS);
                android.content.Context context =
                        com.youtubeneo.sharedutils.prefs.GlobalPreferences.context();
                if (context == null) {
                    throw new IllegalStateException("No context for Keystore key");
                }
                generator.initialize(new KeyPairGeneratorSpec.Builder(context)
                        .setAlias(RSA_ALIAS)
                        .setSubject(new X500Principal("CN=YouTube Neo OAuth"))
                        .setSerialNumber(BigInteger.ONE)
                        .setStartDate(start.getTime())
                        .setEndDate(end.getTime())
                        .setKeySize(RSA_KEY_BITS)
                        .build());
            }
            return generator.generateKeyPair();
        }
    }
}
