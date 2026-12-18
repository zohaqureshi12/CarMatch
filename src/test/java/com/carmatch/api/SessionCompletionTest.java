package com.carmatch.api;

import com.carmatch.entity.Car;
import com.carmatch.enums.*;
import com.carmatch.repository.CarRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class SessionCompletionTest extends ApiTest {

    @Autowired private CarRepository cars;

    private String token;
    private long sessionId;

    @BeforeEach
    void startSession() throws Exception {
        for (Car car : cars.findAll()) { // only this test's cars count
            car.setStatus(CarStatus.REJECTED);
            cars.save(car);
        }
        token = login(newUser(Role.USER)).path("token").asText();
        sessionId = data(post("/api/sessions/start", token, null)).path("id").asLong();
    }

    private List<Long> newCars(int count) {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Car car = new Car();
            car.setBrand("Brand"); car.setModel("Model" + i); car.setYear(2026); car.setPrice(600_000.0);
            car.setFuelType(FuelType.PETROL); car.setTransmission(TransmissionType.MANUAL);
            car.setCarType(CarType.SUV); car.setSeatingCapacity(5); car.setUsageType(UsageType.CITY);
            car.setStatus(CarStatus.APPROVED);
            ids.add(cars.save(car).getId());
        }
        return ids;
    }

    private ResultActions swipe(long carId, String direction) throws Exception {
        return post("/api/sessions/" + sessionId + "/swipe", token, Map.of("carId", carId, "direction", direction));
    }

    private String sessionStatus() throws Exception {
        return data(get("/api/sessions/" + sessionId, token)).path("status").asText();
    }

    @Test
    void repeatedSwipe_isAcceptedAndCountedOnce() throws Exception {
        long car = newCars(2).get(0);
        long first = data(swipe(car, "LIKE").andExpect(status().isOk())).path("id").asLong();
        long again = data(swipe(car, "LIKE").andExpect(status().isOk())).path("id").asLong();
        assertEquals(first, again);
        assertEquals("ACTIVE", sessionStatus());
    }

    /** The answer to the last swipe can get lost. Sending it again must not be an error. */
    @Test
    void repeatingTheLastSwipeAfterCompletion_isAccepted() throws Exception {
        long car = newCars(1).get(0);
        swipe(car, "LIKE").andExpect(status().isOk());
        assertEquals("COMPLETED", sessionStatus());
        swipe(car, "LIKE").andExpect(status().isOk());
    }

    @Test
    void fewerThan20Cars_completes() throws Exception {
        List<Long> ids = newCars(3);
        swipe(ids.get(0), "LIKE");
        swipe(ids.get(1), "PASS");
        assertEquals("ACTIVE", sessionStatus());
        swipe(ids.get(2), "PASS");
        assertEquals("COMPLETED", sessionStatus());
        get("/api/sessions/" + sessionId + "/suggestion", token).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    void moreThan20Cars_completesAt20() throws Exception {
        List<Long> ids = newCars(22);
        for (int i = 0; i < 19; i++) {
            swipe(ids.get(i), "PASS").andExpect(status().isOk());
        }
        assertEquals("ACTIVE", sessionStatus());
        swipe(ids.get(19), "LIKE");
        assertEquals("COMPLETED", sessionStatus());
    }

    @Test
    void completeEndpoint_finishesEarlyAndIsIdempotent() throws Exception {
        swipe(newCars(5).get(0), "LIKE");
        String path = "/api/sessions/" + sessionId + "/complete";

        String completedAt = data(post(path, token, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))).path("completedAt").asText();
        Thread.sleep(1100); // the API shows whole seconds
        assertEquals(completedAt, data(post(path, token, null).andExpect(status().isOk())).path("completedAt").asText());

        get("/api/sessions/" + sessionId + "/suggestion", token).andExpect(status().isOk());
        post("/api/sessions/start", token, null).andExpect(status().isOk());
    }

    @Test
    void completeEndpoint_isOwnerOnly() throws Exception {
        String other = login(newUser(Role.USER)).path("token").asText();
        post("/api/sessions/" + sessionId + "/complete", other, null).andExpect(status().isNotFound());
        assertEquals("ACTIVE", sessionStatus());
    }
}
