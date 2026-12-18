package com.carmatch.service;

import com.carmatch.dto.response.RecommendationResponse;
import com.carmatch.entity.Car;
import com.carmatch.enums.*;
import com.carmatch.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The band limits are written out in SessionService, RecommendationService and
 * SuggestionService (twice). This test fails if those copies stop agreeing.
 */
@ExtendWith(MockitoExtension.class)
class BudgetBandTest {

    private static final List<String> BANDS =
            List.of("UNDER_500K", "500K_TO_1M", "1M_TO_2M", "ABOVE_2M");

    @Mock private CarRepository carRepository;
    @Mock private UserResponseRepository userResponseRepository;
    @Mock private SessionRepository sessionRepository;
    @Mock private UserRepository userRepository;
    @Mock private SwipeRepository swipeRepository;
    @Mock private SuggestionRepository suggestionRepository;
    @Mock private CarService carService;

    @InjectMocks private RecommendationService recommendationService;
    @InjectMocks private SuggestionService suggestionService;
    @InjectMocks private SessionService sessionService;

    @Test
    void questionnaireOffersExactlyTheFourBands() {
        Map<String, Object> budget = sessionService.getQuestions().get(0);
        assertEquals("budget", budget.get("questionKey"));
        assertEquals(BANDS, budget.get("options"));
    }

    @ParameterizedTest
    @CsvSource({
            "349900,   UNDER_500K",
            "499999,   UNDER_500K",
            "500000,   500K_TO_1M",
            "999999,   500K_TO_1M",
            "1000000,  1M_TO_2M",
            "1999999,  1M_TO_2M",
            "2000000,  ABOVE_2M",
            "12500000, ABOVE_2M"
    })
    void priceMatchesOnlyItsOwnBandInBothServices(double price, String expected) throws Exception {
        Car car = car(price);

        var scoreCar = RecommendationService.class
                .getDeclaredMethod("scoreCar", Car.class, Map.class);
        scoreCar.setAccessible(true);
        var calculateScore = SuggestionService.class
                .getDeclaredMethod("calculateScore", Car.class, Map.class);
        calculateScore.setAccessible(true);
        var generateReasoning = SuggestionService.class
                .getDeclaredMethod("generateReasoning", Car.class, Map.class, double.class, int.class);
        generateReasoning.setAccessible(true);

        for (String band : BANDS) {
            Map<String, String> answers = Map.of(
                    "budget", band, "fuel_type", "PETROL", "car_type", "HATCHBACK",
                    "seating", "5", "usage", "CITY", "transmission", "MANUAL");
            boolean match = band.equals(expected);
            double score = match ? 115.0 : 85.0;

            var recommendation = (RecommendationResponse)
                    scoreCar.invoke(recommendationService, car, answers);
            assertEquals(score, recommendation.getScore(), band);
            assertEquals(score, calculateScore.invoke(suggestionService, car, answers), band);

            String reasoning = (String)
                    generateReasoning.invoke(suggestionService, car, answers, score, 1);
            assertEquals(match, reasoning.contains("fits your budget"), band);
        }
    }

    private static Car car(double price) {
        Car car = new Car();
        car.setBrand("Test");
        car.setModel("Car");
        car.setPrice(price);
        car.setFuelType(FuelType.PETROL);
        car.setCarType(CarType.HATCHBACK);
        car.setSeatingCapacity(5);
        car.setUsageType(UsageType.CITY);
        car.setTransmission(TransmissionType.MANUAL);
        car.setYear(java.time.LocalDate.now().getYear());
        return car;
    }
}
