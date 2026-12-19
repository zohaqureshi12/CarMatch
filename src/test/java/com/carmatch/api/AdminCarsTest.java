package com.carmatch.api;

import com.carmatch.entity.Car;
import com.carmatch.enums.*;
import com.carmatch.repository.CarRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class AdminCarsTest extends ApiTest {

    @Autowired private CarRepository cars;

    private String admin;

    @BeforeEach
    void logIn() throws Exception {
        admin = login(newUser(Role.ADMIN)).path("token").asText();
    }

    private Car newCar(CarStatus status) {
        Car car = new Car();
        car.setBrand("Brand"); car.setModel("Model"); car.setYear(2026); car.setPrice(600_000.0);
        car.setFuelType(FuelType.PETROL); car.setTransmission(TransmissionType.MANUAL);
        car.setCarType(CarType.SUV); car.setSeatingCapacity(5); car.setUsageType(UsageType.CITY);
        car.setMileage(18.5); car.setDescription("Full details"); car.setStatus(status);
        return cars.save(car);
    }

    @ParameterizedTest
    @EnumSource(CarStatus.class)
    void adminGetsTheFullCarInAnyStatus(CarStatus status) throws Exception {
        Car car = newCar(status);
        get("/api/admin/cars/" + car.getId(), admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(car.getId()))
                .andExpect(jsonPath("$.data.status").value(status.name()))
                .andExpect(jsonPath("$.data.usageType").value("CITY"))
                .andExpect(jsonPath("$.data.description").value("Full details"));
    }

    @Test
    void userGets403() throws Exception {
        String user = login(newUser(Role.USER)).path("token").asText();
        get("/api/admin/cars/" + newCar(CarStatus.PENDING).getId(), user).andExpect(status().isForbidden());
    }

    @Test
    void unknownOrDeletedCar_returns404() throws Exception {
        Car deleted = newCar(CarStatus.PENDING);
        deleted.setIsDeleted(true);
        cars.save(deleted);
        get("/api/admin/cars/999999", admin).andExpect(status().isNotFound());
        get("/api/admin/cars/" + deleted.getId(), admin).andExpect(status().isNotFound());
    }

    @Test
    void listHidesDeletedCars() throws Exception {
        Car kept = newCar(CarStatus.REJECTED);
        Car deleted = newCar(CarStatus.APPROVED);
        deleted.setIsDeleted(true);
        cars.save(deleted);
        get("/api/admin/cars", admin).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].id", hasItem(kept.getId().intValue())))
                .andExpect(jsonPath("$.data[*].id", not(hasItem(deleted.getId().intValue()))));
    }
}
