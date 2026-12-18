package com.carmatch.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** V3 on a database that already has the problem it prevents: several active sessions per user. */
@Testcontainers(disabledWithoutDocker = true)
class DuplicateSessionMigrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17");

    @Test
    void v3ClosesOlderDuplicatesAndKeepsTheNewest() {
        var source = new DriverManagerDataSource(
                postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
        JdbcTemplate jdbc = new JdbcTemplate(source);
        Flyway.configure().dataSource(source).target("2").load().migrate();
        jdbc.execute("insert into users (name, email, password, role) values "
                + "('A', 'a@example.com', 'x', 'USER'), ('B', 'b@example.com', 'x', 'USER')");
        jdbc.execute("insert into sessions (user_id, status) values "
                + "(1, 'ACTIVE'), (1, 'COMPLETED'), (1, 'ACTIVE'), (1, 'ACTIVE'), (2, 'ACTIVE')");

        Flyway.configure().dataSource(source).load().migrate();

        assertEquals(List.of(4L, 5L), jdbc.queryForList(
                "select id from sessions where status = 'ACTIVE' order by id", Long.class));
        assertEquals(2, jdbc.queryForObject("select count(*) from sessions "
                + "where status = 'COMPLETED' and completed_at is not null", Integer.class));
        assertEquals(5, jdbc.queryForObject("select count(*) from sessions", Integer.class));
        assertEquals(0, jdbc.queryForObject("select max(otp_attempts) from users", Integer.class));
    }
}
