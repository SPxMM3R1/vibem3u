package cl.streambox.tv;

import org.junit.Test;

import java.io.IOException;
import java.net.InetAddress;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public final class PublicStreamPolicyTest {
    @Test
    public void rejectsPrivateLoopbackLinkLocalAndMetadataAddresses() throws Exception {
        assertFalse(PublicStreamPolicy.isPublic(InetAddress.getByName("127.0.0.1")));
        assertFalse(PublicStreamPolicy.isPublic(InetAddress.getByName("10.0.0.8")));
        assertFalse(PublicStreamPolicy.isPublic(InetAddress.getByName("192.168.1.20")));
        assertFalse(PublicStreamPolicy.isPublic(InetAddress.getByName("169.254.169.254")));
        assertFalse(PublicStreamPolicy.isPublic(InetAddress.getByName("fc00::1")));
    }

    @Test
    public void acceptsPublicIpv4AndIpv6Addresses() throws Exception {
        assertTrue(PublicStreamPolicy.isPublic(InetAddress.getByName("1.1.1.1")));
        assertTrue(PublicStreamPolicy.isPublic(InetAddress.getByName("2606:4700:4700::1111")));
    }

    @Test
    public void rejectsLocalAndNonPublicLiteralHostsWithoutDns() {
        assertThrows(IOException.class, () -> PublicStreamPolicy.requirePublicHostName("localhost"));
        assertThrows(IOException.class, () -> PublicStreamPolicy.requirePublicHostName("localhost."));
        assertThrows(IOException.class, () -> PublicStreamPolicy.requirePublicHostName("tv.local"));
        assertThrows(IOException.class, () -> PublicStreamPolicy.requirePublicHostName("127.0.0.1"));
        assertThrows(IOException.class, () -> PublicStreamPolicy.requirePublicHostName("127.1"));
        assertThrows(IOException.class, () -> PublicStreamPolicy.requirePublicHostName("2130706433"));
        assertThrows(IOException.class, () -> PublicStreamPolicy.requirePublicHostName("10.0.0.8"));
        assertThrows(IOException.class, () -> PublicStreamPolicy.requirePublicHostName("169.254.169.254"));
        assertThrows(IOException.class, () -> PublicStreamPolicy.requirePublicHostName("192.168.1.20"));
        assertThrows(IOException.class, () -> PublicStreamPolicy.requirePublicHostName("::1"));
        assertThrows(IOException.class, () -> PublicStreamPolicy.requirePublicHostName("[::1]"));
        assertThrows(IOException.class, () -> PublicStreamPolicy.requirePublicHostName("fe80::1"));
        assertThrows(IOException.class, () -> PublicStreamPolicy.requirePublicHostName("fc00::1"));
    }

    @Test
    public void acceptsPublicNamesAndLiteralsWithoutDns() throws Exception {
        PublicStreamPolicy.requirePublicHostName("madelymaine.xyz");
        PublicStreamPolicy.requirePublicHostName("cdn.example.com");
        PublicStreamPolicy.requirePublicHostName("1.1.1.1");
        PublicStreamPolicy.requirePublicHostName("2606:4700:4700::1111");
        PublicStreamPolicy.requirePublicHostName("[2606:4700:4700::1111]");
    }
}
