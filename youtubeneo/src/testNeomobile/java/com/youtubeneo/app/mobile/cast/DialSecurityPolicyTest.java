package com.youtubeneo.app.mobile.cast;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** E-19: DIAL URLs and SSDP replies must stay on the local network. */
public class DialSecurityPolicyTest {
    @Test
    public void acceptsPrivateLinkLocalAndLoopbackAddresses() {
        assertTrue(DialSecurityPolicy.isLocalHttpUrl("http://192.168.1.20:8090/dd.xml"));
        assertTrue(DialSecurityPolicy.isLocalHttpUrl("http://10.0.0.5/apps/YouTube"));
        assertTrue(DialSecurityPolicy.isLocalHttpUrl("http://172.16.5.2:8090/dd.xml"));
        assertTrue(DialSecurityPolicy.isLocalHttpUrl("http://169.254.10.2:8090/dd.xml"));
        assertTrue(DialSecurityPolicy.isLocalHttpUrl("http://127.0.0.1:8090/dd.xml"));
        assertTrue(DialSecurityPolicy.isLocalHttpUrl("http://[fd00::1]:8090/dd.xml"));
        assertTrue(DialSecurityPolicy.isLocalHttpUrl("http://[fe80::1]:8090/dd.xml"));
        assertTrue(DialSecurityPolicy.isLocalHttpUrl("https://192.168.1.20/dd.xml"));
    }

    @Test
    public void rejectsPublicAndNonHttpUrls() {
        assertFalse(DialSecurityPolicy.isLocalHttpUrl("http://8.8.8.8:8090/dd.xml"));
        assertFalse(DialSecurityPolicy.isLocalHttpUrl("http://192.0.2.10/dd.xml"));
        assertFalse(DialSecurityPolicy.isLocalHttpUrl("http://172.32.0.1/dd.xml"));
        assertFalse(DialSecurityPolicy.isLocalHttpUrl("http://[2001:4860:4860::8888]:8090/dd.xml"));
        assertFalse(DialSecurityPolicy.isLocalHttpUrl("ftp://192.168.1.20/dd.xml"));
        assertFalse(DialSecurityPolicy.isLocalHttpUrl("file:///etc/hosts"));
        assertFalse(DialSecurityPolicy.isLocalHttpUrl("http://user:pass@192.168.1.20/dd.xml"));
        assertFalse(DialSecurityPolicy.isLocalHttpUrl("http://0.0.0.0:8090/dd.xml"));
        assertFalse(DialSecurityPolicy.isLocalHttpUrl("http://239.255.255.250/dd.xml"));
        assertFalse(DialSecurityPolicy.isLocalHttpUrl("not a url"));
        assertFalse(DialSecurityPolicy.isLocalHttpUrl(null));
        assertFalse(DialSecurityPolicy.isLocalHttpUrl(""));
    }
}
