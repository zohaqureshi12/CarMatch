package com.carmatch.api;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** The allowed origins are in application-test.properties. */
class CorsTest extends ApiTest {

    private ResultActions preflight(String origin) throws Exception {
        return mvc.perform(options("/api/auth/login").header("Origin", origin)
                .header("Access-Control-Request-Method", "POST"));
    }

    @Test
    void everyConfiguredOriginIsAllowed() throws Exception {
        for (String origin : new String[]{"https://one.example", "https://two.example"}) {
            preflight(origin).andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", origin));
        }
    }

    @Test
    void otherOriginsAreNot() throws Exception {
        for (String origin : new String[]{"https://car-match-test.vercel.app", "http://localhost:3000"}) {
            preflight(origin).andExpect(status().isForbidden())
                    .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        }
    }
}
