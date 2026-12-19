package com.carmatch.config;

import com.carmatch.dto.cache.CarSearchPage;
import com.carmatch.dto.response.CarResponse;
import com.carmatch.dto.response.CarSummaryResponse;
import com.carmatch.enums.*;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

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
    void emptySearchPage() {
        CarSearchPage page = new CarSearchPage(List.of(), 0);
        assertThat(roundTrip(page, CarSearchPage.class)).isEqualTo(page);
    }
}
