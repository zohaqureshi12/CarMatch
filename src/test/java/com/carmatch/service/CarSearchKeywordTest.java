package com.carmatch.service;

import com.carmatch.dto.response.CarSummaryResponse;
import com.carmatch.entity.Car;
import com.carmatch.enums.*;
import com.carmatch.exception.BadRequestException;
import com.carmatch.repository.CarRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** What users may type in the search box, and which cars they get. */
@SpringBootTest
@ActiveProfiles("test")
@Transactional // each test is rolled back
class CarSearchKeywordTest {

    @Autowired private CarService service;
    @Autowired private CarRepository cars;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void onlyTheseCars() {
        jdbc.update("update cars set is_deleted = true"); // left behind by other tests
        add("Tata", "Nexon", 800_000, FuelType.PETROL);
        add("Tata", "Altroz", 600_000, FuelType.DIESEL);
        add("Maruti Suzuki", "Swift", 650_000, FuelType.PETROL);
        add("Maruti Suzuki", "S-Presso", 400_000, FuelType.PETROL);
        add("Mahindra", "Scorpio-N", 1_400_000, FuelType.DIESEL);
        add("Mercedes-Benz", "AMG CLE 53 Coupe", 13_500_000, FuelType.PETROL);
        add("Kia", "Sonet", 800_000, FuelType.DIESEL);
    }

    private Car add(String brand, String model, double price, FuelType fuel) {
        Car car = new Car();
        car.setBrand(brand); car.setModel(model); car.setYear(2026); car.setPrice(price);
        car.setFuelType(fuel); car.setTransmission(TransmissionType.MANUAL);
        car.setCarType(CarType.SUV); car.setSeatingCapacity(5); car.setUsageType(UsageType.CITY);
        car.setStatus(CarStatus.APPROVED);
        return cars.saveAndFlush(car);
    }

    private List<String> find(String keyword) {
        return models(service.searchCars(keyword, null, null, null, null, null, null, 0, 100, "price", "asc"));
    }

    private static List<String> models(Page<CarSummaryResponse> page) {
        return page.map(CarSummaryResponse::getModel).getContent();
    }

    @ParameterizedTest
    @CsvSource(ignoreLeadingAndTrailingWhitespace = false, value = {
            "Tata Nexon,Nexon",
            "nexon tata,Nexon",
            "maruti swift,Swift",
            "swift suzuki,Swift",
            "mercedes amg,AMG CLE 53 Coupe",
            "mercedes benz,AMG CLE 53 Coupe",
            "Mercedes-Benz,AMG CLE 53 Coupe",
            "scorpio n,Scorpio-N",
            "Scorpio-N,Scorpio-N",
            "s presso,S-Presso",
            "S-PRESSO,S-Presso",
            "nexon ,Nexon",
            "  nexon,Nexon",
            "tata   nexon,Nexon",
            "tat nex,Nexon",
            "tata -,Altroz;Nexon",
            "TATA,Altroz;Nexon"})
    void findsTheCar(String keyword, String expected) {
        assertEquals(List.of(expected.split(";")), find(keyword));
    }

    @ParameterizedTest
    @ValueSource(strings = {"tata swift", "nexon kia", "tatanexon", "100%", "%", "_", "\\", "!", "nex_n", "t%a"})
    void findsNothing(String keyword) {
        assertEquals(List.of(), find(keyword));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t ", "-", " - "})
    void nothingToSearchFor_findsEverything(String keyword) {
        assertEquals(7, find(keyword).size());
    }

    @Test
    void specialCharacters_matchThemselves() {
        add("Odd", "100% Fun", 1, FuelType.PETROL);
        add("Odd", "X_1", 2, FuelType.PETROL);
        add("Odd", "Up!", 3, FuelType.PETROL);
        add("Odd", "Back\\slash", 4, FuelType.PETROL);
        assertEquals(List.of("100% Fun"), find("%"));
        assertEquals(List.of("100% Fun"), find("100% odd"));
        assertEquals(List.of("X_1"), find("x_1"));
        assertEquals(List.of("Up!"), find("up!"));
        assertEquals(List.of("Back\\slash"), find("\\"));
    }

    @Test
    void onlyTheFirstFiveWordsCount() {
        assertEquals(List.of("AMG CLE 53 Coupe"), find("mercedes benz amg cle 53 nonsense"));
        assertEquals(List.of(), find("mercedes benz amg cle nonsense"));
    }

    @Test
    void filtersStillApply() {
        assertEquals(List.of("Altroz"), models(service.searchCars(
                "tata", FuelType.DIESEL, null, null, null, null, null, 0, 9, "price", "asc")));
        assertEquals(List.of("Nexon"), models(service.searchCars(
                "tata", null, CarType.SUV, TransmissionType.MANUAL, 700_000.0, 900_000.0, 5, 0, 9, "price", "asc")));
        assertEquals(List.of(), models(service.searchCars(
                "tata", null, null, TransmissionType.AUTOMATIC, null, null, null, 0, 9, "price", "asc")));
    }

    @Test
    void hiddenCarsStayHidden() {
        Car pending = add("Tata", "Nexon Pending", 1, FuelType.PETROL);
        pending.setStatus(CarStatus.PENDING);
        Car deleted = add("Tata", "Nexon Deleted", 1, FuelType.PETROL);
        deleted.setIsDeleted(true);
        cars.flush();
        assertEquals(List.of("Nexon"), find("tata nexon"));
    }

    /** All prices are equal, so only the id decides the order. */
    @Test
    void pagesAddUpAndKeepTheirOrder() {
        for (int i = 1; i <= 5; i++) add("Paged", "Car " + i, 500, i == 5 ? FuelType.DIESEL : FuelType.PETROL);
        List<String> seen = new java.util.ArrayList<>();
        for (int page = 0; page < 2; page++) {
            var result = service.searchCars("car paged", FuelType.PETROL, null, null, null, null, null,
                    page, 3, "price", "desc");
            assertEquals(4, result.getTotalElements());
            assertEquals(2, result.getTotalPages());
            seen.addAll(models(result));
        }
        assertEquals(List.of("Car 1", "Car 2", "Car 3", "Car 4"), seen);
    }

    @Test
    void unknownSortFieldIsRefused() {
        assertThrows(BadRequestException.class, () -> service.searchCars(
                "tata", null, null, null, null, null, null, 0, 9, "approvedBy", "asc"));
    }
}
