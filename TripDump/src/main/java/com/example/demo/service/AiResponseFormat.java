package com.example.demo.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Schemas shared by requests and local response validation. Array results use an object envelope. */
enum AiResponseFormat {
    INSPIRATIONS(true), MULTI_INSPIRATIONS(true), ITINERARY(true), DAY_ACTIVITIES(true), DAY_QUICK_ACTIONS(true), REPLACEMENT(false), TRAVEL_TIPS(false);

    private final boolean array;

    AiResponseFormat(boolean array) {
        this.array = array;
    }

    Map<String, Object> schema() {
        Map<String, Object> fields = new LinkedHashMap<>();
        if (this == TRAVEL_TIPS) {
            for (String field : List.of("visa", "currency", "tipping", "safety", "phrases", "transport", "weather", "culture")) {
                fields.put(field, Map.of("type", "string"));
            }
        } else {
            fields.put("name", Map.of("type", "string", "minLength", 1, "maxLength", 80));
            if (this == DAY_QUICK_ACTIONS) fields.put("stopId", Map.of("type", "integer", "minimum", 1));
            fields.put("note", Map.of("type", "string"));
            fields.put("category", Map.of("type", "string", "enum", List.of("FOOD", "STAY", "TRANSPORT", "ACTIVITY", "MISC")));
            fields.put("time", Map.of("type", "string", "pattern", "^([01][0-9]|2[0-3]):[0-5][0-9]$"));
            fields.put("duration", Map.of("type", "integer", "minimum", 1, "maximum", 1440));
            fields.put("estimatedCostPerPerson", Map.of("type", "number", "minimum", 0));
            fields.put("latitude", Map.of("type", List.of("number", "null"), "minimum", -90, "maximum", 90));
            fields.put("longitude", Map.of("type", List.of("number", "null"), "minimum", -180, "maximum", 180));
            if (this == INSPIRATIONS || this == MULTI_INSPIRATIONS) {
                if (this == MULTI_INSPIRATIONS) {
                    fields.put("sourceIndex", Map.of("type", "integer", "minimum", 1));
                }
                fields.put("confidence", Map.of("type", "string", "enum", List.of("HIGH", "MEDIUM", "LOW")));
                fields.put("suggestedDay", Map.of("type", "integer", "minimum", 1));
                for (String field : List.of("suggestedCity", "locationWarning", "travelOptions")) {
                    fields.put(field, Map.of("type", List.of("string", "null")));
                }
            } else if (this == ITINERARY) {
                fields.put("dayNumber", Map.of("type", "integer", "minimum", 1));
            }
        }
        Map<String, Object> item = objectSchema(fields);
        return array ? objectSchema(Map.of("activities", Map.of("type", "array", "items", item))) : item;
    }

    private static Map<String, Object> objectSchema(Map<String, Object> properties) {
        return Map.of("type", "object", "properties", properties,
                "required", new ArrayList<>(properties.keySet()), "additionalProperties", false);
    }

    String normalize(String text, ObjectMapper mapper, boolean envelope) {
        try {
            String cleaned = text.strip().replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "");
            JsonNode root = mapper.readTree(cleaned);
            JsonNode schemaNode = mapper.valueToTree(schema());
            if (array && !envelope) {
                validate(root, schemaNode.at("/properties/activities"));
                return mapper.writeValueAsString(root);
            }
            validate(root, schemaNode);
            return mapper.writeValueAsString(array ? root.get("activities") : root);
        } catch (AiServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new AiServiceException("AI returned an unreadable result. Please try again; no activities were added.");
        }
    }

    private static void validate(JsonNode value, JsonNode schema) {
        if (value == null) invalid();
        JsonNode type = schema.get("type");
        if (type.isArray()) {
            if (value.isNull()) return;
            type = type.get(0);
        }
        switch (type.stringValue()) {
            case "object" -> {
                if (!value.isObject()) invalid();
                for (JsonNode field : schema.get("required")) {
                    String name = field.stringValue();
                    validate(value.get(name), schema.get("properties").get(name));
                }
            }
            case "array" -> {
                if (!value.isArray()) invalid();
                for (JsonNode item : value) validate(item, schema.get("items"));
            }
            case "string" -> {
                if (!value.isString()) invalid();
                String text = value.stringValue();
                if (schema.has("pattern") && !text.matches(schema.get("pattern").stringValue())) invalid();
                if (schema.has("minLength") && text.length() < schema.get("minLength").intValue()) invalid();
                if (schema.has("maxLength") && text.length() > schema.get("maxLength").intValue()) invalid();
                if (schema.has("enum")) {
                    boolean allowed = false;
                    for (JsonNode option : schema.get("enum")) if (option.stringValue().equals(text)) allowed = true;
                    if (!allowed) invalid();
                }
            }
            case "number", "integer" -> {
                if (!value.isNumber() || ("integer".equals(type.stringValue()) && !value.isIntegralNumber())) invalid();
                double number = value.doubleValue();
                if (!Double.isFinite(number)) invalid();
                if (schema.has("minimum") && number < schema.get("minimum").doubleValue()) invalid();
                if (schema.has("maximum") && number > schema.get("maximum").doubleValue()) invalid();
            }
            default -> invalid();
        }
    }

    private static void invalid() {
        throw new AiServiceException("AI returned incomplete or invalid activity details. Please try again; no activities were added.");
    }
}
