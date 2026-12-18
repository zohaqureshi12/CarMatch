package com.carmatch.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.Collections;

/**
 * Finds the client's address. Every proxy adds the address it saw to the END of X-Forwarded-For,
 * and the client can send anything at the start. So only count from the right, and only as many
 * entries as there are proxies we trust. 0 ignores the header.
 * Too low: users share a limit. Too high: the address can be faked.
 */
@Component
public class ClientIpResolver {

    private final int trustedHops;

    public ClientIpResolver(@Value("${app.client-ip.trusted-hops}") int trustedHops) {
        this.trustedHops = trustedHops;
    }

    public String resolve(HttpServletRequest request) {
        if (trustedHops > 0) {
            // The header may be sent several times, which means the same as one long list
            String[] entries = String.join(",", Collections.list(request.getHeaders("X-Forwarded-For")))
                    .split(",");
            int index = entries.length - trustedHops;
            if (index >= 0 && !entries[index].isBlank()) {
                return entries[index].trim();
            }
        }
        return request.getRemoteAddr();
    }
}
