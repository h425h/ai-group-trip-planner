package com.example.demo.service;

import com.example.demo.model.ItineraryStop;
import com.example.demo.model.Trip;
import com.example.demo.repository.ItineraryStopRepository;
import com.example.demo.repository.TripMemberRepository;
import com.example.demo.repository.TripRepository;
import com.example.demo.repository.VoteRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/** Previews AI changes without saving, then applies only explicitly accepted, unchanged proposals. */
@Service
@RequiredArgsConstructor
public class DayQuickActionService {
    private final TripRepository trips;
    private final TripMemberRepository members;
    private final ItineraryStopRepository stops;
    private final VoteRepository votes;
    private final GeminiService ai;
    private final ObjectMapper mapper;

    public record Choice(long stopId, String name, String note, String category, String time,
                         int duration, double estimatedCostPerPerson, Double latitude, Double longitude) {}
    public record Original(long stopId, String name, String note, String category, String time,
                           Integer duration, Double estimatedCostPerPerson, Double latitude, Double longitude,
                           String status, String source, int dayNumber) {}
    public record Change(Original before, Choice after) {}
    public record Preview(String previewId, long tripId, int dayNumber, long userId, String action,
                          Instant createdAt, List<Change> changes) {}

    private void assertEditor(long tripId, long userId) {
        var member = members.findByTripIdAndUserId(tripId, userId)
                .orElseThrow(() -> new IllegalStateException("Not a trip member"));
        if ("VIEWER".equals(member.getRole()))
            throw new IllegalStateException("View-only members cannot change activities");
    }

    public Preview preview(long tripId, int day, long userId, String action) {
        assertEditor(tripId, userId);
        if (!Set.of("cheaper", "walking", "surprise").contains(action))
            throw new IllegalArgumentException("Choose a valid quick action");
        if (day < 1 || day > 366) throw new IllegalArgumentException("Choose a valid trip day");
        Trip trip = trips.findById(tripId).orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        List<ItineraryStop> dayStops = stops.findByTripIdAndDayNumberOrderByOrderIndex(tripId, day);
        List<ItineraryStop> eligible = dayStops.stream()
                .filter(s -> "PROPOSED".equals(s.getStatus()) && votes.countByItemId(s.getId()) == 0)
                .limit(5).toList();
        if (eligible.isEmpty())
            throw new IllegalArgumentException("This day has no unconfirmed, unvoted activities available to revise.");
        if (!ai.isAvailable()) throw new AiServiceException("Configure an AI provider before using quick actions.");
        List<Map<String, Object>> context = new ArrayList<>();
        for (ItineraryStop s : dayStops) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("stopId", s.getId());
            entry.put("name", s.getName());
            entry.put("time", s.getTime());
            entry.put("duration", s.getDuration());
            entry.put("category", s.getCategory());
            entry.put("estimatedCostPerPerson", s.getEstimatedCostPerPerson());
            entry.put("latitude", s.getLatitude());
            entry.put("longitude", s.getLongitude());
            entry.put("protected", !eligible.contains(s));
            context.add(entry);
        }
        String json = ai.suggestDayQuickAction(trip.getCity(), day, trip.getBudget(), action,
                mapper.writeValueAsString(context));
        List<Map<String, Object>> response;
        try {
            response = mapper.readValue(json, new TypeReference<>() {});
        } catch (Exception e) {
            throw new AiServiceException("AI returned an unreadable preview. No changes were saved.");
        }
        if (response == null || response.isEmpty() || response.size() > eligible.size())
            throw new AiServiceException("AI returned an invalid number of changes. Nothing was saved.");
        Set<Long> allowed = new HashSet<>();
        for (ItineraryStop s : eligible) allowed.add(s.getId());
        Set<Long> seen = new HashSet<>();
        Set<String> replacementNames = new HashSet<>();
        List<Change> changes = new ArrayList<>();
        for (var row : response) {
            try {
                Object idValue = row.get("stopId");
                if (!(idValue instanceof Number num) || !Double.isFinite(num.doubleValue())
                        || num.doubleValue() != num.longValue()) throw new IllegalArgumentException();
                long id = num.longValue();
                if (!allowed.contains(id) || !seen.add(id)) throw new IllegalArgumentException();
                ItineraryStop original = eligible.stream().filter(s -> s.getId() == id).findFirst().orElseThrow();
                Choice proposed = new Choice(id,
                        requiredText(row, "name", 80), requiredText(row, "note", 500),
                        requiredText(row, "category", 20), requiredText(row, "time", 5),
                        requiredInt(row, "duration", 1, 1440), requiredDouble(row, "estimatedCostPerPerson", 0, 1_000_000),
                        optionalCoordinate(row, "latitude", -90, 90), optionalCoordinate(row, "longitude", -180, 180));
                if (!Set.of("FOOD", "STAY", "TRANSPORT", "ACTIVITY", "MISC").contains(proposed.category())
                        || !proposed.time().matches("^([01][0-9]|2[0-3]):[0-5][0-9]$")) throw new IllegalArgumentException();
                // Never propose a more expensive alternative under the "Make cheaper" action.
                if ("cheaper".equals(action) && original.getEstimatedCostPerPerson() != null
                        && proposed.estimatedCostPerPerson() >= original.getEstimatedCostPerPerson())
                    throw new IllegalArgumentException();
                String normalizedName = proposed.name().trim().toLowerCase(Locale.ROOT);
                if (!replacementNames.add(normalizedName)
                        || dayStops.stream().anyMatch(other -> !seen.contains(other.getId())
                            && other.getId() != id && normalizedName.equalsIgnoreCase(other.getName())))
                    throw new IllegalArgumentException();
                changes.add(new Change(original(original), proposed));
            } catch (RuntimeException e) {
                throw new AiServiceException("AI suggested an invalid activity. Nothing was saved.");
            }
        }
        return new Preview(UUID.randomUUID().toString(), tripId, day, userId, action,
                Instant.now(), List.copyOf(changes));
    }

    @Transactional
    public List<ItineraryStop> apply(Preview preview, long tripId, long userId, String previewId, List<Long> selected) {
        assertEditor(tripId, userId);
        if (preview == null || !preview.previewId().equals(previewId) || preview.tripId() != tripId
                || preview.userId() != userId || Duration.between(preview.createdAt(), Instant.now()).toMinutes() >= 10)
            throw new IllegalArgumentException("Preview expired. Generate a new suggestion.");
        if (selected == null || selected.isEmpty()) throw new IllegalArgumentException("Choose at least one change.");
        if (selected.size() != new HashSet<>(selected).size()) throw new IllegalArgumentException("Duplicate activity selection.");
        Map<Long, Change> byId = new HashMap<>();
        preview.changes().forEach(ch -> byId.put(ch.after().stopId(), ch));
        List<ItineraryStop> target = new ArrayList<>();
        // Validate all activities before modifying any, so stale or protected items reject the entire batch.
        for (Long id : selected) {
            Change change = byId.get(id);
            if (change == null) throw new IllegalArgumentException("Activity is not part of this preview.");
            ItineraryStop current = stops.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Activity was deleted. Generate a new preview."));
            if (current.getTrip() == null || !current.getTrip().getId().equals(tripId)
                    || current.getDayNumber() != preview.dayNumber()
                    || !original(current).equals(change.before()) || votes.countByItemId(id) != 0
                    || !"PROPOSED".equals(current.getStatus())) {
                throw new IllegalStateException("An activity changed or received votes. Generate a fresh preview.");
            }
            target.add(current);
        }
        // A newly inserted activity can make a previously unique suggestion a duplicate.
        Set<Long> changingIds = new HashSet<>(selected);
        Set<String> existingNames = new HashSet<>();
        for (ItineraryStop other : stops.findByTripIdAndDayNumberOrderByOrderIndex(tripId, preview.dayNumber())) {
            if (!changingIds.contains(other.getId()) && other.getName() != null)
                existingNames.add(other.getName().trim().toLowerCase(Locale.ROOT));
        }
        for (Long id : selected) {
            if (!existingNames.add(byId.get(id).after().name().trim().toLowerCase(Locale.ROOT)))
                throw new IllegalStateException("An activity now has the same name as a suggestion. Generate a fresh preview.");
        }
        for (ItineraryStop current : target) {
            Choice c = byId.get(current.getId()).after();
            boolean placeChanged = !Objects.equals(current.getName(), c.name());
            current.setName(c.name());
            current.setNote(c.note());
            current.setCategory(c.category());
            current.setTime(c.time());
            current.setDuration(c.duration());
            current.setEndTime(LocalTime.parse(c.time()).plusMinutes(c.duration()).format(DateTimeFormatter.ofPattern("HH:mm")));
            current.setEstimatedCostPerPerson(c.estimatedCostPerPerson());
            current.setLatitude(c.latitude());
            current.setLongitude(c.longitude());
            current.setAiReason("AI suggestion: " + switch (preview.action()) {
                case "cheaper" -> "Make cheaper";
                case "walking" -> "Less walking";
                default -> "Surprise us";
            });
            // Do not claim a substituted destination came from the original inspiration.
            if (placeChanged) current.setInspiration(null);
            current.setSource("AI");
        }
        return stops.saveAll(target);
    }

    private static Original original(ItineraryStop s) {
        return new Original(s.getId(), s.getName(), s.getNote(), s.getCategory(), s.getTime(),
                s.getDuration(), s.getEstimatedCostPerPerson(), s.getLatitude(), s.getLongitude(),
                s.getStatus(), s.getSource(), s.getDayNumber());
    }
    private static String requiredText(Map<String, Object> row, String key, int max) {
        Object value = row.get(key);
        if (!(value instanceof String s) || s.length() > max || (key.equals("name") && s.isBlank()))
            throw new IllegalArgumentException();
        return s.trim();
    }
    private static int requiredInt(Map<String, Object> row, String key, int min, int max) {
        Object obj = row.get(key);
        if (!(obj instanceof Number n) || n.doubleValue() != n.intValue() || n.intValue() < min || n.intValue() > max)
            throw new IllegalArgumentException();
        return n.intValue();
    }
    private static double requiredDouble(Map<String, Object> row, String key, double min, double max) {
        Object obj = row.get(key);
        if (!(obj instanceof Number n) || !Double.isFinite(n.doubleValue()) || n.doubleValue() < min || n.doubleValue() > max)
            throw new IllegalArgumentException();
        return n.doubleValue();
    }
    private static Double optionalCoordinate(Map<String, Object> row, String key, double min, double max) {
        Object obj = row.get(key);
        if (obj == null) return null;
        if (!(obj instanceof Number n) || !Double.isFinite(n.doubleValue()) || n.doubleValue() < min || n.doubleValue() > max)
            throw new IllegalArgumentException();
        return n.doubleValue();
    }
}
