package com.example.demo.service;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** A local, attributed destination library. Catalog data is never treated as an AI recommendation. */
@Service
public class DestinationService {
    private final Catalog catalog;

    public DestinationService() {
        try (var input = new ClassPathResource("static/data/destinations.json").getInputStream()) {
            catalog = new ObjectMapper().readValue(input, Catalog.class);
        } catch (IOException e) {
            throw new IllegalStateException("The destination library could not be loaded", e);
        }
    }

    public Catalog catalog() { return catalog; }

    public Optional<City> findCityById(String id) {
        return catalog.cities().stream().filter(city -> city.id().equals(id)).findFirst();
    }

    public Optional<City> findCity(String name, String country) {
        if (name == null || name.isBlank()) return Optional.empty();
        return catalog.cities().stream().filter(city -> matchesCity(city, name))
                .filter(city -> country == null || country.isBlank() || matchesCountry(city, country)).findFirst();
    }

    public boolean matchesCity(City city, String value) {
        String text = normalize(value);
        return text.equals(normalize(city.id())) || text.equals(normalize(city.name()))
                || city.aliases() != null && city.aliases().stream().anyMatch(alias -> text.equals(normalize(alias)));
    }

    private boolean matchesCountry(City city, String value) {
        String text = normalize(value);
        if (text.equals(normalize(city.country())) || text.equals(normalize(city.countryCode()))) return true;
        return catalog.countries().stream().filter(country -> country.code().equalsIgnoreCase(city.countryCode()))
                .anyMatch(country -> country.aliases() != null && country.aliases().stream().anyMatch(alias -> text.equals(normalize(alias))));
    }

    public static String normalize(String value) {
        return Normalizer.normalize(value == null ? "" : value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").trim().toLowerCase(Locale.ROOT);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Catalog(List<Country> countries, List<City> cities) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Country(String code, String name, List<String> aliases) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record City(String id, String name, String countryCode, String country, List<String> aliases,
                       String region, Double latitude, Double longitude, String description, Photo photo,
                       List<Attraction> attractions) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Attraction(String id, String name, List<String> aliases, String category, Integer duration,
                             Double latitude, Double longitude, String description, Photo photo) {}
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Photo(String url, String sourceUrl, String credit, String license, String caption) {}
}
