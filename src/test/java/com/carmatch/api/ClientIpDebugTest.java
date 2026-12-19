package com.carmatch.api;

import com.carmatch.enums.Role;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** TEMPORARY, goes away with ClientIpDebugController. */
class ClientIpDebugTest extends ApiTest {

    private static final String PATH = "/api/admin/debug/client-ip";

    @Test
    void onlyForAdmins() throws Exception {
        get(PATH, null).andExpect(status().isUnauthorized());
        get(PATH, login(newUser(Role.USER)).path("token").asText()).andExpect(status().isForbidden());
    }

    @Test
    void adminSeesTheHeadersAndWhatEachHopCountWouldPick() throws Exception {
        String token = login(newUser(Role.ADMIN)).path("token").asText();
        mvc.perform(MockMvcRequestBuilders.get(PATH).header("Authorization", "Bearer " + token)
                        .with(r -> { r.setRemoteAddr("10.9.9.9"); return r; })
                        .header("X-Forwarded-For", "1.1.1.1,  2.2.2.2")
                        .header("CF-Connecting-IP", "2.2.2.2"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.data.remoteAddr").value("10.9.9.9"))
                .andExpect(jsonPath("$.data.xForwardedFor[0]").value("1.1.1.1"))
                .andExpect(jsonPath("$.data.xForwardedFor[1]").value("2.2.2.2"))
                .andExpect(jsonPath("$.data.xForwardedForCount").value(2))
                .andExpect(jsonPath("$.data.cfConnectingIp").value("2.2.2.2"))
                .andExpect(jsonPath("$.data.trueClientIp").value(nullValue()))
                .andExpect(jsonPath("$.data.xRealIp").value(nullValue()))
                .andExpect(jsonPath("$.data.forwarded").value(nullValue()))
                .andExpect(jsonPath("$.data.resolvedIp").value("10.9.9.9")) // 0 hops in tests
                .andExpect(jsonPath("$.data.resolvedIfHops.0").value("10.9.9.9"))
                .andExpect(jsonPath("$.data.resolvedIfHops.1").value("2.2.2.2"))
                .andExpect(jsonPath("$.data.resolvedIfHops.2").value("1.1.1.1"))
                .andExpect(jsonPath("$.data.resolvedIfHops.3").value("10.9.9.9"));
    }

    @Test
    void noHeaders_givesAnEmptyList() throws Exception {
        get(PATH, login(newUser(Role.ADMIN)).path("token").asText()).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.xForwardedFor").isEmpty())
                .andExpect(jsonPath("$.data.xForwardedForCount").value(0));
    }
}
