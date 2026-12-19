package com.carmatch.api;

import com.carmatch.entity.Car;
import com.carmatch.enums.*;
import com.carmatch.repository.CarRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** GET /api/cars/{id} shows the same cars as the search: approved and not deleted. */
class CarVisibilityTest extends ApiTest {

    @Autowired private CarRepository cars;
    private String token;

    @BeforeEach
    void logIn() throws Exception {
        token = login(newUser(Role.USER)).path("token").asText();
    }

    private String path(CarStatus status, boolean deleted) {
        Car car = new Car();
        car.setBrand("Tata");
        car.setModel("Nexon");
        car.setYear(2025);
        car.setPrice(900000.0);
        car.setFuelType(FuelType.PETROL);
        car.setTransmission(TransmissionType.MANUAL);
        car.setCarType(CarType.SUV);
        car.setSeatingCapacity(5);
        car.setUsageType(UsageType.MIXED);
        car.setStatus(status);
        car.setIsDeleted(deleted);
        return "/api/cars/" + cars.save(car).getId();
    }

    @Test
    void approvedCar_isShown() throws Exception {
        get(path(CarStatus.APPROVED, false), token).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
    }

    @ParameterizedTest
    @EnumSource(value = CarStatus.class, names = "APPROVED", mode = EnumSource.Mode.EXCLUDE)
    void otherStatuses_return404(CarStatus status) throws Exception {
        get(path(status, false), token).andExpect(status().isNotFound());
    }

    @Test
    void deletedCar_returns404() throws Exception {
        get(path(CarStatus.APPROVED, true), token).andExpect(status().isNotFound());
    }
}
