package com.example.demo.service;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Country and city aliases work consistently with the checked-in destination catalog. */
class DestinationCatalogBranchMatrixTest {
    private final DestinationService catalog = new DestinationService();

    @Test void cityDiscoveryDifferentiatesNullBlankUnknownCountryAndCanonicalCountry() {
        assertTrue(catalog.findCity(null, null).isEmpty());
        assertTrue(catalog.findCity(" ", "Australia").isEmpty());
        var city = catalog.catalog().cities().getFirst();
        assertTrue(catalog.findCityById(city.id()).isPresent());
        assertTrue(catalog.findCity(city.name(), null).isPresent());
        assertTrue(catalog.findCity(city.name(), " ").isPresent());
        assertTrue(catalog.findCity(city.name(), city.country()).isPresent());
        assertTrue(catalog.findCity(city.name(), city.countryCode()).isPresent());
        assertTrue(catalog.findCity(city.name(), "Not A Real Country").isEmpty());
        assertTrue(catalog.findCityById("not-a-valid-city").isEmpty());
    }
    @Test void namesNormalizeAccentAndCaseAndCityAliasesAreRecognized() {
        assertEquals("sao paulo", DestinationService.normalize("  SÃO PAULO  "));
        assertEquals("", DestinationService.normalize(null));
        var city = catalog.catalog().cities().getFirst();
        assertTrue(catalog.matchesCity(city, city.id()));
        assertTrue(catalog.matchesCity(city, city.name().toUpperCase(Locale.ROOT)));
        if (city.aliases() != null && !city.aliases().isEmpty()) {
            assertTrue(catalog.matchesCity(city, city.aliases().getFirst()));
        }
        assertFalse(catalog.matchesCity(city, "deliberately-nonexistent-city"));
    }
}
