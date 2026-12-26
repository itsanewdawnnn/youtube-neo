package com.youtubeneo.app.mobile;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.youtubeneo.sharedutils.security.TokenCipher;
import com.youtubeneo.app.common.proxy.PasswdInetSocketAddress;
import com.youtubeneo.app.common.proxy.Proxy;
import com.youtubeneo.app.common.prefs.AppPrefs;
import com.youtubeneo.app.common.proxy.ProxyManager;
import com.youtubeneo.app.common.proxy.WebProxyDialog;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** On-device checks for Android Keystore storage and a real proxy connection. */
@RunWith(AndroidJUnit4.class)
public class ProxyRuntimeTest {
    private Context mContext;
    private SharedPreferences mRawPrefs;

    @Before
    public void setUp() {
        mContext = InstrumentationRegistry.getInstrumentation().getTargetContext();
        mRawPrefs = PreferenceManager.getDefaultSharedPreferences(mContext);
        clearProxy();
    }

    @After
    public void tearDown() {
        clearProxy();
    }

    private void clearProxy() {
        mRawPrefs.edit().remove("web_proxy_uri").remove("web_proxy_enabled").commit();
    }

    @Test
    public void androidKeystoreEncryptsProxyUriAndMigratesPlaintext() {
        AppPrefs prefs = AppPrefs.instance(mContext);
        String plain = "http://user:secret@10.0.0.2:8080";

        prefs.setWebProxyUri(plain);

        String stored = mRawPrefs.getString("web_proxy_uri", "");
        assertTrue("real Android Keystore must be used", TokenCipher.isProtected(stored));
        assertNotEquals(plain, stored);
        assertFalse(stored.contains("secret"));
        assertEquals(plain, prefs.getWebProxyUri());

        // Legacy plaintext value is read once and rewritten in protected form.
        mRawPrefs.edit().putString("web_proxy_uri", plain).commit();
        assertEquals(plain, prefs.getWebProxyUri());
        String migrated = mRawPrefs.getString("web_proxy_uri", "");
        assertTrue(TokenCipher.isProtected(migrated));
        assertFalse(migrated.contains("secret"));
    }

    @Test
    public void malformedProxyPrefsDisableProxyWithoutCrash() {
        AppPrefs prefs = AppPrefs.instance(mContext);
        prefs.setWebProxyUri("not a uri");
        prefs.setWebProxyEnabled(true);

        ProxyManager manager = new ProxyManager(mContext);

        assertFalse(manager.isProxyEnabled());
        assertEquals(Proxy.Type.DIRECT, manager.getProxyType());
        assertEquals("", manager.getProxyHost());
        assertEquals("", manager.getProxyPassword());
    }

    @Test
    public void temporaryTestClientConnectsThroughHttpProxyWithCredentials() throws Exception {
        final String expectedAuth = "Basic " + Base64.getEncoder()
                .encodeToString("user:secret".getBytes(StandardCharsets.UTF_8));
        final AtomicReference<String> receivedAuth = new AtomicReference<>();
        final AtomicBoolean sawAbsoluteUri = new AtomicBoolean();
        final ServerSocket server = new ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"));
        final int port = server.getLocalPort();

        Thread serverThread = new Thread(() -> {
            try {
                for (int attempt = 0; attempt < 2; attempt++) {
                    try (Socket client = server.accept()) {
                        client.setSoTimeout(5_000);
                        BufferedReader in = new BufferedReader(new InputStreamReader(
                                client.getInputStream(), StandardCharsets.US_ASCII));
                        String requestLine = in.readLine();
                        if (requestLine != null && requestLine.startsWith("GET http://example.test/")) {
                            sawAbsoluteUri.set(true);
                        }
                        String auth = null;
                        String line;
                        while ((line = in.readLine()) != null && !line.isEmpty()) {
                            if (line.regionMatches(true, 0, "Proxy-Authorization:", 0, 20)) {
                                auth = line.substring(20).trim();
                            }
                        }
                        OutputStream out = client.getOutputStream();
                        if (auth == null) {
                            out.write(("HTTP/1.1 407 Proxy Authentication Required\r\n"
                                    + "Proxy-Authenticate: Basic realm=\"test\"\r\n"
                                    + "Content-Length: 0\r\nConnection: close\r\n\r\n")
                                    .getBytes(StandardCharsets.US_ASCII));
                            out.flush();
                        } else {
                            receivedAuth.set(auth);
                            out.write(("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n"
                                    + "Connection: close\r\n\r\nOK")
                                    .getBytes(StandardCharsets.US_ASCII));
                            out.flush();
                            break;
                        }
                    }
                }
            } catch (Exception e) {
                receivedAuth.set("ERROR: " + e);
            } finally {
                try {
                    server.close();
                } catch (Exception ignored) {
                }
            }
        }, "proxy-test-server");
        serverThread.start();

        try {
            Proxy proxy = new Proxy(Proxy.Type.HTTP,
                    PasswdInetSocketAddress.createUnresolved("127.0.0.1", port, "user", "secret"));
            Method factory = WebProxyDialog.class.getDeclaredMethod("createTestClient", Proxy.class);
            factory.setAccessible(true);
            WebProxyDialog dialog = new WebProxyDialog(mContext);
            OkHttpClient client = (OkHttpClient) factory.invoke(dialog, proxy);
            assertNotNull(client);

            try (Response response = client.newCall(
                    new Request.Builder().url("http://example.test/").build()).execute()) {
                assertEquals(407, response.priorResponse() != null ? response.priorResponse().code() : -1);
                assertEquals(200, response.code());
            }
            assertTrue("proxy must receive an absolute URI", sawAbsoluteUri.get());
            assertEquals(expectedAuth, receivedAuth.get());
        } finally {
            server.close();
            serverThread.join(5_000);
        }
    }
}
