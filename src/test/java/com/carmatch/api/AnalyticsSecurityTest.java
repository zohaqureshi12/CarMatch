package com.carmatch.api;

import com.carmatch.enums.AnalyticsPeriod;
import com.carmatch.enums.Role;
import com.carmatch.service.AnalyticsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.TestPropertySource;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Who may call the analytics, and with which periods. The numbers are in AnalyticsQueryTest. */
@TestPropertySource(properties =
        "spring.datasource.url=jdbc:h2:mem:analytics-security;MODE=PostgreSQL;NON_KEYWORDS=YEAR")
class AnalyticsSecurityTest extends ApiTest {

    private static final String BASE = "/api/admin/analytics/";

    @MockBean private AnalyticsService analytics;

    private String token(Role role) throws Exception {
        return login(newUser(role)).path("token").asText();
    }

    @ParameterizedTest
    @ValueSource(strings = {"totals", "growth", "engagement", "cars", "preferences", "funnel"})
    void onlyAdminsGetIn(String path) throws Exception {
        get(BASE + path, null).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value("error"));
        get(BASE + path, token(Role.USER)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value("error"));
        verifyNoInteractions(analytics);
        get(BASE + path, token(Role.ADMIN)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"growth?period=5d", "engagement?period=5d", "cars?period=ALL", "preferences?period=LAST_7_DAYS",
            "funnel?period=30d,7d"})
    void otherPeriods_return400(String path) throws Exception {
        get(BASE + path, token(Role.ADMIN)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("error"));
        verifyNoInteractions(analytics);
    }

    @Test
    void growthForAll_returns400() throws Exception {
        when(analytics.growth(AnalyticsPeriod.ALL)).thenCallRealMethod();
        get(BASE + "growth?period=all", token(Role.ADMIN)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("period must be one of 7d, 30d"));
    }

    @Test
    void thirtyDaysIsTheDefault() throws Exception {
        get(BASE + "funnel", token(Role.ADMIN)).andExpect(status().isOk());
        verify(analytics).funnel(AnalyticsPeriod.LAST_30_DAYS);
    }
}
