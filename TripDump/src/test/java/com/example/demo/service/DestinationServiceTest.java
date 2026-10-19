package com.example.demo.service;

import org.junit.jupiter.api.Test;

import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class DestinationServiceTest {
    private final DestinationService destinations = new DestinationService();

    @Test void catalogSupportsNamedDestinationsAndBilingualAliasesWithoutInventingUnknownCities() {
        assertEquals("sydney", destinations.findCity("悉尼", "澳洲").orElseThrow().id());
        assertEquals("paris", destinations.findCity("Paris", "FR").orElseThrow().id());
        assertEquals("sydney", destinations.findCityById("sydney").orElseThrow().id());
        assertTrue(destinations.findCity("Sydney", "Japan").isEmpty());
        assertTrue(destinations.findCity("My secret campsite", "Australia").isEmpty());
        assertTrue(destinations.findCityById(null).isEmpty());
    }

    @Test void catalogHasUniqueStableIdsAndAttributedPhotosAndValidVisitDurations() {
        assertTrue(destinations.catalog().countries().size() >= 30);
        assertTrue(destinations.catalog().cities().size() >= 60);
        var ids = new HashSet<String>();
        for (var city : destinations.catalog().cities()) {
            assertTrue(ids.add(city.id()), "Duplicate city: " + city.id());
            assertNotNull(city.photo()); assertTrue(city.photo().url().startsWith("https://"));
            assertNotNull(city.photo().sourceUrl()); assertFalse(city.photo().credit().isBlank());
            var attractions = new HashSet<String>();
            for (var attraction : city.attractions()) {
                assertTrue(attractions.add(attraction.id()));
                assertTrue(attraction.duration() > 0 && attraction.duration() <= 720);
                assertTrue(Math.abs(attraction.latitude()) <= 90); assertTrue(Math.abs(attraction.longitude()) <= 180);
                assertNotNull(attraction.photo()); assertFalse(attraction.photo().license().isBlank());
            }
        }
    }
}
