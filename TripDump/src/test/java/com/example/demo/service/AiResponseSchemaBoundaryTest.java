package com.example.demo.service;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

/** Boundary and malformed-response tests for structured AI output contracts. */
class AiResponseSchemaBoundaryTest {
    private final ObjectMapper mapper = new ObjectMapper();

    private Map<String, Object> validActivity() {
        Map<String, Object> activity = new LinkedHashMap<>();
        activity.put("name", "Museum");
        activity.put("note", "A short indoor visit");
        activity.put("category", "ACTIVITY");
        activity.put("time", "09:30");
        activity.put("duration", 60);
        activity.put("estimatedCostPerPerson", 20);
        activity.put("latitude", null);
        activity.put("longitude", 151.2);
        return activity;
    }

    private Map<String, Object> validFor(AiResponseFormat format) {
        Map<String, Object> row = validActivity();
        switch (format) {
            case INSPIRATIONS, MULTI_INSPIRATIONS -> {
                row.put("confidence", "HIGH");
                row.put("suggestedDay", 1);
                row.put("suggestedCity", null);
                row.put("locationWarning", null);
                row.put("travelOptions", null);
                if (format == AiResponseFormat.MULTI_INSPIRATIONS) row.put("sourceIndex", 1);
            }
            case ITINERARY -> row.put("dayNumber", 1);
            case DAY_QUICK_ACTIONS -> row.put("stopId", 9);
            default -> {}
        }
        return row;
    }

    private String json(Object value) { return mapper.writeValueAsString(value); }

    @Test void allActivityFormatsValidateAndUnwrapTheirCorrectEnvelopes() {
        for (AiResponseFormat format : List.of(AiResponseFormat.INSPIRATIONS,
                AiResponseFormat.MULTI_INSPIRATIONS, AiResponseFormat.ITINERARY,
                AiResponseFormat.DAY_ACTIVITIES, AiResponseFormat.DAY_QUICK_ACTIONS)) {
            String array = json(List.of(validFor(format)));
            assertEquals(array, format.normalize(array, mapper, false));
            assertEquals(array, format.normalize(json(Map.of("activities", List.of(validFor(format)))), mapper, true));
        }
        String replacement = json(validFor(AiResponseFormat.REPLACEMENT));
        assertEquals(replacement, AiResponseFormat.REPLACEMENT.normalize(replacement, mapper, false));
        assertEquals(replacement, AiResponseFormat.REPLACEMENT.normalize("```json\n" + replacement + "\n```", mapper, true));
    }

    @Test void travelTipsRequireAllTextFields() {
        Map<String, Object> tips = new LinkedHashMap<>();
        for (String field : List.of("visa", "currency", "tipping", "safety", "phrases", "transport", "weather", "culture")) {
            tips.put(field, "Information");
        }
        assertEquals(json(tips), AiResponseFormat.TRAVEL_TIPS.normalize(json(tips), mapper, false));
        tips.remove("currency");
        assertThrows(AiServiceException.class,
                () -> AiResponseFormat.TRAVEL_TIPS.normalize(json(tips), mapper, false));
    }

    @Test void invalidActivityFieldsAreRejectedIndividually() {
        Map<String, Object> baseline = validActivity();
        List<Map.Entry<String,Object>> invalid = List.of(
                Map.entry("name", ""), Map.entry("name", "X".repeat(81)),
                Map.entry("note", 42), Map.entry("category", "UNKNOWN"),
                Map.entry("time", "25:90"), Map.entry("duration", 0),
                Map.entry("duration", 1441), Map.entry("duration", 1.5),
                Map.entry("estimatedCostPerPerson", -0.5),
                Map.entry("latitude", -91), Map.entry("longitude", 181)
        );
        for (Map.Entry<String,Object> entry : invalid) {
            Map<String,Object> candidate = new LinkedHashMap<>(baseline);
            candidate.put(entry.getKey(), entry.getValue());
            assertThrows(AiServiceException.class,
                    () -> AiResponseFormat.REPLACEMENT.normalize(json(candidate), mapper, false),
                    "Invalid " + entry.getKey() + " must be rejected");
        }
        Map<String,Object> missing = new LinkedHashMap<>(baseline);
        missing.remove("name");
        assertThrows(AiServiceException.class,
                () -> AiResponseFormat.REPLACEMENT.normalize(json(missing), mapper, false));
        assertThrows(AiServiceException.class,
                () -> AiResponseFormat.REPLACEMENT.normalize("[1,2,3]", mapper, false));
        assertThrows(AiServiceException.class,
                () -> AiResponseFormat.REPLACEMENT.normalize("not-json", mapper, false));
    }

    @Test void nullCoordinatesAreAllowedButWrongTypesAreNot() {
        Map<String,Object> allowed = validActivity();
        allowed.put("longitude", null);
        assertNotNull(AiResponseFormat.REPLACEMENT.normalize(json(allowed), mapper, false));
        allowed.put("latitude", "south");
        assertThrows(AiServiceException.class,
                () -> AiResponseFormat.REPLACEMENT.normalize(json(allowed), mapper, false));
    }
}
