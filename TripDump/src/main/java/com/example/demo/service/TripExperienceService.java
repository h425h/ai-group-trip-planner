package com.example.demo.service;

import com.example.demo.model.ItineraryStop;
import com.example.demo.model.Trip;
import com.example.demo.repository.ItineraryStopRepository;
import com.example.demo.repository.TripLegRepository;
import com.example.demo.repository.TripMemberRepository;
import com.example.demo.repository.TripRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TripExperienceService {
    private final DestinationService destinations;
    private final TripRepository trips;
    private final TripMemberRepository members;
    private final TripLegRepository legs;
    private final ItineraryStopRepository stops;

    public record StarterPackRequest(String cityId, List<String> attractionIds, Integer dayNumber, String startTime) {}
    public record StarterPackResult(int added, int skipped, List<ItineraryStop> stops) {}

    @Transactional
    public StarterPackResult addStarterPack(Long tripId, Long userId, StarterPackRequest request) {
        if (userId == null) throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Please sign in to continue.");
        var membership = members.findByTripIdAndUserId(tripId, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "You are not a member of this trip."));
        if (!List.of("OWNER", "EDITOR").contains(membership.getRole())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "View-only members cannot add activities.");
        }
        // Serialize starter-pack writes for this trip so rapid repeated requests cannot add duplicates.
        Trip trip = trips.findByIdForUpdate(tripId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Trip not found."));
        if (request == null || request.attractionIds() == null || request.attractionIds().isEmpty()
                || request.attractionIds().size() > 12 || request.attractionIds().stream().anyMatch(id -> id == null || id.isBlank())) {
            throw invalid("Choose between 1 and 12 places to add.");
        }
        if (new HashSet<>(request.attractionIds()).size() != request.attractionIds().size()) {
            throw invalid("Choose each place once.");
        }
        var city = destinations.findCityById(request.cityId()).orElseThrow(() -> invalid("Choose a city from the destination library."));
        int day = request.dayNumber() == null ? 0 : request.dayNumber();
        int totalDays = tripDays(trip);
        if (day < 1 || day > totalDays) throw invalid("Choose a day within your trip dates.");
        var tripLegs = legs.findByTripIdOrderByOrderIndexAsc(tripId);
        boolean primaryCity = destinations.findCity(trip.getCity(), trip.getCountry()).map(c -> c.id().equals(city.id())).orElse(false);
        boolean allowedLeg = tripLegs.stream().anyMatch(leg -> destinations.matchesCity(city, leg.getCity()) && day >= leg.getStartDay() && day <= leg.getEndDay());
        boolean anotherLegOnDay = tripLegs.stream().anyMatch(leg -> !destinations.matchesCity(city, leg.getCity()) && day >= leg.getStartDay() && day <= leg.getEndDay());
        if (!(allowedLeg || primaryCity && !anotherLegOnDay)) throw invalid("Choose a destination that belongs to this trip on the selected day.");

        int minute;
        try {
            if (request.startTime() == null || !request.startTime().matches("\\d{2}:\\d{2}")) throw new DateTimeParseException("Invalid time", "", 0);
            LocalTime time = LocalTime.parse(request.startTime());
            minute = time.getHour() * 60 + time.getMinute();
        } catch (DateTimeParseException e) { throw invalid("Choose a valid start time (HH:mm)."); }

        Map<String, DestinationService.Attraction> catalog = city.attractions().stream()
                .collect(Collectors.toMap(DestinationService.Attraction::id, Function.identity()));
        List<DestinationService.Attraction> selections = new ArrayList<>();
        for (String id : request.attractionIds()) {
            var attraction = catalog.get(id);
            if (attraction == null) throw invalid("One of the selected places does not belong to this destination.");
            if (attraction.duration() == null || attraction.duration() < 1 || attraction.duration() > 720) throw invalid("This place has no valid suggested duration.");
            selections.add(attraction);
        }
        var existing = stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
        int order = existing.stream().filter(stop -> stop.getDayNumber() == day).mapToInt(ItineraryStop::getOrderIndex).max().orElse(-1) + 1;
        List<ItineraryStop> additions = new ArrayList<>();
        int skipped = 0;
        for (var attraction : selections) {
            String stableId = city.id() + ":" + attraction.id();
            boolean duplicate = existing.stream().filter(stop -> !"DISCARDED".equals(stop.getStatus()))
                    .anyMatch(stop -> stableId.equals(stop.getDestinationAttractionId())
                            || DestinationService.normalize(attraction.name()).equals(DestinationService.normalize(stop.getName())));
            if (duplicate) { skipped++; continue; }
            int end = minute + attraction.duration();
            if (end >= 24 * 60) throw invalid("These places would finish after this day. Pick fewer places or start earlier.");
            String category = List.of("ACTIVITY", "FOOD", "STAY", "TRANSPORT", "MISC").contains(attraction.category()) ? attraction.category() : "ACTIVITY";
            additions.add(ItineraryStop.builder().trip(trip).createdBy(membership.getUser()).dayNumber(day).orderIndex(order++)
                    .time(formatTime(minute)).endTime(formatTime(end)).duration(attraction.duration())
                    .name(attraction.name()).location(attraction.name() + ", " + city.name() + ", " + city.country())
                    .note(attraction.description() + " Suggested visit duration; check opening times and tickets before travelling.")
                    .category(category).source("MANUAL").status("PROPOSED")
                    .latitude(attraction.latitude()).longitude(attraction.longitude())
                    .imageUrl(attraction.photo() == null ? null : attraction.photo().url())
                    .destinationAttractionId(stableId).build());
            minute = end + 30;
        }
        // All selections, dates and times have been validated before the first insert.
        return new StarterPackResult(additions.size(), skipped, additions.isEmpty() ? List.of() : stops.saveAll(additions));
    }

    private int tripDays(Trip trip) {
        try {
            LocalDate start = LocalDate.parse(trip.getRawStartDate());
            LocalDate end = LocalDate.parse(trip.getRawEndDate());
            long days = ChronoUnit.DAYS.between(start, end) + 1;
            if (days < 1 || days > 366) throw invalid("Set valid trip dates (up to 366 days) before adding places.");
            return (int) days;
        } catch (DateTimeParseException | NullPointerException e) {
            throw invalid("Set your trip start and end dates before adding places.");
        }
    }

    private static String formatTime(int minutes) { return String.format("%02d:%02d", minutes / 60, minutes % 60); }
    private static ResponseStatusException invalid(String message) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, message); }
}
