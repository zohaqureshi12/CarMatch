package com.carmatch.cache;

import com.carmatch.dto.request.CreateCarRequest;
import com.carmatch.dto.request.UpdateCarRequest;
import com.carmatch.dto.response.CarSummaryResponse;
import com.carmatch.entity.Car;
import com.carmatch.enums.*;
import com.carmatch.repository.AnalyticsRepository;
import com.carmatch.repository.CarRepository;
import com.carmatch.service.CarService;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.context.ActiveProfiles;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** One approved car, and a real repository that counts how often it is asked. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
abstract class CacheTestBase {

    @Autowired CarService service;
    @SpyBean CarRepository cars;
    @MockBean AnalyticsRepository analyticsRepository; // its SQL needs Postgres, see AnalyticsQueryTest
    Long id;

    @BeforeEach
    void oneApprovedCar() {
        cars.deleteAll();
        id = cars.save(car(CarStatus.APPROVED)).getId();
        clearInvocations(cars);

        when(analyticsRepository.users()).thenReturn(new AnalyticsRepository.UserCounts(5, 4));
        when(analyticsRepository.sessions(any())).thenReturn(new AnalyticsRepository.SessionCounts(4, 2, 7, 4));
        when(analyticsRepository.funnel(any())).thenReturn(new AnalyticsRepository.FunnelCounts(5, 4, 3, 2));
    }

    static Car car(CarStatus status) {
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
        return car;
    }

    static UpdateCarRequest renamedTo(String model) {
        UpdateCarRequest request = new UpdateCarRequest();
        request.setBrand("Tata");
        request.setModel(model);
        request.setYear(2025);
        request.setPrice(900000.0);
        request.setFuelType(FuelType.PETROL);
        request.setTransmission(TransmissionType.MANUAL);
        request.setCarType(CarType.SUV);
        request.setSeatingCapacity(5);
        request.setUsageType(UsageType.MIXED);
        return request;
    }

    static CreateCarRequest newCar() {
        CreateCarRequest request = new CreateCarRequest();
        request.setBrand("Tata");
        request.setModel("Punch");
        request.setYear(2025);
        request.setPrice(700000.0);
        request.setFuelType(FuelType.PETROL);
        request.setTransmission(TransmissionType.MANUAL);
        request.setCarType(CarType.SUV);
        request.setSeatingCapacity(5);
        request.setUsageType(UsageType.CITY);
        return request;
    }

    /** The first page as the frontend asks for it. */
    Page<CarSummaryResponse> search() {
        return search(null, null, null, 0, 9, "asc");
    }

    Page<CarSummaryResponse> search(String keyword, Double minPrice, Integer seats, int page, int size, String dir) {
        return service.searchCars(keyword, null, null, null, minPrice, null, seats, page, size, "price", dir);
    }

    void verifySearches(int times) {
        verify(cars, times(times)).findAll(ArgumentMatchers.<Specification<Car>>any(), any(Pageable.class));
    }

    void verifyLookups(int times) {
        verify(cars, times(times)).findById(id);
    }
}
