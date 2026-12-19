package com.carmatch.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.*;

/** What keeps the demo data out of production. */
class DemoDataGuardTest {

    @Test
    void refusesToStartWithProd() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod", "demo-data");
        assertThrows(IllegalStateException.class, () -> new DemoDataSeeder(environment, null, null, null, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"jdbc:postgresql://localhost:5434/carmatch", "jdbc:postgresql://postgres:5432/carmatch",
            "jdbc:postgresql://127.0.0.1:5434/carmatch?loggerLevel=OFF"})
    void localDatabases(String url) {
        assertTrue(DemoDataSeeder.isLocal(url));
    }

    @ParameterizedTest
    @ValueSource(strings = {"jdbc:postgresql://db.example.com:5432/postgres?sslmode=require",
            "jdbc:postgresql://postgres.example.com:5432/postgres", "jdbc:postgresql://localhost.example.com/postgres",
            "jdbc:postgresql://localhost:5432,db.example.com:5432/postgres", "jdbc:h2:mem:carmatch"})
    void otherDatabases(String url) {
        assertFalse(DemoDataSeeder.isLocal(url));
    }
}
