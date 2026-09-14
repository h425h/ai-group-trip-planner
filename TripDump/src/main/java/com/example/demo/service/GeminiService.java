package com.example.demo.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

@Service
public class GeminiService {

    @Value("${gemini.api.key:}")
    private String apiKey;

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newHttpClient();

    public boolean isAvailable() {
        return apiKey != null && !apiKey.isBlank();
    }

    public String processInspiration(String type, String content, String metadata, String tripCity, String tripDates) {
        if (!isAvailable()) return null;

        String inputDescription = switch (type) {
            case "TEXT" -> "The user typed: \"" + content + "\"";
            case "LINK" -> {
                String desc = "The user shared a link: " + content;
                if (metadata != null && !metadata.isBlank()) desc += "\nTheir note about this link: " + metadata;
                yield desc;
            }
            case "IMAGE" -> {
                String desc = "The user shared a photo for inspiration.";
                if (metadata != null && !metadata.isBlank() && !"uploaded image".equals(metadata))
                    desc += "\nCaption: " + metadata;
                yield desc;
            }
            case "VOICE" -> {
                String desc = "The user recorded a voice note.";
                if (metadata != null && !metadata.isBlank() && !"voice note".equals(metadata))
                    desc += "\nTranscript/description: " + metadata;
                yield desc;
            }
            default -> {
                String desc = "The user uploaded a " + type.toLowerCase() + " file: " + content;
                if (metadata != null && !metadata.isBlank()) desc += "\nDescription: " + metadata;
                yield desc;
            }
        };

        String prompt = """
                You are a travel planner assistant. A user is planning a trip to %s (%s).
                They just added this inspiration to their trip:

                %s

                Extract specific activities, places, or events from this input. Each distinct thing they want to do should be a SEPARATE event.

                Return ONLY a JSON array of objects. Each object must have:
                - name (string, specific activity/place name, max 80 chars)
                - note (string, brief helpful description)
                - category (one of: FOOD, STAY, TRANSPORT, ACTIVITY, MISC)
                - time (string like "09:00", "12:30" — suggest a reasonable time of day for this activity)
                - duration (int, estimated duration in minutes, e.g. 60, 90, 120)
                - confidence (string: HIGH, MEDIUM, or LOW)

                Rules:
                - If the input mentions multiple distinct activities, create a SEPARATE event for each one.
                - For vague requests like "I want nice streets", suggest specific well-known places in %s.
                - HIGH confidence: you clearly understand what the user wants and can suggest a specific place/activity.
                - MEDIUM confidence: you can reasonably interpret it but aren't certain.
                - LOW confidence: you can't confidently interpret the input — set category to MISC.
                - Always return at least one event.
                - Return ONLY the JSON array, no markdown formatting, no explanation.
                """.formatted(tripCity, tripDates != null ? tripDates : "dates TBD", inputDescription, tripCity);

        try {
            String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.6-flash:generateContent?key=" + apiKey;
            String requestBody = objectMapper.writeValueAsString(new GeminiRequest(prompt));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                System.err.println("Gemini processInspiration error " + response.statusCode() + ": " + response.body());
                return null;
            }

            JsonNode root = objectMapper.readTree(response.body());
            String text = root.at("/candidates/0/content/parts/0/text").asText("");
            return text.strip();
        } catch (Exception e) {
            System.err.println("Gemini processInspiration failed: " + e.getMessage());
            return null;
        }
    }

    public String generateItinerary(String city, String dates, String budget, int groupSize, List<String> inspirations) {
        if (!isAvailable()) return null;

        String inspirationList = inspirations.isEmpty()
                ? "No specific ideas yet — suggest popular activities for this destination."
                : String.join("\n- ", inspirations);

        String prompt = String.format("""
                You are a travel planner. Create a day-by-day itinerary for a trip to %s.
                Dates: %s
                Budget: %s
                Group size: %d people

                The group has these ideas/inspirations:
                - %s

                Return ONLY a JSON array of objects with these fields:
                - dayNumber (int, starting at 1)
                - time (string like "09:00", "12:30", "19:00")
                - name (string, the activity name — keep it under 80 chars)
                - note (string, brief description)
                - category (one of: FOOD, STAY, TRANSPORT, ACTIVITY)

                Include 3-5 activities per day. Incorporate the group's inspirations naturally.
                Return ONLY the JSON array, no markdown formatting, no explanation.""",
                city, dates, budget, groupSize, inspirationList);

        try {
            String url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.6-flash:generateContent?key=" + apiKey;

            String requestBody = objectMapper.writeValueAsString(new GeminiRequest(prompt));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() != 200) {
                System.err.println("Gemini API error " + response.statusCode() + ": " + response.body());
                return null;
            }

            JsonNode root = objectMapper.readTree(response.body());
            String text = root.at("/candidates/0/content/parts/0/text").asText("");
            return text.strip();
        } catch (Exception e) {
            System.err.println("Gemini API call failed: " + e.getMessage());
            return null;
        }
    }

    record Part(String text) {}
    record Content(List<Part> parts) {}
    record GeminiRequest(List<Content> contents) {
        GeminiRequest(String prompt) {
            this(List.of(new Content(List.of(new Part(prompt)))));
        }
    }
}
