package com.carmatch.controller;

import com.carmatch.dto.response.ApiResponse;
import com.carmatch.security.ClientIpResolver;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** TEMPORARY: shows which headers the host's proxies send, to choose CLIENT_IP_TRUSTED_HOPS. Remove afterwards. */
@RestController
@SecurityRequirement(name = "bearerAuth")
@PreAuthorize("hasRole('ADMIN')")
public class ClientIpDebugController {

    private final ClientIpResolver resolver;

    public ClientIpDebugController(ClientIpResolver resolver) {
        this.resolver = resolver;
    }

    @GetMapping("/api/admin/debug/client-ip")
    public ResponseEntity<ApiResponse<Map<String, Object>>> clientIp(HttpServletRequest request) {
        List<String> headers = Collections.list(request.getHeaders("X-Forwarded-For"));
        List<String> forwardedFor = headers.isEmpty() ? List.of()
                : Arrays.stream(String.join(",", headers).split(",")).map(String::trim).toList();

        Map<Integer, String> ifHops = new LinkedHashMap<>();
        for (int hops = 0; hops <= 3; hops++) {
            ifHops.put(hops, new ClientIpResolver(hops).resolve(request));
        }

        Map<String, Object> result = new LinkedHashMap<>(); // unlike Map.of, it takes null values
        result.put("remoteAddr", request.getRemoteAddr());
        result.put("xForwardedFor", forwardedFor);
        result.put("xForwardedForCount", forwardedFor.size());
        result.put("cfConnectingIp", request.getHeader("CF-Connecting-IP"));
        result.put("trueClientIp", request.getHeader("True-Client-IP"));
        result.put("xRealIp", request.getHeader("X-Real-IP"));
        result.put("forwarded", request.getHeader("Forwarded"));
        result.put("resolvedIp", resolver.resolve(request));
        result.put("resolvedIfHops", ifHops);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.success("Client IP", result));
    }
}
