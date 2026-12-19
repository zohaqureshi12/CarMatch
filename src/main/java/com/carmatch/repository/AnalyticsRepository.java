package com.carmatch.repository;

import com.carmatch.dto.response.analytics.PopularityResponse.CarStats;
import com.carmatch.util.Rates;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The numbers behind the admin analytics. Postgres does the counting, only results are loaded.
 * Plain SQL, because JPQL has no FILTER and cannot group by the day in another time zone.
 *
 * Only normal users count: admins can start sessions too, and would distort the numbers.
 * "since" is in UTC like the columns, and null means everything.
 */
@Repository
public class AnalyticsRepository {

    private static final int TOP = 10;

    private static final String NORMAL_USER = "u.role = 'USER' AND NOT u.is_deleted";

    /** The sessions of normal users that started in the period. */
    private static final String SESSIONS = """
            SELECT s.id, s.status, s.started_at
            FROM sessions s JOIN users u ON u.id = s.user_id
            WHERE %s AND (CAST(:since AS TIMESTAMP) IS NULL OR s.started_at >= :since)
            """.formatted(NORMAL_USER);

    private final JdbcClient db;

    public AnalyticsRepository(DataSource dataSource) {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource); // its own, so the timeout applies only here
        jdbc.setQueryTimeout(5);
        db = JdbcClient.create(jdbc);
    }

    private JdbcClient.StatementSpec since(String sql, LocalDateTime since) {
        return db.sql(sql).param("since", since, Types.TIMESTAMP);
    }

    public record UserCounts(long users, long verified) {}

    public UserCounts users() {
        return db.sql("""
                SELECT COUNT(*) AS users, COUNT(*) FILTER (WHERE u.is_email_verified) AS verified
                FROM users u WHERE %s
                """.formatted(NORMAL_USER))
                .query((rs, row) -> new UserCounts(rs.getLong("users"), rs.getLong("verified"))).single();
    }

    /** Statuses without cars are missing. Deleted cars are counted as DELETED only. */
    public Map<String, Long> carsByStatus() {
        Map<String, Long> counts = new HashMap<>();
        db.sql("""
                SELECT CASE WHEN is_deleted THEN 'DELETED' ELSE status END AS state, COUNT(*) AS cars
                FROM cars GROUP BY 1
                """).query(rs -> {
            counts.put(rs.getString("state"), rs.getLong("cars"));
        });
        return counts;
    }

    public record SessionCounts(long sessions, long completed, long swipes, long likes) {}

    public SessionCounts sessions(LocalDateTime since) {
        return since("""
                WITH picked AS (%s)
                SELECT COUNT(*) AS sessions,
                       COUNT(*) FILTER (WHERE status = 'COMPLETED') AS completed,
                       (SELECT COUNT(*) FROM swipes w JOIN picked p ON p.id = w.session_id) AS swipes,
                       (SELECT COUNT(*) FROM swipes w JOIN picked p ON p.id = w.session_id
                        WHERE w.direction = 'LIKE') AS likes
                FROM picked
                """.formatted(SESSIONS), since)
                .query((rs, row) -> new SessionCounts(rs.getLong("sessions"), rs.getLong("completed"),
                        rs.getLong("swipes"), rs.getLong("likes"))).single();
    }

    /** New users per day in the given time zone. Days without any are missing. */
    public Map<LocalDate, Long> newUsersPerDay(LocalDateTime since, String zone) {
        return perDay("""
                SELECT CAST(u.created_at AT TIME ZONE 'UTC' AT TIME ZONE :zone AS DATE) AS day, COUNT(*) AS total
                FROM users u WHERE %s AND u.created_at >= :since
                GROUP BY 1
                """.formatted(NORMAL_USER), since, zone);
    }

    /** Started sessions per day in the given time zone. Days without any are missing. */
    public Map<LocalDate, Long> newSessionsPerDay(LocalDateTime since, String zone) {
        return perDay("""
                WITH picked AS (%s)
                SELECT CAST(started_at AT TIME ZONE 'UTC' AT TIME ZONE :zone AS DATE) AS day, COUNT(*) AS total
                FROM picked GROUP BY 1
                """.formatted(SESSIONS), since, zone);
    }

    private Map<LocalDate, Long> perDay(String sql, LocalDateTime since, String zone) {
        Map<LocalDate, Long> days = new HashMap<>();
        since(sql, since).param("zone", zone).query(rs -> {
            days.put(rs.getObject("day", LocalDate.class), rs.getLong("total"));
        });
        return days;
    }

    public List<CarStats> mostLiked(LocalDateTime since) {
        return topCars("likes", since);
    }

    public List<CarStats> mostPassed(LocalDateTime since) {
        return topCars("passes", since);
    }

    public List<CarStats> mostSuggested(LocalDateTime since) {
        return topCars("suggestions", since);
    }

    /** The column is one of the three names above, never user input. */
    private List<CarStats> topCars(String column, LocalDateTime since) {
        return since("""
                WITH picked AS (%1$s),
                swiped AS (
                    SELECT w.car_id, COUNT(*) FILTER (WHERE w.direction = 'LIKE') AS likes,
                           COUNT(*) FILTER (WHERE w.direction = 'PASS') AS passes
                    FROM swipes w JOIN picked p ON p.id = w.session_id GROUP BY w.car_id),
                suggested AS (
                    SELECT g.car_id, COUNT(DISTINCT g.session_id) AS suggestions
                    FROM suggestions g JOIN picked p ON p.id = g.session_id GROUP BY g.car_id),
                stats AS (
                    SELECT c.id, c.brand, c.model, c.status = 'APPROVED' AND NOT c.is_deleted AS available,
                           COALESCE(swiped.likes, 0) AS likes, COALESCE(swiped.passes, 0) AS passes,
                           COALESCE(suggested.suggestions, 0) AS suggestions
                    FROM cars c
                    LEFT JOIN swiped ON swiped.car_id = c.id
                    LEFT JOIN suggested ON suggested.car_id = c.id)
                SELECT * FROM stats WHERE %2$s > 0 ORDER BY %2$s DESC, id LIMIT %3$d
                """.formatted(SESSIONS, column, TOP), since)
                .query((rs, row) -> {
                    long likes = rs.getLong("likes");
                    long passes = rs.getLong("passes");
                    return new CarStats(rs.getLong("id"), rs.getString("brand"), rs.getString("model"),
                            rs.getBoolean("available"), likes, passes,
                            Rates.percent(likes, likes + passes), rs.getLong("suggestions"));
                }).list();
    }

    /** Question key -> answer -> number of sessions. DISTINCT, because an answer can be stored twice. */
    public Map<String, Map<String, Long>> answers(LocalDateTime since) {
        Map<String, Map<String, Long>> counts = new HashMap<>();
        since("""
                WITH picked AS (%s)
                SELECT r.question_key, r.answer_value, COUNT(DISTINCT r.session_id) AS total
                FROM user_responses r JOIN picked p ON p.id = r.session_id
                GROUP BY r.question_key, r.answer_value
                """.formatted(SESSIONS), since).query(rs -> {
            counts.computeIfAbsent(rs.getString("question_key"), key -> new HashMap<>())
                    .put(rs.getString("answer_value"), rs.getLong("total"));
        });
        return counts;
    }

    public record FunnelCounts(long registered, long verified, long started, long completed) {}

    /** Each step also requires the one before it, so the numbers can only go down. */
    public FunnelCounts funnel(LocalDateTime since) {
        return since("""
                WITH people AS (
                    SELECT u.is_email_verified AS verified,
                           EXISTS (SELECT 1 FROM sessions s WHERE s.user_id = u.id) AS started,
                           EXISTS (SELECT 1 FROM sessions s
                                   WHERE s.user_id = u.id AND s.status = 'COMPLETED') AS completed
                    FROM users u
                    WHERE %s AND (CAST(:since AS TIMESTAMP) IS NULL OR u.created_at >= :since))
                SELECT COUNT(*) AS registered,
                       COUNT(*) FILTER (WHERE verified) AS verified,
                       COUNT(*) FILTER (WHERE verified AND started) AS started,
                       COUNT(*) FILTER (WHERE verified AND started AND completed) AS completed
                FROM people
                """.formatted(NORMAL_USER), since)
                .query((rs, row) -> new FunnelCounts(rs.getLong("registered"), rs.getLong("verified"),
                        rs.getLong("started"), rs.getLong("completed"))).single();
    }
}
