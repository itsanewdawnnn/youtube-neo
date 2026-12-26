package com.youtubeneo.app.common.proxy;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.view.ContextThemeWrapper;
import android.view.View;
import android.widget.EditText;
import android.widget.RadioGroup;

import android.preference.PreferenceManager;

import androidx.appcompat.app.AlertDialog;

import com.youtubeneo.sharedutils.security.TokenCipher;
import com.youtubeneo.app.common.R;
import com.youtubeneo.app.common.prefs.AppPrefs;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;

import java.net.Authenticator;
import java.security.KeyPair;
import java.security.KeyPairGenerator;

import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class ProxySettingsTest {
    private static final String PLAIN_URI = "http://user:secret@10.0.0.2:8080";

    private static final class TestKeyProvider implements TokenCipher.KeyProvider {
        private final SecretKey mAesKey;

        TestKeyProvider() throws Exception {
            KeyGenerator generator = KeyGenerator.getInstance("AES");
            generator.init(256);
            mAesKey = generator.generateKey();
        }

        @Override
        public boolean useAesGcm() {
            return true;
        }

        @Override
        public SecretKey aesKey() {
            return mAesKey;
        }

        @Override
        public KeyPair rsaKey() throws Exception {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        }
    }

    private Context mContext;
    private SharedPreferences mRawPrefs;

    @Before
    public void setUp() throws Exception {
        TokenCipher.setKeyProviderForTests(new TestKeyProvider());
        mContext = RuntimeEnvironment.getApplication();
        // Robolectric creates a new Application per test, so drop the singleton that holds prefs
        // bound to the previous Application instance.
        ReflectionHelpers.setStaticField(AppPrefs.class, "sInstance", null);
        mRawPrefs = PreferenceManager.getDefaultSharedPreferences(mContext);
        mRawPrefs.edit().clear().commit();
        ProxyManagerTestSupport.clearSystemProxy();
    }

    @After
    public void tearDown() {
        TokenCipher.resetKeyProviderForTests();
        ProxyManagerTestSupport.clearSystemProxy();
        mRawPrefs.edit().clear().commit();
    }

    @Test
    public void proxyUriIsEncryptedAtRestAndRoundTrips() {
        AppPrefs prefs = AppPrefs.instance(mContext);
        prefs.setWebProxyUri(PLAIN_URI);

        String stored = mRawPrefs.getString("web_proxy_uri", "");
        assertNotNull(stored);
        assertFalse("stored value must not contain the password", stored.contains("secret"));
        assertTrue(TokenCipher.isProtected(stored));
        assertEquals(PLAIN_URI, prefs.getWebProxyUri());
    }

    @Test
    public void legacyPlaintextProxyUriIsMigrated() {
        mRawPrefs.edit().putString("web_proxy_uri", PLAIN_URI).commit();

        AppPrefs prefs = AppPrefs.instance(mContext);
        assertEquals(PLAIN_URI, prefs.getWebProxyUri());

        String stored = mRawPrefs.getString("web_proxy_uri", "");
        assertTrue(TokenCipher.isProtected(stored));
        assertFalse(stored.contains("secret"));
    }

    @Test
    public void malformedSavedProxyIsDisabledWithoutCrash() {
        AppPrefs prefs = AppPrefs.instance(mContext);
        String[] invalid = {"not a uri", "http:", "http://host-without-port", "direct://x", "://bad"};

        for (String value : invalid) {
            prefs.setWebProxyUri(value);
            prefs.setWebProxyEnabled(true);

            ProxyManager manager = new ProxyManager(mContext);

            assertFalse("enabled for " + value, manager.isProxyEnabled());
            assertEquals("type for " + value, Proxy.Type.DIRECT, manager.getProxyType());
            assertEquals("host for " + value, "", manager.getProxyHost());
            assertEquals("port for " + value, 0, manager.getProxyPort());
            assertEquals("username for " + value, "", manager.getProxyUsername());
            assertEquals("password for " + value, "", manager.getProxyPassword());
        }
    }

    @Test
    public void emptyProxyUriWithEnabledFlagIsDisabled() {
        mRawPrefs.edit().putString("web_proxy_uri", "").putBoolean("web_proxy_enabled", true).commit();

        ProxyManager manager = new ProxyManager(mContext);

        assertFalse(manager.isProxyEnabled());
        assertEquals(Proxy.Type.DIRECT, manager.getProxyType());
    }

    @Test
    public void proxyRoundTripAndDisableToNoProxyDoesNotThrow() {
        ProxyManager manager = new ProxyManager(mContext);
        Proxy proxy = new Proxy(Proxy.Type.HTTP,
                PasswdInetSocketAddress.createUnresolved("10.0.0.3", 3128, "user", "secret"));

        manager.saveProxyInfoToPrefs(proxy, true);

        ProxyManager reloaded = new ProxyManager(mContext);
        assertTrue(reloaded.isProxyEnabled());
        assertEquals(Proxy.Type.HTTP, reloaded.getProxyType());
        assertEquals("10.0.0.3", reloaded.getProxyHost());
        assertEquals(3128, reloaded.getProxyPort());
        assertEquals("user", reloaded.getProxyUsername());
        assertEquals("secret", reloaded.getProxyPassword());

        reloaded.saveProxyInfoToPrefs(null, false);
        assertFalse(reloaded.isProxyEnabled());
        // Getters must stay safe while disabled / when configureSystemProxy switches to NO_PROXY.
        assertNotNull(reloaded.getProxyType());
        reloaded.getProxyHost();
        reloaded.getProxyPort();
        reloaded.getProxyUsername();
        reloaded.getProxyPassword();
        reloaded.getProxyUriString();
    }

    @Test
    public void dialogCancelAndBackDoNotSaveProxy() {
        WebProxyDialog dialog = new WebProxyDialog(themedContext());
        dialog.enable(true);
        AlertDialog alert = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(alert);
        assertTrue(alert.isShowing());

        fillHostPort(alert, "10.0.0.9", "8888");
        alert.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();

        assertFalse(AppPrefs.instance(mContext).isWebProxyEnabled());
        assertEquals("", AppPrefs.instance(mContext).getWebProxyUri());
        assertEquals(Proxy.Type.DIRECT, new ProxyManager(mContext).getProxyType());

        // Simulate the Back key: the dialog is cancelled, not confirmed.
        WebProxyDialog second = new WebProxyDialog(themedContext());
        second.enable(true);
        AlertDialog secondAlert = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(secondAlert);
        fillHostPort(secondAlert, "10.0.0.8", "7777");
        secondAlert.cancel();

        assertFalse(AppPrefs.instance(mContext).isWebProxyEnabled());
        assertEquals("", AppPrefs.instance(mContext).getWebProxyUri());
    }

    @Test
    public void dialogOkSavesProxyAndDisableUsesDirect() {
        WebProxyDialog dialog = new WebProxyDialog(themedContext());
        dialog.enable(true);
        AlertDialog alert = (AlertDialog) ShadowDialog.getLatestDialog();
        assertNotNull(alert);

        fillHostPort(alert, "10.0.0.10", "3128");
        ((EditText) alert.findViewById(R.id.proxy_username)).setText("user");
        ((EditText) alert.findViewById(R.id.proxy_password)).setText("secret");
        alert.getButton(DialogInterface.BUTTON_POSITIVE).performClick();

        AppPrefs prefs = AppPrefs.instance(mContext);
        assertTrue(prefs.isWebProxyEnabled());
        ProxyManager manager = new ProxyManager(mContext);
        assertEquals(Proxy.Type.HTTP, manager.getProxyType());
        assertEquals("10.0.0.10", manager.getProxyHost());
        assertEquals(3128, manager.getProxyPort());
        assertEquals("user", manager.getProxyUsername());
        assertEquals("secret", manager.getProxyPassword());
        assertFalse(mRawPrefs.getString("web_proxy_uri", "").contains("secret"));

        // Turning the proxy off uses Proxy.NO_PROXY (null address) and must not throw.
        new WebProxyDialog(themedContext()).enable(false);
        assertFalse(prefs.isWebProxyEnabled());
        ProxyManager disabled = new ProxyManager(mContext);
        assertFalse(disabled.isProxyEnabled());
        disabled.getProxyHost();
        disabled.getProxyPort();
        disabled.getProxyUriString();
    }

    private Context themedContext() {
        return new ContextThemeWrapper(mContext, R.style.AppDialog);
    }

    private static void fillHostPort(AlertDialog alert, String host, String port) {
        View root = alert.findViewById(R.id.proxy_host);
        assertNotNull(root);
        ((EditText) alert.findViewById(R.id.proxy_host)).setText(host);
        ((EditText) alert.findViewById(R.id.proxy_port)).setText(port);
        ((RadioGroup) alert.findViewById(R.id.proxy_type)).check(R.id.proxy_type_http);
    }

    /** Keeps JVM-global system properties / Authenticator clean between tests. */
    private static final class ProxyManagerTestSupport {
        static void clearSystemProxy() {
            System.clearProperty("http.proxyHost");
            System.clearProperty("http.proxyPort");
            System.clearProperty("https.proxyHost");
            System.clearProperty("https.proxyPort");
            System.clearProperty("socksProxyHost");
            System.clearProperty("socksProxyPort");
            System.clearProperty("http.proxyUser");
            System.clearProperty("http.proxyPassword");
            System.clearProperty("https.proxyUser");
            System.clearProperty("https.proxyPassword");
            System.clearProperty("socksProxyUser");
            System.clearProperty("socksProxyPassword");
            Authenticator.setDefault(null);
        }
    }
}
