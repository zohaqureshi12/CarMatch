package com.carmatch.config;

import com.carmatch.dto.cache.ActivityTotals;
import com.carmatch.dto.cache.CarCounts;
import com.carmatch.dto.cache.CarSearchPage;
import com.carmatch.dto.response.CarResponse;
import com.carmatch.dto.response.CarSummaryResponse;
import com.carmatch.dto.response.analytics.*;
import com.carmatch.enums.*;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/** What goes into Redis has to come back the same. */
class CacheSerializationTest {

    private static <T> T roundTrip(T value, Class<T> type) {
        var serializer = CacheConfig.serializer(type);
        byte[] json = serializer.serialize(value);
        assertThat(new String(json)).doesNotContain("@class", "com.carmatch");
        return serializer.deserialize(json);
    }

    @Test
    void carDetail() {
        CarResponse car = new CarResponse();
        car.setId(7L);
        car.setBrand("Škoda");
        car.setModel("Kylaq");
        car.setYear(2026);
        car.setPrice(789900.5);
        car.setFuelType(FuelType.PETROL);
        car.setTransmission(TransmissionType.MANUAL);
        car.setCarType(CarType.SUV);
        car.setSeatingCapacity(5);
        car.setUsageType(UsageType.MIXED);
        car.setMileage(null); // electric cars have none
        car.setDescription("Line one\n\"quoted\" ₹");
        car.setImageUrl("https://example.com/a.jpg");
        car.setStatus(CarStatus.APPROVED);
        car.setCreatedAt(LocalDateTime.of(2026, 12, 19, 10, 0, 0, 123_456_000));

        assertThat(roundTrip(car, CarResponse.class)).usingRecursiveComparison().isEqualTo(car);
    }

    @Test
    void searchPage() {
        CarSummaryResponse car = new CarSummaryResponse();
        car.setId(7L);
        car.setBrand("Tata");
        car.setModel("Nexon");
        car.setYear(2026);
        car.setPrice(789900.0);
        car.setFuelType(FuelType.ELECTRIC);
        car.setTransmission(TransmissionType.AUTOMATIC);
        car.setCarType(CarType.SUV);
        car.setSeatingCapacity(5);
        car.setStatus(CarStatus.APPROVED);
        car.setImageUrl(null);
        car.setIsDeleted(false);
        CarSearchPage page = new CarSearchPage(List.of(car), 50);

        assertThat(roundTrip(page, CarSearchPage.class)).usingRecursiveComparison().isEqualTo(page);
    }

    @Test
    void analytics() {
        Instant time = Instant.parse("2026-12-19T20:00:00Z");
        var car = new PopularityResponse.CarStats(7, "Tata", "Nexon", false, 2, 1, 66.7, 1);
        List<Object> samples = List.of(
                new CarCounts(time, Map.of("APPROVED", 48L, "DELETED", 0L)),
                new ActivityTotals(time, 5, 4, 2, 2, 7),
                new GrowthResponse(time, AnalyticsPeriod.LAST_7_DAYS, "Asia/Kolkata",
                        List.of(new GrowthResponse.Day(LocalDate.of(2026, 12, 20), 1, 0))),
                new EngagementResponse(time, AnalyticsPeriod.ALL, 4, 2, 50, 7, 4, 3, 57.1, 1.8),
                new PopularityResponse(time, AnalyticsPeriod.LAST_30_DAYS, List.of(car), List.of(), List.of(car)),
                new PreferencesResponse(time, AnalyticsPeriod.ALL, List.of(new PreferencesResponse.Question(
                        "budget", "How much?", 3, List.of(new PreferencesResponse.Answer("UNDER_500K", 2, 66.7))))),
                new FunnelResponse(time, AnalyticsPeriod.ALL,
                        List.of(new FunnelResponse.Step("registered", 5, 100, 100))));

        for (Object sample : samples) {
            assertThat(roundTripAny(sample)).isEqualTo(sample);
        }
        Set<Class<?>> tested = new HashSet<>(Set.of(CarResponse.class, CarSearchPage.class));
        samples.forEach(sample -> tested.add(sample.getClass()));
        assertThat(tested).as("every cached type is tested here").containsAll(CacheConfig.TYPES.values());
    }

    @SuppressWarnings("unchecked")
    private static <T> T roundTripAny(T value) {
        return roundTrip(value, (Class<T>) value.getClass());
    }

    @Test
    void emptySearchPage() {
        CarSearchPage page = new CarSearchPage(List.of(), 0);
        assertThat(roundTrip(page, CarSearchPage.class)).isEqualTo(page);
    }
}
