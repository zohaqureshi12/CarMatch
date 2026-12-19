package com.carmatch.service;

import com.carmatch.config.CacheConfig;
import com.carmatch.dto.cache.CarSearchPage;
import com.carmatch.dto.request.CreateCarRequest;
import com.carmatch.dto.request.UpdateCarRequest;
import com.carmatch.dto.response.CarResponse;
import com.carmatch.dto.response.CarSummaryResponse;
import com.carmatch.entity.Car;
import com.carmatch.enums.CarStatus;
import com.carmatch.enums.CarType;
import com.carmatch.enums.FuelType;
import com.carmatch.enums.TransmissionType;
import com.carmatch.exception.BadRequestException;
import com.carmatch.exception.ResourceNotFoundException;
import com.carmatch.repository.CarRepository;
import com.carmatch.repository.CarSearch;
import com.carmatch.util.Pages;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Every change to an existing car evicts it from both car caches, and the car counts. That happens after the method
 * returns, and save() has committed by then. If one of these methods ever becomes
 * transactional, the eviction has to move to after the commit.
 */
@Service
public class CarService {

    private static final List<String> SORT_FIELDS =
            List.of("price", "year", "brand", "model", "mileage", "seatingCapacity");

    @Autowired
    private CarRepository carRepository;

    @Autowired
    private CarSearchCache searchCache;

    // Map Entity to Full Response
    public CarResponse mapToCarResponse(Car car) {
        CarResponse response = new CarResponse();
        response.setId(car.getId());
        response.setBrand(car.getBrand());
        response.setModel(car.getModel());
        response.setYear(car.getYear());
        response.setPrice(car.getPrice());
        response.setFuelType(car.getFuelType());
        response.setTransmission(car.getTransmission());
        response.setCarType(car.getCarType());
        response.setSeatingCapacity(car.getSeatingCapacity());
        response.setUsageType(car.getUsageType());
        response.setMileage(car.getMileage());
        response.setDescription(car.getDescription());
        response.setImageUrl(car.getImageUrl());
        response.setStatus(car.getStatus());
        response.setCreatedAt(car.getCreatedAt());
        return response;
    }

    // Map Entity to Summary Response
    public CarSummaryResponse mapToCarSummaryResponse(Car car) {
        CarSummaryResponse response = new CarSummaryResponse();
        response.setId(car.getId());
        response.setBrand(car.getBrand());
        response.setModel(car.getModel());
        response.setYear(car.getYear());
        response.setPrice(car.getPrice());
        response.setFuelType(car.getFuelType());
        response.setTransmission(car.getTransmission());
        response.setCarType(car.getCarType());
        response.setSeatingCapacity(car.getSeatingCapacity());
        response.setStatus(car.getStatus());
        response.setImageUrl(car.getImageUrl());
        response.setIsDeleted(car.getIsDeleted());
        return response;
    }

    //  Create Car (Admin only). It is PENDING, so only the car counts change.
    @CacheEvict(cacheNames = CacheConfig.ANALYTICS_CATALOG, allEntries = true)
    public CarResponse createCar(CreateCarRequest request) {
        Car car = new Car();
        car.setBrand(request.getBrand());
        car.setModel(request.getModel());
        car.setYear(request.getYear());
        car.setPrice(request.getPrice());
        car.setFuelType(request.getFuelType());
        car.setTransmission(request.getTransmission());
        car.setCarType(request.getCarType());
        car.setSeatingCapacity(request.getSeatingCapacity());
        car.setUsageType(request.getUsageType());
        car.setMileage(request.getMileage());
        car.setDescription(request.getDescription());
        car.setImageUrl(request.getImageUrl());
        car.setStatus(CarStatus.PENDING);
        carRepository.save(car);
        return mapToCarResponse(car);
    }

    //  Update Car (Admin only)
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.CAR_DETAIL, key = "#id"),
            @CacheEvict(cacheNames = {CacheConfig.CAR_SEARCH, CacheConfig.ANALYTICS_CATALOG}, allEntries = true)})
    public CarResponse updateCar(Long id, UpdateCarRequest request) {
        Car car = carRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Car not found with id: " + id));

        if (car.getIsDeleted()) {
            throw new ResourceNotFoundException(
                    "Car not found with id: " + id);
        }

        car.setBrand(request.getBrand());
        car.setModel(request.getModel());
        car.setYear(request.getYear());
        car.setPrice(request.getPrice());
        car.setFuelType(request.getFuelType());
        car.setTransmission(request.getTransmission());
        car.setCarType(request.getCarType());
        car.setSeatingCapacity(request.getSeatingCapacity());
        car.setUsageType(request.getUsageType());
        car.setMileage(request.getMileage());
        car.setDescription(request.getDescription());
        car.setImageUrl(request.getImageUrl());
        carRepository.save(car);
        return mapToCarResponse(car);
    }

    //  Soft Delete Car (Admin only)
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.CAR_DETAIL, key = "#id"),
            @CacheEvict(cacheNames = {CacheConfig.CAR_SEARCH, CacheConfig.ANALYTICS_CATALOG}, allEntries = true)})
    public void deleteCar(Long id) {
        Car car = carRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Car not found with id: " + id));
        car.setIsDeleted(true);
        carRepository.save(car);
    }

    //  Approve Car (Admin only)
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.CAR_DETAIL, key = "#id"),
            @CacheEvict(cacheNames = {CacheConfig.CAR_SEARCH, CacheConfig.ANALYTICS_CATALOG}, allEntries = true)})
    public CarResponse approveCar(Long id) {
        Car car = carRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Car not found with id: " + id));
        car.setStatus(CarStatus.APPROVED);
        carRepository.save(car);
        return mapToCarResponse(car);
    }

    //  Reject Car (Admin only)
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.CAR_DETAIL, key = "#id"),
            @CacheEvict(cacheNames = {CacheConfig.CAR_SEARCH, CacheConfig.ANALYTICS_CATALOG}, allEntries = true)})
    public CarResponse rejectCar(Long id) {
        Car car = carRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Car not found with id: " + id));
        car.setStatus(CarStatus.REJECTED);
        carRepository.save(car);
        return mapToCarResponse(car);
    }

    //  Get Single Car (User)
    @Cacheable(cacheNames = CacheConfig.CAR_DETAIL, key = "#id")
    public CarResponse getCarById(Long id) {
        Car car = carRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Car not found with id: " + id));

        // Same answer as for a car that does not exist, so nobody can tell that it does
        if (car.getIsDeleted() || car.getStatus() != CarStatus.APPROVED) {
            throw new ResourceNotFoundException(
                    "Car not found with id: " + id);
        }

        return mapToCarResponse(car);
    }

    // Get Single Car in any status (Admin). Not cached: the edit form needs the current values,
    // and CAR_DETAIL is shared with users, who may only see approved cars.
    public CarResponse getCarAdmin(Long id) {
        return carRepository.findById(id)
                .filter(car -> !car.getIsDeleted())
                .map(this::mapToCarResponse)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Car not found with id: " + id));
    }

    // Get All Cars (Admin), without deleted ones
    public List<CarSummaryResponse> getAllCarsAdmin() {
        return carRepository.findByIsDeletedFalseOrderByIdAsc()
                .stream()
                .map(this::mapToCarSummaryResponse)
                .collect(Collectors.toList());
    }

    // Get Pending Cars (Admin)
    public List<CarSummaryResponse> getPendingCars() {
        return carRepository.findByStatusAndIsDeletedFalseOrderByIdAsc(CarStatus.PENDING)
                .stream()
                .map(this::mapToCarSummaryResponse)
                .collect(Collectors.toList());
    }

    // Get Approved Cars (User)
    public List<CarSummaryResponse> getApprovedCars() {
        return carRepository.findByStatusAndIsDeletedFalseOrderByIdAsc(CarStatus.APPROVED)
                .stream()
                .map(this::mapToCarSummaryResponse)
                .collect(Collectors.toList());
    }

    // Search + Filter + Sort + Paginate (User)
    public Page<CarSummaryResponse> searchCars(
            String keyword,
            FuelType fuelType,
            CarType carType,
            TransmissionType transmission,
            Double minPrice,
            Double maxPrice,
            Integer seats,
            int page,
            int size,
            String sortBy,
            String sortDir) {

        if (!SORT_FIELDS.contains(sortBy)) {
            throw new BadRequestException("sortBy must be one of " + SORT_FIELDS);
        }

        boolean descending = sortDir.equalsIgnoreCase("desc");
        Sort sort = descending
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        // Tie-break by id, or cars with equal values could repeat or vanish between pages
        Pageable pageable = Pages.of(page, size, sort.and(Sort.by("id")));

        List<String> words = CarSearch.words(keyword);
        String key = CarSearchCache.key(keyword, fuelType, carType, transmission,
                minPrice, maxPrice, seats, page, size, sortBy, descending);
        CarSearchPage result = searchCache.get(key, () -> {
            Page<CarSummaryResponse> found = carRepository.findAll(CarSearch.matching(
                            words, fuelType, carType,
                            transmission, minPrice, maxPrice, seats), pageable)
                    .map(this::mapToCarSummaryResponse);
            return new CarSearchPage(found.getContent(), found.getTotalElements());
        });
        return new PageImpl<>(result.items(), pageable, result.total());
    }
}
