package com.carmatch.migration;

import com.carmatch.dto.request.SwipeRequest;
import com.carmatch.dto.request.VerifyOtpRequest;
import com.carmatch.dto.response.CarSummaryResponse;
import com.carmatch.entity.Car;
import com.carmatch.entity.RefreshToken;
import com.carmatch.entity.Session;
import com.carmatch.entity.Swipe;
import com.carmatch.entity.User;
import com.carmatch.enums.*;
import com.carmatch.repository.CarRepository;
import com.carmatch.repository.SessionRepository;
import com.carmatch.repository.SwipeRepository;
import com.carmatch.repository.UserRepository;
import com.carmatch.security.CustomUserDetailsService;
import com.carmatch.exception.InvalidCredentialsException;
import com.carmatch.exception.TokenRefreshException;
import com.carmatch.service.AuthService;
import com.carmatch.service.CarService;
import com.carmatch.service.RefreshTokenService;
import com.carmatch.service.SessionService;
import com.carmatch.service.SuggestionService;
import com.carmatch.service.SwipeService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Runs the real Flyway migrations on a real, throwaway Postgres (same major version as
 * Supabase) and checks what H2 cannot. Skipped when Docker is not available.
 */
@SpringBootTest(properties = {
        "spring.flyway.enabled=true",
        "spring.jpa.hibernate.ddl-auto=validate"
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@Transactional // each test is rolled back
class PostgresMigrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17");

    @Autowired private JdbcTemplate jdbc;
    @Autowired private CarService carService;
    @Autowired private CarRepository cars;
    @Autowired private UserRepository users;
    @Autowired private SessionRepository sessions;
    @Autowired private SwipeRepository swipes;
    @Autowired private CustomUserDetailsService userDetails;

    private List<CarSummaryResponse> search(String keyword, FuelType fuel, CarType type,
                                            TransmissionType transmission, Double min, Double max, Integer seats) {
        return carService.searchCars(keyword, fuel, type, transmission, min, max, seats,
                0, 100, "price", "asc").getContent();
    }

    private void assertFiltered(List<CarSummaryResponse> found, Predicate<CarSummaryResponse> rule) {
        assertFalse(found.isEmpty());
        assertTrue(found.size() < 50, "filter had no effect");
        assertTrue(found.stream().allMatch(rule));
        long expected = search(null, null, null, null, null, null, null).stream().filter(rule).count();
        assertEquals(expected, found.size());
    }

    @Test
    void realPostgres17IsUsed() {
        assertTrue(jdbc.queryForObject("select version()", String.class).startsWith("PostgreSQL 17"));
    }

    @Test
    void seedHas50ApprovedCarsAndNewCarsGetAnId() {
        assertEquals(50, jdbc.queryForObject("select count(*) from cars where status = 'APPROVED' "
                + "and not is_deleted and approved_by is null and created_at is not null "
                + "and updated_at is not null and image_url like "
                + "'https://res.cloudinary.com/u3yoc2oe/image/upload/%.jpg'", Integer.class));
        Car car = new Car();
        car.setBrand("Test"); car.setModel("Test"); car.setYear(2026); car.setPrice(1.0);
        car.setFuelType(FuelType.PETROL); car.setTransmission(TransmissionType.MANUAL);
        car.setCarType(CarType.SUV); car.setSeatingCapacity(5); car.setUsageType(UsageType.CITY);
        car.setStatus(CarStatus.PENDING);
        assertTrue(cars.saveAndFlush(car).getId() > 50);
    }

    @Test
    void rowLevelSecurityIsOnForEveryTable() {
        assertEquals(List.of(), jdbc.queryForList("select relname from pg_class where relkind = 'r' "
                + "and relnamespace = 'public'::regnamespace and not relrowsecurity", String.class));
    }

    @Test
    void searchWithoutFiltersReturnsEverythingCheapestFirst() {
        List<CarSummaryResponse> all = search(null, null, null, null, null, null, null);
        assertEquals(50, all.size());
        for (int i = 1; i < all.size(); i++) {
            assertTrue(all.get(i - 1).getPrice() <= all.get(i).getPrice());
        }
    }

    @Test
    void searchByKeywordIgnoresCaseInBrandAndModel() {
        assertFiltered(search("TATA", null, null, null, null, null, null),
                c -> (c.getBrand() + "|" + c.getModel()).toLowerCase().contains("tata"));
        assertEquals("Kwid", search("kwi", null, null, null, null, null, null).get(0).getModel());
    }

    @Test
    void searchFindsEveryWordInAnyOrderAndTakesWildcardsLiterally() {
        for (String keyword : List.of("tata nexon", "Nexon  TATA ")) {
            assertEquals(List.of("Nexon"), search(keyword, null, null, null, null, null, null)
                    .stream().map(CarSummaryResponse::getModel).toList(), keyword);
        }
        assertEquals("Scorpio-N", search("scorpio n", null, null, null, null, null, null).get(0).getModel());
        assertEquals("S-Presso", search("s presso", null, null, null, null, null, null).get(0).getModel());
        for (String keyword : List.of("%", "_", "\\", "!")) {
            assertEquals(List.of(), search(keyword, null, null, null, null, null, null), keyword);
        }
    }

    @Test
    void searchByEachFilter() {
        assertFiltered(search(null, FuelType.DIESEL, null, null, null, null, null), c -> c.getFuelType() == FuelType.DIESEL);
        assertFiltered(search(null, null, CarType.SEDAN, null, null, null, null), c -> c.getCarType() == CarType.SEDAN);
        assertFiltered(search(null, null, null, TransmissionType.MANUAL, null, null, null), c -> c.getTransmission() == TransmissionType.MANUAL);
        assertFiltered(search(null, null, null, null, 1_000_000.0, null, null), c -> c.getPrice() >= 1_000_000);
        assertFiltered(search(null, null, null, null, null, 1_000_000.0, null), c -> c.getPrice() <= 1_000_000);
        assertFiltered(search(null, null, null, null, null, null, 7), c -> c.getSeatingCapacity() >= 7);
    }

    @Test
    void pagesDoNotRepeatCarsWhenValuesTie() {
        var ids = new java.util.HashSet<Long>();
        for (int page = 0; page < 10; page++) {
            carService.searchCars(null, null, null, null, null, null, null, page, 5, "year", "asc")
                    .forEach(c -> ids.add(c.getId()));
        }
        assertEquals(50, ids.size());
    }

    private User newUser(String email) {
        User user = new User();
        user.setName("T"); user.setEmail(email); user.setPassword("x");
        user.setRole(Role.USER); user.setIsActive(true); user.setIsEmailVerified(true);
        return users.saveAndFlush(user);
    }

    @Test
    void emailLookupIsLowercaseAndUnique() {
        newUser("someone@example.com");
        assertEquals("someone@example.com", userDetails.loadUserByUsername(" SomeOne@Example.COM").getUsername());
        assertThrows(DataIntegrityViolationException.class, () -> newUser("someone@example.com"));
    }

    @Test
    void sameCarCannotBeSwipedTwiceInASession() {
        Session session = new Session();
        session.setUser(newUser("swiper@example.com"));
        session.setStatus(SessionStatus.ACTIVE);
        sessions.saveAndFlush(session);
        Car car = cars.findAll().get(0);
        swipes.saveAndFlush(swipe(session, car));
        assertThrows(DataIntegrityViolationException.class, () -> swipes.saveAndFlush(swipe(session, car)));
    }

    private Swipe swipe(Session session, Car car) {
        Swipe swipe = new Swipe();
        swipe.setSession(session); swipe.setCar(car); swipe.setDirection(SwipeDirection.LIKE);
        return swipe;
    }

    // ---- Simultaneous requests. NOT_SUPPORTED: real commits, no transaction around the test. ----

    @Autowired private SessionService sessionService;
    @Autowired private SwipeService swipeService;
    @Autowired private SuggestionService suggestionService;
    @Autowired private RefreshTokenService refreshTokens;
    @Autowired private AuthService authService;

    /** Runs all tasks at the same moment, logged in as this user. Returns the errors. */
    private static List<Throwable> together(String email, List<Runnable> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Throwable> errors = Collections.synchronizedList(new ArrayList<>());
        for (Runnable task : tasks) {
            pool.submit(() -> {
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(email, null, List.of()));
                try {
                    start.await();
                    task.run();
                } catch (Throwable e) {
                    errors.add(e);
                } finally {
                    SecurityContextHolder.clearContext();
                }
            });
        }
        start.countDown();
        pool.shutdown();
        assertTrue(pool.awaitTermination(30, TimeUnit.SECONDS), "deadlock?");
        return errors;
    }

    private Session activeSession(String email) {
        Session session = new Session();
        session.setUser(newUser(email));
        session.setStatus(SessionStatus.ACTIVE);
        return sessions.saveAndFlush(session);
    }

    @Test
    void secondActiveSession_isRejected() {
        Session first = activeSession("twice@example.com");
        Session second = new Session();
        second.setUser(first.getUser());
        second.setStatus(SessionStatus.ACTIVE);
        assertThrows(DataIntegrityViolationException.class, () -> sessions.saveAndFlush(second));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void simultaneousStarts_giveOneSessionAndAClearError() throws Exception {
        User user = newUser("starts@example.com");
        List<Throwable> errors = together(user.getEmail(),
                Collections.nCopies(6, () -> sessionService.startSession()));
        assertEquals(1, sessions.findByUserId(user.getId()).size());
        assertEquals(5, errors.size());
        // The frontend looks for this text
        errors.forEach(e -> assertTrue(String.valueOf(e.getMessage()).contains("already have an active session"),
                String.valueOf(e)));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void simultaneousSwipes_complete() throws Exception {
        for (int round = 0; round < 5; round++) {
            Session session = activeSession("fast" + round + "@example.com");
            List<Runnable> tasks = new ArrayList<>();
            for (Car car : cars.findAll().subList(0, 20)) {
                SwipeRequest request = new SwipeRequest();
                request.setCarId(car.getId());
                request.setDirection(SwipeDirection.LIKE);
                tasks.add(() -> swipeService.recordSwipe(session.getId(), request));
            }
            assertEquals(List.of(), together("fast" + round + "@example.com", tasks));
            assertEquals(SessionStatus.COMPLETED, sessions.findById(session.getId()).orElseThrow().getStatus());
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void simultaneousSuggestionRequests_saveThreeRowsOnly() throws Exception {
        Session session = activeSession("suggest@example.com");
        for (Car car : cars.findAll().subList(0, 5)) {
            swipes.save(swipe(session, car));
        }
        session.setStatus(SessionStatus.COMPLETED);
        sessions.save(session);

        List<Throwable> errors = together("suggest@example.com",
                Collections.nCopies(6, () -> suggestionService.getSuggestions(session.getId())));

        assertEquals(List.of(), errors);
        assertEquals(3, jdbc.queryForObject("select count(*) from suggestions where session_id = ?",
                Integer.class, session.getId()));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void simultaneousRefreshes_useTheTokenOnce() throws Exception {
        User user = newUser("refresh@example.com");
        RefreshToken token = refreshTokens.createRefreshToken(user);
        List<Throwable> errors = together(user.getEmail(),
                Collections.nCopies(6, () -> refreshTokens.rotateToken(token)));
        assertEquals(5, errors.size());
        errors.forEach(e -> assertInstanceOf(TokenRefreshException.class, e)); // a 401, not a 500
        assertEquals(1, jdbc.queryForObject("select count(*) from refresh_tokens where user_id = ?",
                Integer.class, user.getId()));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void simultaneousWrongCodes_areAllCounted() throws Exception {
        User user = newUser("guess@example.com");
        user.setIsEmailVerified(false);
        user.setOtp("555555");
        user.setOtpExpiry(LocalDateTime.now().plusMinutes(10));
        users.save(user);
        VerifyOtpRequest request = new VerifyOtpRequest();
        request.setEmail(user.getEmail());
        request.setOtp("111111");

        assertEquals(5, together(user.getEmail(),
                Collections.nCopies(5, () -> authService.verifyOtp(request))).size());

        request.setOtp("555555");
        assertThrows(InvalidCredentialsException.class, () -> authService.verifyOtp(request));
    }
}
