package com.carmatch.repository;

import com.carmatch.entity.Car;
import com.carmatch.enums.CarStatus;
import com.carmatch.enums.CarType;
import com.carmatch.enums.FuelType;
import com.carmatch.enums.TransmissionType;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** The query behind the car search. */
public final class CarSearch {

    private static final int MAX_WORDS = 5;
    private static final char ESCAPE = '!';

    private CarSearch() {}

    /** The words to look for, split on spaces and hyphens. Empty if there is nothing to search for. */
    public static List<String> words(String keyword) {
        if (keyword == null) {
            return List.of();
        }
        return Arrays.stream(keyword.toLowerCase(Locale.ROOT).split("[\\s-]+"))
                .filter(word -> !word.isEmpty())
                .limit(MAX_WORDS)
                .toList();
    }

    /** Approved cars with every word somewhere in "brand model", in any order. A null filter is ignored. */
    public static Specification<Car> matching(List<String> words, FuelType fuelType, CarType carType,
                                              TransmissionType transmission,
                                              Double minPrice, Double maxPrice, Integer seats) {
        return (car, query, cb) -> {
            List<Predicate> rules = new ArrayList<>();
            rules.add(cb.equal(car.get("status"), CarStatus.APPROVED));
            rules.add(cb.isFalse(car.get("isDeleted")));

            Expression<String> name = cb.lower(
                    cb.concat(cb.concat(car.get("brand"), " "), car.get("model")));
            for (String word : words) {
                rules.add(cb.like(name, "%" + escape(word) + "%", ESCAPE));
            }

            if (fuelType != null) rules.add(cb.equal(car.get("fuelType"), fuelType));
            if (carType != null) rules.add(cb.equal(car.get("carType"), carType));
            if (transmission != null) rules.add(cb.equal(car.get("transmission"), transmission));
            if (minPrice != null) rules.add(cb.greaterThanOrEqualTo(car.get("price"), minPrice));
            if (maxPrice != null) rules.add(cb.lessThanOrEqualTo(car.get("price"), maxPrice));
            if (seats != null) rules.add(cb.greaterThanOrEqualTo(car.get("seatingCapacity"), seats));
            return cb.and(rules.toArray(Predicate[]::new));
        };
    }

    /** % and _ are wildcards in LIKE. Users who type them mean the character. */
    private static String escape(String word) {
        return word.replaceAll("[!%_]", ESCAPE + "$0");
    }
}
