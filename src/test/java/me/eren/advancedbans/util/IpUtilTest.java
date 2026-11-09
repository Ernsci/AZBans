package me.eren.advancedbans.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IpUtilTest {

    @Test
    void ipv4NormalizationIsUnchanged() {
        assertEquals("192.168.1.10", IpUtil.normalizeKey("192.168.1.10", 64));
    }

    @Test
    void ipv6TruncatesToSlash64() {
        String key = IpUtil.normalizeKey("2001:0db8:abcd:0012:1234:5678:9abc:def0", 64);
        assertEquals("2001:db8:abcd:12::/64", key);
    }

    @Test
    void ipv6Slash32Truncation() {
        String key = IpUtil.normalizeKey("2001:0db8:abcd:0012:1234:5678:9abc:def0", 32);
        assertEquals("2001:db8::/32", key);
    }

    @Test
    void detectsIpv6() {
        assertTrue(IpUtil.isIpv6("2001:db8::1"));
        assertFalse(IpUtil.isIpv6("192.168.1.1"));
    }

    @Test
    void privateIPv4Ranges() {
        assertTrue(IpUtil.isPrivateOrLoopback("127.0.0.1"));
        assertTrue(IpUtil.isPrivateOrLoopback("10.0.0.5"));
        assertTrue(IpUtil.isPrivateOrLoopback("192.168.1.1"));
        assertTrue(IpUtil.isPrivateOrLoopback("172.16.0.1"));
        assertTrue(IpUtil.isPrivateOrLoopback("172.31.255.255"));
    }

    @Test
    void publicIPv4IsNotPrivate() {
        assertFalse(IpUtil.isPrivateOrLoopback("8.8.8.8"));
        assertFalse(IpUtil.isPrivateOrLoopback("172.32.0.1"));
    }

    @Test
    void ipv6Loopback() {
        assertTrue(IpUtil.isPrivateOrLoopback("::1"));
    }

    @Test
    void maskingHidesLastOctets() {
        assertEquals("192.168.x.x", IpUtil.maskForDisplay("192.168.1.10", false));
        assertEquals("192.168.1.10", IpUtil.maskForDisplay("192.168.1.10", true));
    }
}
