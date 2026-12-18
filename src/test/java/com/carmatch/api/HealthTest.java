package com.carmatch.api;

import org.junit.jupiter.api.Test;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class HealthTest extends ApiTest {

    @Test
    void exposesOnlyStatus() throws Exception {
        get("/api/health", null).andExpect(status().isOk())
                .andExpect(content().json("{\"status\":\"UP\"}", true));
    }
}
