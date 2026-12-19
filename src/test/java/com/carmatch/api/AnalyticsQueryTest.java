package com.carmatch.api;

import com.carmatch.config.DemoDataSeeder;
import com.carmatch.entity.User;
import com.carmatch.enums.Role;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Every analytics endpoint on a real Postgres, against numbers counted by hand.
 * It is 20 December 01:30 in India, which is still 19 December 20:00 in UTC.
 */
@Testcontainers(disabledWithoutDocker = true)
@TestPropertySource(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"})
@Transactional // each test is rolled back
class AnalyticsQueryTest extends ApiTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17");

    @TestConfiguration
    static class FixedTime {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-12-19T20:00:00Z"), ZoneOffset.UTC);
        }
    }

    @Autowired private JdbcTemplate jdbc;
    @Autowired private ObjectProvider<DemoDataSeeder> seeder;
    private User admin;
    private String token;

    @BeforeEach
    void logIn() throws Exception {
        admin = newUser(Role.ADMIN);
        token = login(admin).path("token").asText();
    }

    private JsonNode analytics(String path) throws Exception {
        ResultActions result = get("/api/admin/analytics/" + path, token).andExpect(status().isOk());
        String body = result.andReturn().getResponse().getContentAsString();
        assertFalse(body.contains("NaN") || body.contains("Infinity"), body);
        JsonNode data = data(result);
        assertEquals("2026-12-19T20:00:00Z", data.path("generatedAt").asText());
        return data;
    }

    // ---- Data. All times are UTC, as in the database. ----

    private long user(String createdAt, boolean verified, boolean deleted) {
        return jdbc.queryForObject("""
                INSERT INTO users (name, email, password, role, is_email_verified, is_deleted, created_at)
                VALUES ('Someone', ?, '!', 'USER', ?, ?, CAST(? AS TIMESTAMP)) RETURNING id
                """, Long.class, newEmail(), verified, deleted, createdAt);
    }

    private long session(long userId, String startedAt, String status) {
        return jdbc.queryForObject("""
                INSERT INTO sessions (user_id, started_at, status) VALUES (?, CAST(? AS TIMESTAMP), ?) RETURNING id
                """, Long.class, userId, startedAt, status);
    }

    private void swipe(long session, long car, String direction) {
        jdbc.update("INSERT INTO swipes (session_id, car_id, direction) VALUES (?, ?, ?)", session, car, direction);
    }

    private void suggest(long session, long car, int rank) {
        jdbc.update("INSERT INTO suggestions (session_id, car_id, score, rank_position) VALUES (?, ?, 100, ?)",
                session, car, rank);
    }

    private void answerBudget(long session, String value) {
        jdbc.update("INSERT INTO user_responses (session_id, question_key, answer_value) VALUES (?, 'budget', ?)",
                session, value);
    }

    private long rejectedCar, deletedCar, normalCar;

    private void seed() {
        List<Long> cars = jdbc.queryForList("SELECT id FROM cars ORDER BY id LIMIT 3", Long.class);
        rejectedCar = cars.get(0);
        deletedCar = cars.get(1);
        normalCar = cars.get(2);
        jdbc.update("UPDATE cars SET status = 'REJECTED' WHERE id = ?", rejectedCar);
        jdbc.update("UPDATE cars SET is_deleted = TRUE WHERE id = ?", deletedCar);

        long a = user("2026-12-04 19:30:00", true, false);  // already 5 December in India
        long b = user("2026-11-20 18:30:00", true, false);  // the first moment of the 30 days
        long c = user("2026-11-20 18:29:59", true, false);  // one second too early for them
        user("2026-12-19 19:00:00", false, false);          // today in India, never verified
        user("2026-12-19 10:00:00", true, false);           // verified, never started
        user("2026-12-10 10:00:00", true, true);            // deleted: counts nowhere

        long a1 = session(a, "2026-12-04 19:40:00", "COMPLETED");
        swipe(a1, rejectedCar, "LIKE");
        swipe(a1, deletedCar, "LIKE");
        swipe(a1, normalCar, "PASS");
        suggest(a1, rejectedCar, 1);
        suggest(a1, deletedCar, 2);
        answerBudget(a1, "UNDER_500K");
        answerBudget(a1, "UNDER_500K"); // stored twice, counts once

        long a2 = session(a, "2026-12-15 10:00:00", "ACTIVE");
        swipe(a2, rejectedCar, "LIKE");
        answerBudget(a2, "ABOVE_2M");

        long b1 = session(b, "2026-11-20 18:30:00", "ACTIVE");
        swipe(b1, rejectedCar, "PASS");
        swipe(b1, normalCar, "PASS");
        answerBudget(b1, "UNDER_500K");

        long c1 = session(c, "2026-11-19 10:00:00", "COMPLETED");
        swipe(c1, deletedCar, "LIKE");
        suggest(c1, deletedCar, 1);
        answerBudget(c1, "ABOVE_2M");

        long byAdmin = session(admin.getId(), "2026-12-10 10:00:00", "COMPLETED"); // counts nowhere
        swipe(byAdmin, normalCar, "LIKE");
        suggest(byAdmin, normalCar, 1);
        answerBudget(byAdmin, "1M_TO_2M");
    }

    // ---- Exact numbers ----

    @Test
    void totals() throws Exception {
        seed();
        JsonNode data = analytics("totals");
        assertEquals(5, data.path("users").asInt());
        assertEquals(4, data.path("verifiedUsers").asInt());
        assertEquals(json.readTree("""
                {"PENDING": 0, "APPROVED": 48, "REJECTED": 1, "INACTIVE": 0, "DELETED": 1}"""),
                data.path("carsByStatus"));
        assertEquals(json.readTree("{\"active\": 2, \"completed\": 2}"), data.path("sessions"));
        assertEquals(7, data.path("swipes").asInt());
    }

    @Test
    void growth_usesIndianDaysAndFillsTheEmptyOnes() throws Exception {
        seed();
        JsonNode data = analytics("growth");
        assertEquals("30d", data.path("period").asText());
        assertEquals("Asia/Kolkata", data.path("timezone").asText());

        List<String> busy = new ArrayList<>();
        data.path("days").forEach(day -> {
            if (day.path("newUsers").asInt() + day.path("newSessions").asInt() > 0) {
                busy.add(day.path("date").asText() + " " + day.path("newUsers") + " " + day.path("newSessions"));
            }
        });
        assertEquals(30, data.path("days").size());
        assertEquals("2026-11-21", data.path("days").get(0).path("date").asText());
        assertEquals(List.of("2026-11-21 1 1", "2026-12-05 1 1", "2026-12-15 0 1",
                "2026-12-19 1 0", "2026-12-20 1 0"), busy);

        JsonNode week = analytics("growth?period=7d").path("days");
        assertEquals(7, week.size());
        assertEquals("2026-12-14", week.get(0).path("date").asText());
        assertEquals("2026-12-20", week.get(6).path("date").asText());
    }

    private void assertEngagement(String period, String expected) throws Exception {
        JsonNode data = analytics("engagement?period=" + period);
        String actual = "";
        for (String field : List.of("sessions", "completedSessions", "completionRate",
                "swipes", "likes", "passes", "likeRate", "avgSwipesPerSession")) {
            actual += data.path(field) + " ";
        }
        assertEquals(expected, actual.trim());
    }

    @Test
    void engagement() throws Exception {
        seed();
        assertEngagement("7d", "1 0 0.0 1 1 0 100.0 1.0");
        assertEngagement("30d", "3 1 33.3 6 3 3 50.0 2.0");
        assertEngagement("all", "4 2 50.0 7 4 3 57.1 1.8");
    }

    private static List<String> cars(JsonNode list) {
        List<String> cars = new ArrayList<>();
        list.forEach(car -> cars.add(car.path("carId") + " " + car.path("available") + " " + car.path("likes")
                + " " + car.path("passes") + " " + car.path("likeRate") + " " + car.path("suggestions")));
        return cars;
    }

    @Test
    void popularity_keepsRemovedCarsButMarksThem() throws Exception {
        seed();
        JsonNode data = analytics("cars");
        String rejected = rejectedCar + " false 2 1 66.7 1";
        String deleted = deletedCar + " false 1 0 100.0 1";
        String normal = normalCar + " true 0 2 0.0 0";
        assertEquals(List.of(rejected, deleted), cars(data.path("mostLiked")));
        assertEquals(List.of(normal, rejected), cars(data.path("mostPassed")));
        assertEquals(List.of(rejected, deleted), cars(data.path("mostSuggested")));

        JsonNode all = analytics("cars?period=all");
        assertEquals(deletedCar, all.path("mostSuggested").get(0).path("carId").asLong());
        assertEquals(2, all.path("mostSuggested").get(0).path("suggestions").asInt());
    }

    @Test
    void popularity_showsTenCarsAtMost() throws Exception {
        long session = session(user("2026-12-15 10:00:00", true, false), "2026-12-15 10:00:00", "ACTIVE");
        jdbc.queryForList("SELECT id FROM cars ORDER BY id LIMIT 12", Long.class)
                .forEach(car -> swipe(session, car, "LIKE"));
        assertEquals(10, analytics("cars").path("mostLiked").size());
    }

    @Test
    void preferences() throws Exception {
        seed();
        JsonNode data = analytics("preferences");
        assertEquals(6, data.path("questions").size());
        JsonNode budget = data.path("questions").get(0);
        assertEquals("budget", budget.path("key").asText());
        assertEquals(3, budget.path("answered").asInt());
        assertEquals(json.readTree("""
                [{"value": "UNDER_500K", "count": 2, "percent": 66.7},
                 {"value": "500K_TO_1M", "count": 0, "percent": 0.0},
                 {"value": "1M_TO_2M", "count": 0, "percent": 0.0},
                 {"value": "ABOVE_2M", "count": 1, "percent": 33.3}]"""), budget.path("answers"));
    }

    private void assertFunnel(String period, String... expected) throws Exception {
        List<String> steps = new ArrayList<>();
        analytics("funnel?period=" + period).path("steps").forEach(step -> steps.add(step.path("name").asText()
                + " " + step.path("count") + " " + step.path("percentOfFirst") + " " + step.path("percentOfPrevious")));
        assertEquals(List.of(expected), steps);
    }

    @Test
    void funnel() throws Exception {
        seed();
        assertFunnel("30d", "registered 4 100.0 100.0", "verified 3 75.0 75.0",
                "startedSession 2 50.0 66.7", "completedSession 1 25.0 50.0");
        assertFunnel("all", "registered 5 100.0 100.0", "verified 4 80.0 80.0",
                "startedSession 3 60.0 75.0", "completedSession 2 40.0 66.7");
    }

    // ---- A fresh deploy: the 50 cars and one admin ----

    @Test
    void emptyDatabase_isZeroEverywhere() throws Exception {
        JsonNode totals = analytics("totals");
        assertEquals(50, totals.path("carsByStatus").path("APPROVED").asInt());
        assertEquals(0, totals.path("users").asInt() + totals.path("swipes").asInt()
                + totals.path("sessions").path("active").asInt());

        JsonNode days = analytics("growth").path("days");
        assertEquals(30, days.size());
        days.forEach(day -> assertEquals(0, day.path("newUsers").asInt() + day.path("newSessions").asInt()));

        assertEngagement("all", "0 0 0.0 0 0 0 0.0 0.0");
        for (String list : List.of("mostLiked", "mostPassed", "mostSuggested")) {
            JsonNode cars = analytics("cars").path(list);
            assertTrue(cars.isArray() && cars.isEmpty());
        }
        assertEquals(7, analytics("preferences").path("questions").get(2).path("answers").size());
        assertFunnel("all", "registered 0 0.0 0.0", "verified 0 0.0 0.0",
                "startedSession 0 0.0 0.0", "completedSession 0 0.0 0.0");
        assertNull(seeder.getIfAvailable(), "the demo data needs its own profile");
    }
}
