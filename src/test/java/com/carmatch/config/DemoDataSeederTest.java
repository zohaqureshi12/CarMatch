package com.carmatch.config;

import com.carmatch.dto.request.LoginRequest;
import com.carmatch.enums.AnalyticsPeriod;
import com.carmatch.exception.InvalidCredentialsException;
import com.carmatch.service.AnalyticsService;
import com.carmatch.service.AuthService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** The app started with the profile demo-data on an empty Postgres. */
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"})
@ActiveProfiles({"test", "demo-data"})
@Testcontainers(disabledWithoutDocker = true)
class DemoDataSeederTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private DemoDataSeeder seeder;
    @Autowired private AnalyticsService analytics;
    @Autowired private AuthService auth;

    private long count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
    }

    @Test
    void seedsOnce_andCanBeWipedWithoutTouchingRealData() throws Exception {
        long users = count("users");
        assertTrue(users > 30, users + " users");
        assertEquals(users, count("users WHERE email LIKE '%@example.invalid' AND password = '!'"));
        assertEquals(0, count("sessions WHERE started_at > now() AT TIME ZONE 'UTC'"), "nothing in the future");
        assertEquals(0, count("sessions s JOIN users u ON u.id = s.user_id WHERE s.started_at < u.created_at"));

        var growth = analytics.growth(AnalyticsPeriod.LAST_30_DAYS);
        assertEquals(users, growth.days().stream().mapToLong(day -> day.newUsers()).sum());
        assertTrue(growth.days().stream().filter(day -> day.newUsers() > 0).count() > 15);
        var funnel = analytics.funnel(AnalyticsPeriod.LAST_30_DAYS).steps();
        for (int i = 1; i < funnel.size(); i++) {
            assertTrue(funnel.get(i).count() < funnel.get(i - 1).count(), funnel.toString());
        }

        LoginRequest login = new LoginRequest();
        login.setEmail(jdbc.queryForObject(
                "SELECT email FROM users WHERE is_email_verified ORDER BY id LIMIT 1", String.class));
        login.setPassword("!");
        assertThrows(InvalidCredentialsException.class, () -> auth.login(login));

        seeder.run(null);
        assertEquals(users, count("users"), "a second start adds nothing");

        Long real = jdbc.queryForObject("""
                INSERT INTO users (name, email, password, role) VALUES ('Real', 'real@example.com', '!', 'USER')
                RETURNING id""", Long.class);
        jdbc.update("INSERT INTO sessions (user_id, status) VALUES (?, 'ACTIVE')", real);
        jdbc.execute(Files.readString(Path.of("tools/demo-data/wipe.sql")));
        assertEquals(1, count("users"));
        assertEquals(1, count("sessions"));
        assertEquals(0, count("swipes") + count("suggestions") + count("user_responses"));
        assertEquals(50, count("cars"));
    }
}
