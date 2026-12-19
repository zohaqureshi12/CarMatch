package com.carmatch.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.*;

class RequiredEnvCheckTest {

    private final MockEnvironment environment = new MockEnvironment()
            .withProperty(RequiredEnvCheck.PROPERTY, "DB_URL, DB_PASSWORD,JWT_SECRET");

    private void check() {
        new RequiredEnvCheck().postProcessEnvironment(environment, null);
    }

    @Test
    void missingAndBlankVariablesAreAllNamedWithoutShowingValues() {
        environment.setProperty("DB_PASSWORD", "   ");
        environment.setProperty("JWT_SECRET", "do-not-show-me");
        environment.setActiveProfiles("prod");

        String message = assertThrows(IllegalStateException.class, this::check).getMessage();

        assertTrue(message.contains("DB_URL, DB_PASSWORD"), message);
        assertTrue(message.contains("prod"), message);
        assertFalse(message.contains("JWT_SECRET"), message);
        assertFalse(message.contains("do-not-show-me"), message);
    }

    @Test
    void passesWhenEverythingIsSet() {
        environment.setProperty("DB_URL", "a");
        environment.setProperty("DB_PASSWORD", "b");
        environment.setProperty("JWT_SECRET", "c");
        assertDoesNotThrow(this::check);
    }

    @Test
    void passesWhenNothingIsRequired() {
        environment.setProperty(RequiredEnvCheck.PROPERTY, "");
        assertDoesNotThrow(this::check);
    }
}
