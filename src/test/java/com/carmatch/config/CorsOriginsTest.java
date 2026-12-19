package com.carmatch.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.support.ResourcePropertySource;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CorsOriginsTest {

    @Test
    void splitsAndTrims() {
        assertEquals(List.of("https://a.example", "http://localhost:5173"),
                SecurityConfig.parseOrigins(" https://a.example , http://localhost:5173,"));
        assertEquals(List.of(), SecurityConfig.parseOrigins(""));
    }

    @ParameterizedTest
    @ValueSource(strings = {"*", "https://*.example.com", "https://a.example/", "https://a.example/home", "a.example"})
    void anythingButAnExactOriginStopsStartup(String value) {
        String message = assertThrows(IllegalStateException.class,
                () -> SecurityConfig.parseOrigins("http://localhost:5173," + value)).getMessage();
        assertTrue(message.contains("CORS_ALLOWED_ORIGINS"), message);
    }

    /** Reads the real property files: prod requires the variable, dev has a default. */
    @ParameterizedTest
    @CsvSource({"dev, http://localhost:5173, false", "prod, '', true"})
    void defaultsPerProfile(String profile, String origins, boolean required) throws Exception {
        MockEnvironment environment = new MockEnvironment();
        environment.getPropertySources().addLast(
                new ResourcePropertySource("classpath:application-" + profile + ".properties"));
        environment.getPropertySources().addLast(
                new ResourcePropertySource("classpath:application.properties"));
        assertEquals(origins, environment.getProperty("app.cors.allowed-origins"));
        List<String> names = List.of(environment.getProperty("app.required-env").split("\\s*,\\s*"));
        assertEquals(required, names.contains("CORS_ALLOWED_ORIGINS"));
        assertTrue(names.contains("REDIS_URL"), names.toString());
    }
}
