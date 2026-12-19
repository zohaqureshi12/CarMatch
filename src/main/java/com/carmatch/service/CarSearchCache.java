package com.carmatch.service;

import com.carmatch.config.CacheConfig;
import com.carmatch.dto.cache.CarSearchPage;
import com.carmatch.enums.CarType;
import com.carmatch.enums.FuelType;
import com.carmatch.enums.TransmissionType;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.Supplier;

/**
 * Caches the common car searches. A class of its own because @Cacheable works through a proxy:
 * CarService calling its own method would go past the proxy and never use the cache.
 */
@Component
public class CarSearchCache {

    // The frontend shows a 3x3 grid (CarBrowse.jsx). Keep the two in step, or nothing is cached.
    static final int PAGE_SIZE = 9;
    static final int PAGES = 5;

    /** The cached page for this key, or the result of load. A null key is never cached. */
    @Cacheable(cacheNames = CacheConfig.CAR_SEARCH, key = "#key", condition = "#key != null")
    public CarSearchPage get(String key, Supplier<CarSearchPage> load) {
        return load.get();
    }

    /**
     * Null for searches that are not worth caching. Free text, prices and seats have so many
     * combinations that they would fill Redis and hardly ever be asked for twice.
     */
    static String key(List<String> words, FuelType fuelType, CarType carType, TransmissionType transmission,
                      Double minPrice, Double maxPrice, Integer seats,
                      int page, int size, String sortBy, boolean descending) {
        boolean noFreeFilters = words.isEmpty()
                && minPrice == null && maxPrice == null && seats == null;
        if (!noFreeFilters || size != PAGE_SIZE || page < 0 || page >= PAGES) {
            return null;
        }
        return "fuel=" + orDash(fuelType) + "|type=" + orDash(carType) + "|gear=" + orDash(transmission)
                + "|sort=" + sortBy + "," + (descending ? "desc" : "asc")
                + "|p=" + page + "|s=" + size;
    }

    private static Object orDash(Object filter) {
        return filter == null ? "-" : filter;
    }
}
