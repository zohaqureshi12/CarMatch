package com.carmatch.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.junit.jupiter.api.Assertions.*;

class ClientIpResolverTest {

    private static String resolve(int hops, String... forwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.1"); // the proxy
        for (String header : forwardedFor) {
            request.addHeader("X-Forwarded-For", header);
        }
        return new ClientIpResolver(hops).resolve(request);
    }

    @Test
    void zeroHops_ignoresTheHeader() {
        assertEquals("10.0.0.1", resolve(0, "203.0.113.7"));
    }

    /** The client sent 1.2.3.4 itself; the trusted proxies added the rest. */
    @Test
    void spoofedForwardedFor_isIgnored() {
        assertEquals("203.0.113.7", resolve(1, "1.2.3.4, 203.0.113.7"));
        assertEquals("203.0.113.7", resolve(2, "1.2.3.4, 203.0.113.7, 198.51.100.2"));
        assertEquals("203.0.113.7", resolve(1, "1.2.3.4", "203.0.113.7")); // sent as two headers
    }

    @Test
    void missingOrShortHeader_fallsBackToTheConnection() {
        assertEquals("10.0.0.1", resolve(1));
        assertEquals("10.0.0.1", resolve(2, "1.2.3.4"));
        assertEquals("10.0.0.1", resolve(1, "1.2.3.4, "));
    }
}
