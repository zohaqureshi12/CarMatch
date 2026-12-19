package com.carmatch.service;

import com.carmatch.entity.Car;
import com.carmatch.enums.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The exact sentence users read. */
class ReasoningTextTest {

    private final Car car = new Car();

    private String sentence(Map<String, String> answers, double score, int rank) {
        return ReflectionTestUtils.invokeMethod(
                new SuggestionService(), "generateReasoning", car, answers, score, rank);
    }

    ReasoningTextTest() {
        car.setBrand("Hyundai"); car.setModel("Exter"); car.setPrice(580_000.0);
        car.setFuelType(FuelType.PETROL); car.setCarType(CarType.SUV);
        car.setUsageType(UsageType.CITY); car.setTransmission(TransmissionType.MANUAL);
    }

    @Test
    void everythingMatches() {
        assertEquals("The Hyundai Exter is your best match because it fits your budget, "
                        + "matches your Petrol fuel preference, is the SUV type you wanted, "
                        + "is suited for City driving, has your preferred Manual transmission, "
                        + "scoring 100% overall.",
                sentence(Map.of("budget", "500K_TO_1M", "fuel_type", "PETROL", "car_type", "SUV",
                        "usage", "CITY", "transmission", "MANUAL"), 115, 1));
    }

    @Test
    void nothingSpecificMatches() {
        assertEquals("The Hyundai Exter is your second best match because it scored well "
                        + "across multiple criteria, scoring 52% overall.",
                sentence(Map.of("budget", "ABOVE_2M"), 60, 2));
    }

    @ParameterizedTest
    @CsvSource({"SEDAN, Sedan", "SUV, SUV", "HATCHBACK, Hatchback", "COUPE, Coupe", "TRUCK, Truck", "VAN, Van or MPV"})
    void carTypes(CarType type, String label) {
        car.setCarType(type);
        assertTrue(sentence(Map.of("car_type", type.name()), 60, 1).contains("is the " + label + " type you wanted"));
    }

    @ParameterizedTest
    @CsvSource({"PETROL, Petrol", "DIESEL, Diesel", "ELECTRIC, Electric", "HYBRID, Hybrid"})
    void fuels(FuelType fuel, String label) {
        car.setFuelType(fuel);
        assertTrue(sentence(Map.of("fuel_type", fuel.name()), 60, 1).contains("matches your " + label + " fuel"));
    }

    @ParameterizedTest
    @CsvSource({"CITY, City", "HIGHWAY, Highway", "MIXED, Mixed"})
    void usages(UsageType usage, String label) {
        car.setUsageType(usage);
        assertTrue(sentence(Map.of("usage", usage.name()), 60, 1).contains("suited for " + label + " driving"));
    }

    @ParameterizedTest
    @CsvSource({"MANUAL, Manual", "AUTOMATIC, Automatic"})
    void transmissions(TransmissionType transmission, String label) {
        car.setTransmission(transmission);
        assertTrue(sentence(Map.of("transmission", transmission.name()), 60, 1)
                .contains("preferred " + label + " transmission"));
    }
}
