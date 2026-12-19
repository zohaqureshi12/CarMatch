package com.carmatch.api;

import com.carmatch.enums.Role;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class CarSearchValidationTest extends ApiTest {

    private String token;

    @BeforeEach
    void logIn() throws Exception {
        token = login(newUser(Role.ADMIN)).path("token").asText();
    }

    @ParameterizedTest
    @ValueSource(strings = {"sortBy=nothing", "sortBy=status", "page=-1", "size=0", "size=101",
            "page=2147483647&size=100"})
    void badSortOrPage_returns400(String query) throws Exception {
        get("/api/cars?" + query, token).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("error"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "price", "year", "brand", "model", "mileage", "seatingCapacity"})
    void allowedSorts_work(String sortBy) throws Exception {
        get("/api/cars?size=100&sortDir=desc&sortBy=" + sortBy, token).andExpect(status().isOk());
    }

    @Test
    void userListIsLimitedToo() throws Exception {
        get("/api/admin/users?size=0", token).andExpect(status().isBadRequest());
        get("/api/admin/users?size=10", token).andExpect(status().isOk());
    }
}
