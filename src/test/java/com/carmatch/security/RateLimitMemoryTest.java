package com.carmatch.security;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RateLimitMemoryTest {

    private final RateLimitingFilter filter = new RateLimitingFilter(new ClientIpResolver(0));

    private int login(String ip) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/auth/login");
        request.setRemoteAddr(ip);
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, new MockFilterChain());
        return response.getStatus();
    }

    @Test
    void manyAddressesDoNotFillTheMemory() throws Exception {
        for (int i = 0; i < 10_050; i++) {
            login("10." + (i >> 16) + "." + (i >> 8 & 255) + "." + (i & 255));
        }
        assertEquals(10_000, ((Map<?, ?>) ReflectionTestUtils.getField(filter, "buckets")).size());
        // Limits still work when the memory is full
        for (int i = 0; i < 5; i++) {
            assertEquals(200, login("192.168.0.1"));
        }
        assertEquals(429, login("192.168.0.1"));
    }
}
