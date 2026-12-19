package com.carmatch.repository;

import com.carmatch.entity.Car;
import com.carmatch.enums.CarStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface CarRepository extends JpaRepository<Car, Long>, JpaSpecificationExecutor<Car> {

    List<Car> findByStatusAndIsDeletedFalseOrderByIdAsc(CarStatus status);
    List<Car> findByIsDeletedFalseOrderByIdAsc();
    long countByStatusAndIsDeletedFalse(CarStatus status);
}