package com.carmatch.api;

import com.carmatch.entity.Car;
import com.carmatch.entity.Session;
import com.carmatch.entity.Suggestion;
import com.carmatch.entity.User;
import com.carmatch.enums.*;
import com.carmatch.repository.CarRepository;
import com.carmatch.repository.SessionRepository;
import com.carmatch.repository.SuggestionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class HistoryTest extends ApiTest {

    @Autowired private CarRepository cars;
    @Autowired private SessionRepository sessions;
    @Autowired private SuggestionRepository suggestions;

    private User user;
    private String token;

    @BeforeEach
    void logIn() throws Exception {
        user = newUser(Role.USER);
        token = login(user).path("token").asText();
    }

    private Car newCar() {
        Car car = new Car();
        car.setBrand("Brand"); car.setModel("Model"); car.setYear(2026); car.setPrice(600_000.0);
        car.setFuelType(FuelType.PETROL); car.setTransmission(TransmissionType.MANUAL);
        car.setCarType(CarType.SUV); car.setSeatingCapacity(5); car.setUsageType(UsageType.CITY);
        car.setStatus(CarStatus.APPROVED);
        return cars.save(car);
    }

    private Long sessionWithSuggestion(Car car, double score) {
        Session session = new Session();
        session.setUser(user);
        session.setStatus(SessionStatus.COMPLETED);
        session.setStartedAt(LocalDateTime.now());
        sessions.save(session);
        Suggestion suggestion = new Suggestion();
        suggestion.setSession(session); suggestion.setCar(car); suggestion.setScore(score);
        suggestion.setRankPosition(1); suggestion.setReasoning("Because.");
        suggestions.save(suggestion);
        return session.getId();
    }

    @Test
    void sessionDetail_hasScoreAndPercentage() throws Exception {
        Long id = sessionWithSuggestion(newCar(), 105);
        get("/api/history/sessions/" + id, token).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.suggestions[0].score").value(105.0))
                .andExpect(jsonPath("$.data.suggestions[0].scorePercentage").value(91));
    }

    /** A car suggested in several sessions is listed once, with its best score. */
    @Test
    void allSuggestions_haveTheBestScoreAndPercentage() throws Exception {
        Car car = newCar();
        sessionWithSuggestion(car, 60);
        sessionWithSuggestion(car, 105);
        sessionWithSuggestion(car, 80);
        get("/api/history/suggestions", token).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].score").value(105.0))
                .andExpect(jsonPath("$.data[0].scorePercentage").value(91))
                .andExpect(jsonPath("$.data[0].car.id").value(car.getId()));
    }
}
