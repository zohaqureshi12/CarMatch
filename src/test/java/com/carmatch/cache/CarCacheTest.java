package com.carmatch.cache;

import com.carmatch.enums.*;
import com.carmatch.exception.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.TestPropertySource;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** What is cached and what evicts it. Uses an in-memory cache, so it needs no Docker. */
@TestPropertySource(properties = {
        "spring.cache.type=simple",
        "spring.datasource.url=jdbc:h2:mem:cache-rules;MODE=PostgreSQL;NON_KEYWORDS=YEAR"})
class CarCacheTest extends CacheTestBase {

    @Autowired private CacheManager caches;

    @BeforeEach
    void emptyCaches() {
        caches.getCache("car-search").clear();
        caches.getCache("car-detail").clear();
    }

    private Map<?, ?> entries(String cache) {
        return (Map<?, ?>) caches.getCache(cache).getNativeCache();
    }

    @Test
    void secondSearch_skipsTheRepository() {
        var first = search();
        var second = search();
        verifySearches(1);
        assertEquals(1, second.getTotalElements());
        assertEquals(first.getPageable(), second.getPageable());
        assertEquals("Nexon", second.getContent().get(0).getModel());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", " - "})
    void keywordWithoutWords_usesTheCachedSearch(String keyword) {
        search();
        assertEquals(1, search(keyword, null, null, 0, 9, "asc").getTotalElements());
        verifySearches(1);
    }

    @Test
    void secondDetail_skipsTheRepository() {
        service.getCarById(id);
        assertEquals("Nexon", service.getCarById(id).getModel());
        verifyLookups(1);
    }

    @Test
    void update_isVisibleAtOnce() {
        search();
        service.getCarById(id);
        service.updateCar(id, renamedTo("Punch"));
        assertEquals("Punch", search().getContent().get(0).getModel());
        assertEquals("Punch", service.getCarById(id).getModel());
    }

    @ParameterizedTest
    @ValueSource(strings = {"delete", "reject"})
    void removedCar_disappearsAtOnce(String action) {
        search();
        service.getCarById(id);
        if (action.equals("delete")) service.deleteCar(id); else service.rejectCar(id);
        assertEquals(0, search().getTotalElements());
        assertThrows(ResourceNotFoundException.class, () -> service.getCarById(id));
    }

    @Test
    void approvedCar_appearsAtOnce() {
        Long pending = cars.save(car(CarStatus.PENDING)).getId();
        assertEquals(1, search().getTotalElements());
        assertThrows(ResourceNotFoundException.class, () -> service.getCarById(pending));
        service.approveCar(pending);
        assertEquals(2, search().getTotalElements());
        assertEquals(pending, service.getCarById(pending).getId());
    }

    /** If admins and users shared a cache entry, users could see a pending car. */
    @Test
    void adminDetail_isNeverCached() {
        Long pending = cars.save(car(CarStatus.PENDING)).getId();
        assertEquals(pending, service.getCarAdmin(pending).getId());
        assertTrue(entries("car-detail").isEmpty());
        assertThrows(ResourceNotFoundException.class, () -> service.getCarById(pending));
        clearInvocations(cars);
        service.getCarAdmin(pending);
        verify(cars).findById(pending);
    }

    @Test
    void changingOneCar_keepsTheDetailOfOthers() {
        Long other = cars.save(car(CarStatus.APPROVED)).getId();
        service.getCarById(id);
        service.updateCar(other, renamedTo("Punch"));
        assertTrue(entries("car-detail").containsKey(id));
    }

    @Test
    void create_keepsTheCaches() {
        search();
        service.createCar(newCar());
        clearInvocations(cars);
        assertEquals(1, search().getTotalElements());
        verifySearches(0);
    }

    @Test
    void openEndedSearches_createNoKeys() {
        search("nexon", null, null, 0, 9, "asc");
        search(null, 1000.0, null, 0, 9, "asc");
        search(null, null, 4, 0, 9, "asc");
        search(null, null, null, 5, 9, "asc");
        search(null, null, null, 0, 10, "asc");
        assertTrue(entries("car-search").isEmpty(), entries("car-search").keySet().toString());
        verifySearches(5);
    }

    @Test
    void sameSearchWrittenDifferently_sharesOneKey() {
        search(null, null, null, 0, 9, "asc");
        search("", null, null, 0, 9, "ASC");
        search(null, null, null, 0, 9, "anything");
        assertEquals(java.util.Set.of("fuel=-|type=-|gear=-|sort=price,asc|p=0|s=9"),
                entries("car-search").keySet());
        search(null, null, null, 0, 9, "DESC");
        assertEquals(2, entries("car-search").size());
    }
}
