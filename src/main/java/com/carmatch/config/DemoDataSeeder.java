package com.carmatch.config;

import com.carmatch.service.SessionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Invented users and sessions of the last 30 days, so the analytics have something to show locally.
 * Runs only with the profile "demo-data", refuses to run with "prod", and only writes to a database
 * on this machine. tools/demo-data/wipe.sql removes everything again.
 *
 * The users cannot log in (their password is not a valid hash) and get no email: example.invalid
 * can never exist.
 */
@Component
@Profile("demo-data")
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    static final String EMAIL_DOMAIN = "@example.invalid";
    private static final String NO_PASSWORD = "!";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final int DAYS = 30;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final SessionService sessions;
    private final Clock clock;

    private final Random random = new Random(42); // the same data every time, apart from the dates

    public DemoDataSeeder(Environment environment, JdbcTemplate jdbc, PlatformTransactionManager transactions,
                          SessionService sessions, Clock clock) {
        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            throw new IllegalStateException("The profile demo-data must never be used together with prod.");
        }
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactions);
        this.sessions = sessions;
        this.clock = clock;
    }

    /** localhost, or "postgres": the database's name inside docker compose. */
    static boolean isLocal(String jdbcUrl) {
        return jdbcUrl.matches("jdbc:postgresql://(localhost|127\\.0\\.0\\.1|postgres)(:\\d+)?/[^,]*");
    }

    @Override
    public void run(ApplicationArguments args) {
        String url = jdbc.execute((Connection connection) -> connection.getMetaData().getURL());
        if (!isLocal(url)) {
            throw new IllegalStateException("The profile demo-data only writes to a database on this machine.");
        }
        if (jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE email LIKE '%' || ?", Long.class, EMAIL_DOMAIN) > 0) {
            log.info("Demo data is already there. Run tools/demo-data/wipe.sql first to create it again.");
            return;
        }
        int users = transaction.execute(status -> seed()); // all or nothing
        log.info("Created demo data: {} users who cannot log in.", users);
    }

    private int seed() {
        List<Long> cars = jdbc.queryForList(
                "SELECT id FROM cars WHERE status = 'APPROVED' AND NOT is_deleted ORDER BY id", Long.class);
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        int users = 0;

        for (int day = 0; day < DAYS; day++) {
            // Slowly more per day, with quiet days in between
            int signUps = random.nextInt(2 + day / 8);
            for (int i = 0; i < signUps; i++) {
                LocalDateTime registered = today.minusDays(DAYS - 1 - day)
                        .atTime(8 + random.nextInt(15), random.nextInt(60), random.nextInt(60))
                        .atZone(INDIA).withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
                boolean verified = chance(85);
                boolean starts = verified && chance(80);
                if (registered.isBefore(now)) {
                    long user = insertUser(++users, registered, verified);
                    if (starts) {
                        seedSessions(user, registered.plusMinutes(2 + random.nextInt(20)), now, cars);
                    }
                }
            }
        }
        return users;
    }

    /** One to three sessions. Only the last one can be unfinished, as in the app. */
    private void seedSessions(long user, LocalDateTime start, LocalDateTime now, List<Long> cars) {
        for (int i = 0; i < 3 && start.plusMinutes(10).isBefore(now); i++) {
            boolean completed = chance(72);
            seedSession(user, start, completed, cars);
            if (!completed || chance(60)) {
                return;
            }
            start = start.plusDays(1 + random.nextInt(6)).plusMinutes(random.nextInt(90));
        }
    }

    private void seedSession(long user, LocalDateTime start, boolean completed, List<Long> cars) {
        int swipes = !completed ? random.nextInt(13) : chance(75) ? 20 : 5 + random.nextInt(15);
        swipes = Math.min(swipes, cars.size());
        LocalDateTime end = start.plusMinutes(1).plusSeconds(6L * swipes);

        Long session = jdbc.queryForObject("""
                INSERT INTO sessions (user_id, status, started_at, completed_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id
                """, Long.class, user, completed ? "COMPLETED" : "ACTIVE", start, completed ? end : null, start, end);

        for (Map<String, Object> question : sessions.getQuestions()) {
            List<?> options = (List<?>) question.get("options");
            // The smaller of two picks, so the first answers are the more popular ones
            int answer = Math.min(random.nextInt(options.size()), random.nextInt(options.size()));
            jdbc.update("""
                    INSERT INTO user_responses (session_id, question_key, answer_value, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?)
                    """, session, question.get("questionKey"), options.get(answer), start, start);
        }

        List<Long> shown = new ArrayList<>(cars);
        Collections.shuffle(shown, random);
        List<Object[]> rows = new ArrayList<>();
        List<Long> liked = new ArrayList<>();
        for (int i = 0; i < swipes; i++) {
            Long car = shown.get(i);
            boolean like = chance(appeal(cars, car));
            if (like) {
                liked.add(car);
            }
            LocalDateTime time = start.plusMinutes(1).plusSeconds(6L * i);
            rows.add(new Object[]{session, car, like ? "LIKE" : "PASS", time, time, time});
        }
        jdbc.batchUpdate("""
                INSERT INTO swipes (session_id, car_id, direction, swiped_at, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, rows);

        // Saved when the user opens the results, and not everyone does
        if (completed && chance(85)) {
            liked.sort(Comparator.comparing((Long car) -> -appeal(cars, car)));
            for (int i = 0; i < Math.min(3, liked.size()); i++) {
                jdbc.update("""
                        INSERT INTO suggestions (session_id, car_id, score, rank_position, reasoning, created_at, updated_at)
                        VALUES (?, ?, ?, ?, 'Demo data', ?, ?)
                        """, session, liked.get(i), 105.0 - 10 * i, i + 1, end, end);
            }
        }
    }

    private long insertUser(int number, LocalDateTime registered, boolean verified) {
        return jdbc.queryForObject("""
                INSERT INTO users (name, email, password, role, is_active, is_email_verified, created_at, updated_at)
                VALUES (?, ?, ?, 'USER', TRUE, ?, ?, ?) RETURNING id
                """, Long.class, "Demo User " + number, "demo" + number + EMAIL_DOMAIN, NO_PASSWORD,
                verified, registered, registered);
    }

    /** How likely a car is to be liked: 20 to 80 percent, always the same for the same car. */
    private static int appeal(List<Long> cars, Long car) {
        return 20 + cars.indexOf(car) * 37 % 61;
    }

    private boolean chance(int percent) {
        return random.nextInt(100) < percent;
    }
}
