package com.example.demo.service;

import com.example.demo.dto.*;
import com.example.demo.model.*;
import com.example.demo.repository.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@RequiredArgsConstructor
public class TripService {

    private final DestinationService destinationService;

    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final InspirationRepository inspirationRepository;
    private final ItineraryStopRepository itineraryStopRepository;
    private final BudgetItemRepository budgetItemRepository;
    private final InvitationRepository invitationRepository;
    private final UserRepository userRepository;
    private final VoteRepository voteRepository;
    private final ExpenseRepository expenseRepository;
    private final ExpenseShareRepository expenseShareRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final TripLegRepository tripLegRepository;
    private final GeminiService geminiService;
    private final UploadedMediaAccess uploadedMediaAccess;
    private final ObjectMapper objectMapper;

    public List<Trip> getTripsForUser(Long userId) {
        return tripRepository.findTripsByUserId(userId);
    }

    @Transactional
    public Trip createTrip(CreateTripRequest request, Long userId) {
        String raw = request.getDestination() == null ? "" : request.getDestination().trim();
        if (raw.isBlank() || raw.length() > 120) throw new IllegalArgumentException("Enter a destination between 1 and 120 characters.");
        validateTravelDates(request.getStartDate(), request.getEndDate());
        if (request.getPeople() < 1 || request.getPeople() > 100) throw new IllegalArgumentException("Choose between 1 and 100 travellers.");
        var destination = request.getDestinationId() != null && !request.getDestinationId().isBlank()
                ? Optional.of(destinationService.findCityById(request.getDestinationId()).orElseThrow(() -> new IllegalArgumentException("Choose a destination from the list, or use a custom city.")))
                : destinationService.findCity(raw, request.getCountry());
        String city = destination.map(DestinationService.City::name).orElse(raw);
        String country = destination.map(DestinationService.City::country).orElse(request.getCountry());
        if (request.getLegs() != null) {
            if (request.getLegs().size() > 20) throw new IllegalArgumentException("Choose up to 20 city stops.");
            long days = request.getStartDate() == null || request.getStartDate().isBlank() ? 366 : ChronoUnit.DAYS.between(LocalDate.parse(request.getStartDate()), LocalDate.parse(request.getEndDate())) + 1;
            for (var leg : request.getLegs()) {
                if (leg.getCity() == null || leg.getCity().isBlank() || leg.getCity().length() > 120 || leg.getStartDay() < 1 || leg.getEndDay() < leg.getStartDay() || leg.getEndDay() > days)
                    throw new IllegalArgumentException("Each city stop needs a name and a valid day range inside your trip.");
            }
        }

        Trip trip = Trip.builder()
                .city(city)
                .country(country)
                .title(city + ", your way.")
                .dates(request.getDates() != null ? request.getDates() : "Dates TBD")
                .rawStartDate(request.getStartDate())
                .rawEndDate(request.getEndDate())
                .budget(request.getBudget() != null ? request.getBudget() : "Budget TBD")
                .groupSize(request.getPeople() > 0 ? request.getPeople() : 1)
                .status("New")
                .imageUrl("/images/custom-destination.svg")
                .build();
        if (destination.isPresent()) applyDestinationCover(trip, destination.get());
        trip = tripRepository.save(trip);

        if (request.getLegs() != null && !request.getLegs().isEmpty()) {
            for (int i = 0; i < request.getLegs().size(); i++) {
                var leg = request.getLegs().get(i);
                tripLegRepository.save(TripLeg.builder()
                        .trip(trip).city(leg.getCity())
                        .startDay(leg.getStartDay()).endDay(leg.getEndDay())
                        .orderIndex(i).build());
            }
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        TripMember member = TripMember.builder()
                .trip(trip)
                .user(user)
                .role("OWNER")
                .build();
        tripMemberRepository.save(member);

        return trip;
    }

    private void applyDestinationCover(Trip trip, DestinationService.City city) {
        if (city.photo() == null || city.photo().url() == null) return;
        trip.setImageUrl(city.photo().url());
        trip.setCoverSourceUrl(city.photo().sourceUrl());
        trip.setCoverCredit(city.photo().credit());
        trip.setCoverLicense(city.photo().license());
    }

    private void validateTravelDates(String start, String end) {
        boolean hasStart = start != null && !start.isBlank(), hasEnd = end != null && !end.isBlank();
        if (hasStart != hasEnd) throw new IllegalArgumentException("Choose both a start date and an end date.");
        if (!hasStart) return;
        try {
            long days = ChronoUnit.DAYS.between(LocalDate.parse(start), LocalDate.parse(end));
            if (days < 0 || days > 365) throw new IllegalArgumentException("Your end date must be on or after the start, with a trip no longer than one year.");
        } catch (java.time.format.DateTimeParseException e) { throw new IllegalArgumentException("Choose valid travel dates."); }
    }

    public TripDetailResponse getTripDetail(Long tripId, Long userId) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));

        List<TripMember> members = tripMemberRepository.findByTripId(tripId);
        if (userId != null) {
            boolean isMember = members.stream().anyMatch(m -> m.getUser().getId().equals(userId));
            if (!isMember) {
                throw new IllegalStateException("You are not a member of this trip");
            }
        }
        
        List<Inspiration> allInspirations = inspirationRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        List<Inspiration> activeInspirations = allInspirations.stream()
                .filter(i -> !"USED".equals(i.getProcessingStatus()))
                .toList();
        List<ItineraryStop> itinerary = itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
        List<BudgetItem> budgetItems = budgetItemRepository.findByTripId(tripId);
        List<Invitation> invitations = invitationRepository.findByTripId(tripId);
        List<TripLeg> legs = tripLegRepository.findByTripIdOrderByOrderIndexAsc(tripId);

        List<TripDetailResponse.MemberInfo> memberInfos = members.stream()
                .map(m -> TripDetailResponse.MemberInfo.builder()
                        .userId(m.getUser().getId())
                        .name(m.getUser().getName())
                        .role(m.getRole())
                        .build())
                .toList();

        long usedCount = allInspirations.stream()
                .filter(i -> "USED".equals(i.getProcessingStatus())).count();

        return TripDetailResponse.builder()
                .trip(trip)
                .inspirationCount(activeInspirations.size())
                .usedInspirationCount(usedCount)
                .memberCount(members.size())
                .members(memberInfos)
                .inspirations(activeInspirations)
                .itinerary(itinerary)
                .budgetItems(budgetItems)
                .invitations(invitations)
                .legs(legs)
                .build();
    }


    @Transactional
    public Trip toggleOwedCleared(Long tripId) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        trip.setOwedCleared(!trip.isOwedCleared());
        return tripRepository.save(trip);
    }

    @Transactional
    public Trip editTrip(Long tripId, String city, String title, String dates, String budget, String status, String imageUrl, String startDate, String endDate, String country, List<CreateTripRequest.LegInput> legs) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        validateTravelDates(startDate != null ? startDate : trip.getRawStartDate(), endDate != null ? endDate : trip.getRawEndDate());
        boolean destinationChanged = (city != null && !city.equals(trip.getCity())) || (country != null && !country.equals(trip.getCountry()));
        if (city != null && (city.isBlank() || city.length() > 120)) throw new IllegalArgumentException("Enter a city between 1 and 120 characters.");
        if (city != null) trip.setCity(city.trim());
        if (title != null && !title.isBlank()) trip.setTitle(title);
        if (dates != null) trip.setDates(dates);
        if (budget != null) trip.setBudget(budget);
        if (status != null) trip.setStatus(status);
        if (imageUrl != null && !imageUrl.isBlank()) trip.setImageUrl(imageUrl);
        if (startDate != null) trip.setRawStartDate(startDate);
        if (endDate != null) trip.setRawEndDate(endDate);
        if (country != null) trip.setCountry(country);
        var catalogCity = destinationService.findCity(trip.getCity(), trip.getCountry());
        if (catalogCity.isPresent()) { trip.setCity(catalogCity.get().name()); trip.setCountry(catalogCity.get().country()); }
        if (legs != null) {
            if (legs.size() > 20) throw new IllegalArgumentException("Choose up to 20 city stops.");
            long maxDay = trip.getRawStartDate() == null || trip.getRawStartDate().isBlank() ? 366 : ChronoUnit.DAYS.between(LocalDate.parse(trip.getRawStartDate()), LocalDate.parse(trip.getRawEndDate())) + 1;
            for (var leg : legs) {
                if (leg.getCity() == null || leg.getCity().isBlank() || leg.getCity().length() > 120 || leg.getStartDay() < 1 || leg.getEndDay() < leg.getStartDay() || leg.getEndDay() > maxDay)
                    throw new IllegalArgumentException("Each city stop needs a name and a valid day range inside your trip.");
            }
        }
        if (imageUrl != null && !imageUrl.isBlank()) {
            DestinationService.Photo matchingPhoto = destinationService.catalog().cities().stream()
                    .flatMap(c -> java.util.stream.Stream.concat(java.util.stream.Stream.of(c.photo()),
                            c.attractions() == null ? java.util.stream.Stream.empty() : c.attractions().stream().map(DestinationService.Attraction::photo)))
                    .filter(Objects::nonNull).filter(p -> imageUrl.equals(p.url())).findFirst().orElse(null);
            trip.setCoverSourceUrl(matchingPhoto == null ? null : matchingPhoto.sourceUrl());
            trip.setCoverCredit(matchingPhoto == null ? null : matchingPhoto.credit());
            trip.setCoverLicense(matchingPhoto == null ? null : matchingPhoto.license());
        } else if (destinationChanged) {
            trip.setImageUrl("/images/custom-destination.svg");
            trip.setCoverSourceUrl(null); trip.setCoverCredit(null); trip.setCoverLicense(null);
            if (catalogCity.isPresent()) applyDestinationCover(trip, catalogCity.get());
        }
        trip = tripRepository.save(trip);

        if (legs != null) {
            tripLegRepository.deleteByTripId(tripId);
            for (int i = 0; i < legs.size(); i++) {
                var leg = legs.get(i);
                tripLegRepository.save(TripLeg.builder()
                        .trip(trip).city(leg.getCity())
                        .startDay(leg.getStartDay()).endDay(leg.getEndDay())
                        .orderIndex(i).build());
            }
        }

        if (trip.getRawStartDate() != null && trip.getRawEndDate() != null) {
            try {
                LocalDate start = LocalDate.parse(trip.getRawStartDate());
                LocalDate end = LocalDate.parse(trip.getRawEndDate());
                long days = ChronoUnit.DAYS.between(start, end) + 1;
                if (days > 0) {
                    List<ItineraryStop> stops = itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
                    for (ItineraryStop s : stops) {
                        if (s.getDayNumber() > days) {
                            s.setDayNumber(0);
                            itineraryStopRepository.save(s);
                        }
                    }
                }
            } catch (Exception e) {}
        }
        return trip;
    }

    @Transactional
    public void deleteInspiration(Long tripId, Long inspId, Long userId) {
        boolean isMember = tripMemberRepository.findByTripId(tripId).stream()
                .anyMatch(m -> m.getUser().getId().equals(userId));
        if (!isMember) throw new IllegalStateException("Not a member of this trip");

        Inspiration insp = inspirationRepository.findById(inspId)
                .orElseThrow(() -> new IllegalArgumentException("Inspiration not found"));
        if (!insp.getTrip().getId().equals(tripId)) throw new IllegalArgumentException("Inspiration not in this trip");
        itineraryStopRepository.clearInspirationReference(inspId);
        inspirationRepository.delete(insp);
    }

    @Transactional
    public ItineraryStop proposeActivity(Long tripId, Long userId, int dayNumber, String time, String name, String note, String category, Integer duration, Double estimatedCostPerPerson, Double latitude, Double longitude) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        List<ItineraryStop> existing = itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, dayNumber);
        int nextOrder = existing.isEmpty() ? 0 : existing.get(existing.size() - 1).getOrderIndex() + 1;

        String endTime = null;
        if (time != null && duration != null) {
            LocalTime start = LocalTime.parse(time, DateTimeFormatter.ofPattern("HH:mm"));
            endTime = start.plusMinutes(duration).format(DateTimeFormatter.ofPattern("HH:mm"));
        }

        displaceConflictingAiFills(tripId, dayNumber, time, duration);

        ItineraryStop stop = ItineraryStop.builder()
                .trip(trip).dayNumber(dayNumber).orderIndex(nextOrder)
                .time(time).name(name).note(note)
                .category(category != null ? category : "ACTIVITY")
                .source("MANUAL").status("PROPOSED")
                .duration(duration).endTime(endTime)
                .estimatedCostPerPerson(estimatedCostPerPerson)
                .latitude(latitude).longitude(longitude)
                .createdBy(user)
                .build();
        return itineraryStopRepository.save(stop);
    }

    @Transactional
    public ItineraryStop setItemStatus(Long stopId, String status, Long callerId) {
        ItineraryStop stop = itineraryStopRepository.findById(stopId)
                .orElseThrow(() -> new IllegalArgumentException("Item not found"));
        TripMember member = tripMemberRepository.findByTripIdAndUserId(stop.getTrip().getId(), callerId)
                .orElseThrow(() -> new IllegalStateException("Not a member of this trip"));
        if (!"OWNER".equals(member.getRole())) {
            throw new IllegalStateException("Only the trip owner can confirm or reject activities");
        }
        if (status == null || !Set.of("PROPOSED", "CONFIRMED", "DISCARDED").contains(status)) {
            throw new IllegalArgumentException("Invalid activity status");
        }
        stop.setStatus(status);
        return itineraryStopRepository.save(stop);
    }

    @Transactional
    public List<ItineraryStop> moveStop(Long tripId, Long stopId, String direction, Long callerId) {
        TripMember member = tripMemberRepository.findByTripIdAndUserId(tripId, callerId)
                .orElseThrow(() -> new IllegalStateException("Not a member of this trip"));
        if ("VIEWER".equals(member.getRole())) {
            throw new IllegalStateException("Viewers cannot reorder activities");
        }
        if (!"up".equals(direction) && !"down".equals(direction)) {
            throw new IllegalArgumentException("Direction must be up or down");
        }
        ItineraryStop selected = itineraryStopRepository.findById(stopId)
                .orElseThrow(() -> new IllegalArgumentException("Activity not found"));
        if (!selected.getTrip().getId().equals(tripId)) {
            throw new IllegalArgumentException("Activity does not belong to this trip");
        }
        List<ItineraryStop> dayStops = new ArrayList<>(
                itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, selected.getDayNumber()));
        dayStops.sort(Comparator.comparingInt(ItineraryStop::getOrderIndex).thenComparing(ItineraryStop::getId));
        int index = -1;
        for (int i = 0; i < dayStops.size(); i++) {
            if (dayStops.get(i).getId().equals(stopId)) { index = i; break; }
        }
        if (index < 0) throw new IllegalArgumentException("Activity not found on this day");
        int target = index + ("up".equals(direction) ? -1 : 1);
        if (target < 0 || target >= dayStops.size()) return dayStops;
        Collections.swap(dayStops, index, target);
        // Renumber to normalise legacy duplicates/gaps and persist the complete day order.
        for (int i = 0; i < dayStops.size(); i++) dayStops.get(i).setOrderIndex(i);
        return itineraryStopRepository.saveAll(dayStops);
    }

    @Transactional
    public void deleteStop(Long stopId) {
        voteRepository.deleteByItemId(stopId);
        expenseRepository.findByTripIdOrderByCreatedAtDesc(
                itineraryStopRepository.findById(stopId).map(s -> s.getTrip().getId()).orElse(0L))
                .stream().filter(e -> e.getItem() != null && e.getItem().getId().equals(stopId))
                .forEach(e -> { expenseShareRepository.deleteByExpenseId(e.getId()); expenseRepository.delete(e); });
        itineraryStopRepository.deleteById(stopId);
    }

    @Transactional
    public Map<String, Object> smartAddInspiration(Long tripId, Long userId, String type, String content, String metadata) {
        verifyUploadedInspiration(tripId, type, content);
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        Inspiration insp = Inspiration.builder()
                .trip(trip).addedBy(user)
                .type(type).content(content).metadata(metadata)
                .processingStatus("PROCESSING")
                .build();
        insp = inspirationRepository.save(insp);

        List<Map<String, Object>> generatedStops = new ArrayList<>();

        if (geminiService.isAvailable()) {
            try {
                String currency = extractCurrency(trip.getBudget());
                String locationContext = buildLocationContext(tripId, trip.getCity());
                String json = geminiService.processInspiration(type, content, metadata, trip.getCity(), trip.getDates(), currency, locationContext);
                if (json != null) {
                    String cleaned = json.replaceAll("^```json\\s*", "").replaceAll("```\\s*$", "").strip();
                    List<Map<String, Object>> items = objectMapper.readValue(cleaned, new TypeReference<>() {});

                    for (Map<String, Object> item : items) {
                        String time = (String) item.getOrDefault("time", "09:00");
                        String category = (String) item.getOrDefault("category", "ACTIVITY");
                        String confidence = (String) item.getOrDefault("confidence", "MEDIUM");
                        Integer duration = item.get("duration") instanceof Number n ? n.intValue() : null;
                        Double costPerPerson = item.get("estimatedCostPerPerson") instanceof Number n2 ? n2.doubleValue() : null;
                        String locationWarning = (String) item.get("locationWarning");
                        String travelOptions = (String) item.get("travelOptions");
                        String suggestedCity = (String) item.get("suggestedCity");
                        int suggestedDay = item.get("suggestedDay") instanceof Number nd ? nd.intValue() : 1;

                        if ("LOW".equals(confidence)) {
                            category = "MISC";
                        }

                        String endTime = null;
                        if (time != null && duration != null) {
                            LocalTime start = LocalTime.parse(time, DateTimeFormatter.ofPattern("HH:mm"));
                            endTime = start.plusMinutes(duration).format(DateTimeFormatter.ofPattern("HH:mm"));
                        }

                        List<ItineraryStop> existing = itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, suggestedDay);
                        int nextOrder = existing.isEmpty() ? 0 : existing.get(existing.size() - 1).getOrderIndex() + 1;

                        String note = (String) item.getOrDefault("note", "");
                        note = stripEmojis(note);
                        if ("LOW".equals(confidence)) {
                            note = "[Needs review] " + note;
                        }

                        String stopName = stripEmojis(truncate((String) item.getOrDefault("name", "Activity"), 80));

                        displaceConflictingAiFills(tripId, suggestedDay, time, duration);

                        Double lat = item.get("latitude") instanceof Number nl ? nl.doubleValue() : null;
                        Double lng = item.get("longitude") instanceof Number nlg ? nlg.doubleValue() : null;

                        ItineraryStop stop = ItineraryStop.builder()
                                .trip(trip).dayNumber(suggestedDay).orderIndex(nextOrder)
                                .time(time).name(stopName)
                                .note(note).source("MANUAL").category(category)
                                .status("PROPOSED").duration(duration).endTime(endTime)
                                .estimatedCostPerPerson(costPerPerson)
                                .latitude(lat).longitude(lng)
                                .createdBy(user).inspiration(insp)
                                .build();
                        ItineraryStop saved = itineraryStopRepository.save(stop);

                        Map<String, Object> stopInfo = new HashMap<>();
                        stopInfo.put("id", saved.getId());
                        stopInfo.put("name", saved.getName());
                        stopInfo.put("category", saved.getCategory());
                        stopInfo.put("time", saved.getTime());
                        stopInfo.put("duration", saved.getDuration());
                        stopInfo.put("confidence", confidence);
                        stopInfo.put("note", saved.getNote());
                        stopInfo.put("dayNumber", suggestedDay);
                        if (costPerPerson != null) stopInfo.put("estimatedCostPerPerson", costPerPerson);
                        stopInfo.put("currency", currency);
                        if (locationWarning != null) stopInfo.put("locationWarning", locationWarning);
                        if (travelOptions != null) stopInfo.put("travelOptions", travelOptions);
                        if (suggestedCity != null) stopInfo.put("suggestedCity", suggestedCity);
                        generatedStops.add(stopInfo);
                    }

                    insp.setProcessingStatus("COMPLETE");
                    insp.setExtractedJson(cleaned);
                    inspirationRepository.save(insp);
                }
            } catch (AiServiceException e) {
                insp.setProcessingStatus("FAILED");
                inspirationRepository.save(insp);
                Map<String, Object> result = new HashMap<>();
                result.put("inspiration", insp);
                result.put("generatedStops", generatedStops);
                result.put("aiAvailable", geminiService.isAvailable());
                result.put("aiError", e.getMessage());
                return result;
            } catch (Exception e) {
                insp.setProcessingStatus("FAILED");
                inspirationRepository.save(insp);
                return Map.of("inspiration", insp, "generatedStops", generatedStops,
                        "aiAvailable", true, "aiError", "Could not process these suggestions. Please try again.");
            }
        } else {
            insp.setProcessingStatus("PENDING");
            inspirationRepository.save(insp);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("inspiration", insp);
        result.put("generatedStops", generatedStops);
        result.put("aiAvailable", geminiService.isAvailable());
        return result;
    }

    private void verifyUploadedInspiration(Long tripId, String type, String content) {
        if (("IMAGE".equals(type) || "VOICE".equals(type))
                && !uploadedMediaAccess.belongsToTrip(content, tripId)) {
            throw new IllegalArgumentException("Upload this file to the current trip before adding it.");
        }
    }

    public Inspiration addInspiration(Long tripId, Long userId, String type, String content, String metadata) {
        verifyUploadedInspiration(tripId, type, content);
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        Inspiration insp = Inspiration.builder()
                .trip(trip)
                .addedBy(user)
                .type(type)
                .content(content)
                .metadata(metadata)
                .processingStatus("PENDING")
                .build();
        return inspirationRepository.save(insp);
    }

    public List<ItineraryStop> getItinerary(Long tripId, int day) {
        return itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, day);
    }

    public List<Inspiration> getInspirationHistory(Long tripId) {
        return inspirationRepository.findByTripIdOrderByCreatedAtDesc(tripId).stream()
                .filter(i -> "USED".equals(i.getProcessingStatus()))
                .toList();
    }

    @Transactional
    public void clearInspirationHistory(Long tripId) {
        List<Inspiration> used = inspirationRepository.findByTripIdOrderByCreatedAtDesc(tripId).stream()
                .filter(i -> "USED".equals(i.getProcessingStatus()))
                .toList();
        for (Inspiration inspiration : used) {
            itineraryStopRepository.clearInspirationReference(inspiration.getId());
        }
        inspirationRepository.deleteAll(used);
    }

    public List<ItineraryStop> generateItinerary(Long tripId) {
        tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        // Archive completed inspirations only if they are linked to saved activities.
        List<ItineraryStop> saved = itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
        for (ItineraryStop stop : saved) {
            Inspiration source = stop.getInspiration();
            if (source != null && "COMPLETE".equals(source.getProcessingStatus())) {
                source.setProcessingStatus("USED");
                inspirationRepository.save(source);
            }
        }
        return saved;
    }

    public Map<String, Object> processAllInspirations(Long tripId) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));

        List<Inspiration> pending = inspirationRepository.findByTripIdOrderByCreatedAtDesc(tripId).stream()
                .filter(i -> "PENDING".equals(i.getProcessingStatus()) || "PROCESSING".equals(i.getProcessingStatus()) || "FAILED".equals(i.getProcessingStatus()))
                .toList();

        List<Map<String, Object>> generatedStops = new ArrayList<>();

        if (pending.isEmpty()) {
            return Map.of("generatedStops", generatedStops, "aiAvailable", geminiService.isAvailable());
        }

        if (!geminiService.isAvailable()) {
            return Map.of("generatedStops", generatedStops, "aiAvailable", false);
        }

        List<Map<String, String>> inspirationInputs = pending.stream().map(insp -> {
            Map<String, String> m = new HashMap<>();
            m.put("type", insp.getType());
            m.put("content", insp.getContent());
            m.put("metadata", insp.getMetadata());
            return m;
        }).toList();

        String currency = extractCurrency(trip.getBudget());
        String locationContext = buildLocationContext(tripId, trip.getCity());

        try {
            String json = geminiService.processMultipleInspirations(inspirationInputs, trip.getCity(), trip.getDates(), currency, locationContext);
            if (json != null) {
                String cleaned = json.replaceAll("^```json\\s*", "").replaceAll("```\\s*$", "").strip();
                List<Map<String, Object>> items = objectMapper.readValue(cleaned, new TypeReference<>() {});

                for (Map<String, Object> item : items) {
                    int sourceIndex = item.get("sourceIndex") instanceof Number n ? n.intValue() : -1;
                    if (sourceIndex < 1 || sourceIndex > pending.size()) {
                        throw new IllegalArgumentException("AI suggestion has no valid inspiration source");
                    }
                    Long sourceInspirationId = pending.get(sourceIndex - 1).getId();
                    String time = (String) item.getOrDefault("time", "09:00");
                    String category = (String) item.getOrDefault("category", "ACTIVITY");
                    String confidence = (String) item.getOrDefault("confidence", "MEDIUM");
                    Integer duration = item.get("duration") instanceof Number n ? n.intValue() : null;
                    Double costPerPerson = item.get("estimatedCostPerPerson") instanceof Number n2 ? n2.doubleValue() : null;
                    String locationWarning = (String) item.get("locationWarning");
                    String travelOptions = (String) item.get("travelOptions");
                    String suggestedCity = (String) item.get("suggestedCity");
                    int suggestedDay = item.get("suggestedDay") instanceof Number nd ? nd.intValue() : 1;

                    if ("LOW".equals(confidence)) category = "MISC";

                    String note = (String) item.getOrDefault("note", "");
                    note = stripEmojis(note);
                    if ("LOW".equals(confidence)) note = "[Needs review] " + note;

                    String stopName = stripEmojis(truncate((String) item.getOrDefault("name", "Activity"), 80));

                    Double lat = item.get("latitude") instanceof Number nl ? nl.doubleValue() : null;
                    Double lng = item.get("longitude") instanceof Number nlg ? nlg.doubleValue() : null;

                    Map<String, Object> stopInfo = new HashMap<>();
                    stopInfo.put("sourceInspirationId", sourceInspirationId);
                    stopInfo.put("name", stopName);
                    stopInfo.put("category", category);
                    stopInfo.put("time", time);
                    stopInfo.put("duration", duration);
                    stopInfo.put("confidence", confidence);
                    stopInfo.put("note", note);
                    stopInfo.put("dayNumber", suggestedDay);
                    if (costPerPerson != null) stopInfo.put("estimatedCostPerPerson", costPerPerson);
                    stopInfo.put("currency", currency);
                    if (locationWarning != null) stopInfo.put("locationWarning", locationWarning);
                    if (travelOptions != null) stopInfo.put("travelOptions", travelOptions);
                    if (suggestedCity != null) stopInfo.put("suggestedCity", suggestedCity);
                    if (lat != null) stopInfo.put("latitude", lat);
                    if (lng != null) stopInfo.put("longitude", lng);
                    generatedStops.add(stopInfo);
                }
            }
        } catch (AiServiceException e) {
            Map<String, Object> result = new HashMap<>();
            result.put("generatedStops", generatedStops);
            result.put("aiAvailable", geminiService.isAvailable());
            result.put("aiError", e.getMessage());
            return result;
        } catch (Exception e) {
            return Map.of("generatedStops", List.of(), "aiAvailable", geminiService.isAvailable(),
                    "aiError", "Could not read the AI suggestions. Please try again.");
        }

        if (!generatedStops.isEmpty()) {
            for (Inspiration insp : pending) {
                insp.setProcessingStatus("PROCESSING");
                inspirationRepository.save(insp);
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("generatedStops", generatedStops);
        result.put("aiAvailable", geminiService.isAvailable());
        return result;
    }

    @Transactional
    public List<ItineraryStop> addStopsBatch(Long tripId, Long userId, List<Map<String, Object>> stopsData) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        if (stopsData == null || stopsData.isEmpty() || stopsData.size() > 100) {
            throw new IllegalArgumentException("Choose between 1 and 100 reviewed suggestions");
        }
        // Check every relationship before saving, so a cross-trip reference cannot produce partial writes.
        Map<Long, Inspiration> sources = new HashMap<>();
        for (Map<String, Object> item : stopsData) {
            Object sourceValue = item.get("sourceInspirationId");
            if (!(sourceValue instanceof Number sourceNumber)
                    || !Double.isFinite(sourceNumber.doubleValue())
                    || sourceNumber.doubleValue() != sourceNumber.longValue()
                    || sourceNumber.longValue() <= 0) {
                throw new IllegalArgumentException("Each AI suggestion needs its inspiration source");
            }
            Long sourceId = sourceNumber.longValue();
            Inspiration source = inspirationRepository.findById(sourceId)
                    .orElseThrow(() -> new IllegalArgumentException("Inspiration source not found"));
            if (!source.getTrip().getId().equals(tripId)) {
                throw new IllegalArgumentException("Inspiration belongs to another trip");
            }
            if (!Set.of("PENDING", "PROCESSING", "FAILED").contains(source.getProcessingStatus())) {
                throw new IllegalArgumentException("Inspiration already archived; regenerate suggestions");
            }
            sources.put(sourceId, source);
        }
        List<ItineraryStop> created = new ArrayList<>();

        for (Map<String, Object> item : stopsData) {
            String time = (String) item.get("time");
            String category = (String) item.getOrDefault("category", "ACTIVITY");
            Integer duration = item.get("duration") instanceof Number n ? n.intValue() : null;
            Double costPerPerson = item.get("estimatedCostPerPerson") instanceof Number n2 ? n2.doubleValue() : null;
            int dayNumber = item.get("dayNumber") instanceof Number nd ? nd.intValue() : 1;
            String name = (String) item.getOrDefault("name", "Activity");
            String note = (String) item.getOrDefault("note", "");
            Double lat = item.get("latitude") instanceof Number nl ? nl.doubleValue() : null;
            Double lng = item.get("longitude") instanceof Number nlg ? nlg.doubleValue() : null;

            String endTime = null;
            if (time != null && duration != null) {
                try {
                    LocalTime start = LocalTime.parse(time, DateTimeFormatter.ofPattern("HH:mm"));
                    endTime = start.plusMinutes(duration).format(DateTimeFormatter.ofPattern("HH:mm"));
                } catch (Exception ignored) {}
            }

            List<ItineraryStop> existing = itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, dayNumber);
            int nextOrder = existing.isEmpty() ? 0 : existing.get(existing.size() - 1).getOrderIndex() + 1;

            displaceConflictingAiFills(tripId, dayNumber, time, duration);

            ItineraryStop stop = ItineraryStop.builder()
                    .trip(trip).dayNumber(dayNumber).orderIndex(nextOrder)
                    .time(time).name(name)
                    .note(note).source("AI").category(category)
                    .status("PROPOSED").duration(duration).endTime(endTime)
                    .estimatedCostPerPerson(costPerPerson)
                    .latitude(lat).longitude(lng)
                    .createdBy(user).inspiration(sources.get(((Number) item.get("sourceInspirationId")).longValue()))
                    .build();
            created.add(itineraryStopRepository.save(stop));
        }

        // Only archive the sources behind suggestions accepted by the user.
        for (Inspiration source : sources.values()) {
            source.setProcessingStatus("USED");
            inspirationRepository.save(source);
        }
        return created;
    }

    public Map<String, Object> suggestReplacementWithoutSave(Long tripId, String itemName, String itemNote,
            String itemCategory, String itemTime, String hint, String previouslyRejected) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));

        String itemDesc = String.format("%s (%s) at %s — %s", itemName, itemCategory, itemTime != null ? itemTime : "TBD", itemNote != null ? itemNote : "");

        List<ItineraryStop> allStops = itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
        String otherItems = allStops.stream()
                .map(s -> String.format("Day %d %s: %s (%s)", s.getDayNumber(), s.getTime() != null ? s.getTime() : "", s.getName(), s.getCategory()))
                .reduce((a, b) -> a + "\n" + b).orElse("None yet");

        String currency = extractCurrency(trip.getBudget());
        String locationContext = buildLocationContext(tripId, trip.getCity());

        String json = geminiService.suggestReplacement(trip.getCity(), 1, itemDesc,
                hint, otherItems, previouslyRejected != null ? previouslyRejected : "", currency);

        if (json != null) {
            try {
                String cleaned = json.replaceAll("^```json\\s*", "").replaceAll("```\\s*$", "").strip();
                if (cleaned.startsWith("[")) {
                    List<Map<String, Object>> items = objectMapper.readValue(cleaned, new TypeReference<>() {});
                    if (!items.isEmpty()) return items.get(0);
                } else {
                    return objectMapper.readValue(cleaned, new TypeReference<>() {});
                }
            } catch (Exception e) {
                System.err.println("Failed to parse replacement: " + e.getMessage());
            }
        }
        throw new IllegalArgumentException("Could not generate replacement");
    }

    @Transactional
    public List<ItineraryStop> fillDay(Long tripId, int dayNumber, String hint) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));

        List<ItineraryStop> dayStops = itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, dayNumber);

        // Keep previous suggestions until the replacement response has been validated.
        List<ItineraryStop> oldAiFills = dayStops.stream()
                .filter(s -> "AI".equals(s.getSource()) && !"CONFIRMED".equals(s.getStatus())).toList();
        // Keep all human picks and confirmed AI stops — tell Gemini about them
        List<ItineraryStop> keepStops = dayStops.stream()
                .filter(s -> "MANUAL".equals(s.getSource()) || "CONFIRMED".equals(s.getStatus())).toList();

        StringBuilder existingDesc = new StringBuilder();
        if (keepStops.isEmpty()) {
            existingDesc.append("No activities planned yet for this day.");
        } else {
            for (ItineraryStop s : keepStops) {
                existingDesc.append("- ").append(s.getTime() != null ? s.getTime() : "TBD").append(": ")
                        .append(s.getName()).append(" [").append(s.getCategory()).append("]")
                        .append(s.getDuration() != null ? " (" + s.getDuration() + "min)" : "")
                        .append("\n");
            }
        }

        // Gather activities from OTHER days so Gemini avoids duplicates
        List<ItineraryStop> allStops = itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
        StringBuilder otherDaysDesc = new StringBuilder();
        for (ItineraryStop s : allStops) {
            if (s.getDayNumber() != dayNumber && s.getDayNumber() > 0) {
                otherDaysDesc.append("- Day ").append(s.getDayNumber()).append(": ").append(s.getName()).append("\n");
            }
        }

        if (!geminiService.isAvailable()) {
            throw new AiServiceException("AI is not configured. Add the provider API key on the server before filling your day.");
        }

        try {
            String city = getCityForDay(tripId, dayNumber, trip.getCity());
            String locationContext = buildLocationContext(tripId, trip.getCity());
            String currency = extractCurrency(trip.getBudget());

            String json = geminiService.fillDayGaps(city, dayNumber, existingDesc.toString(), hint, currency, locationContext,
                    otherDaysDesc.length() > 0 ? otherDaysDesc.toString() : null);
            if (json != null) {
                String cleaned = json.replaceAll("^```json\\s*", "").replaceAll("```\\s*$", "").strip();
                List<Map<String, Object>> items = objectMapper.readValue(cleaned, new TypeReference<>() {});
                if (!items.isEmpty()) {
                    for (ItineraryStop previous : oldAiFills) {
                        voteRepository.deleteByItemId(previous.getId());
                        itineraryStopRepository.delete(previous);
                    }
                }

                for (int i = 0; i < items.size(); i++) {
                    Map<String, Object> item = items.get(i);
                    Integer duration = item.get("duration") instanceof Number nd ? nd.intValue() : null;
                    Double cost = item.get("estimatedCostPerPerson") instanceof Number nc ? nc.doubleValue() : null;
                    String time = (String) item.getOrDefault("time", "09:00");
                    String endTime = null;
                    if (time != null && duration != null) {
                        LocalTime start = LocalTime.parse(time, DateTimeFormatter.ofPattern("HH:mm"));
                        endTime = start.plusMinutes(duration).format(DateTimeFormatter.ofPattern("HH:mm"));
                    }

                    List<ItineraryStop> current = itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, dayNumber);
                    int nextOrder = current.isEmpty() ? 0 : current.get(current.size() - 1).getOrderIndex() + 1;

                    Double lat = item.get("latitude") instanceof Number nl ? nl.doubleValue() : null;
                    Double lng = item.get("longitude") instanceof Number nlg ? nlg.doubleValue() : null;

                    ItineraryStop stop = ItineraryStop.builder()
                            .trip(trip).dayNumber(dayNumber).orderIndex(nextOrder)
                            .time(time)
                            .name(stripEmojis(truncate((String) item.getOrDefault("name", "Activity"), 80)))
                            .note(stripEmojis((String) item.getOrDefault("note", "")))
                            .source("AI").category((String) item.getOrDefault("category", "ACTIVITY"))
                            .status("PROPOSED").duration(duration).endTime(endTime)
                            .estimatedCostPerPerson(cost)
                            .latitude(lat).longitude(lng)
                            .build();
                    itineraryStopRepository.save(stop);
                }
            }
        } catch (AiServiceException e) {
            throw e;
        } catch (Exception e) {
            throw new AiServiceException("Could not add the AI suggestions. Please try again.");
        }

        return itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, dayNumber);
    }

    private void displaceConflictingAiFills(Long tripId, int dayNumber, String newTime, Integer newDuration) {
        if (newTime == null) return;
        List<ItineraryStop> dayStops = itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, dayNumber);
        LocalTime newStart = LocalTime.parse(newTime, DateTimeFormatter.ofPattern("HH:mm"));
        LocalTime newEnd = newDuration != null ? newStart.plusMinutes(newDuration) : newStart.plusMinutes(60);

        for (ItineraryStop s : dayStops) {
            // Only displace AI-sourced stops that haven't been confirmed
            if (!"AI".equals(s.getSource()) || "CONFIRMED".equals(s.getStatus()) || s.getTime() == null) continue;
            LocalTime sStart = LocalTime.parse(s.getTime(), DateTimeFormatter.ofPattern("HH:mm"));
            LocalTime sEnd = s.getDuration() != null ? sStart.plusMinutes(s.getDuration()) : sStart.plusMinutes(60);
            if (newStart.isBefore(sEnd) && sStart.isBefore(newEnd)) {
                s.setDayNumber(0);
                itineraryStopRepository.save(s);
            }
        }
    }

    @Transactional
    public ItineraryStop replaceItineraryItem(Long tripId, Long stopId, String userHint, String previouslyRejected) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        ItineraryStop old = itineraryStopRepository.findById(stopId)
                .orElseThrow(() -> new IllegalArgumentException("Stop not found"));

        String itemDesc = (old.getTime() != null ? old.getTime() : "TBD") + ": " + old.getName()
                + " [" + old.getCategory() + "]"
                + (old.getDuration() != null ? " (" + old.getDuration() + "min)" : "");

        List<ItineraryStop> dayStops = itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, old.getDayNumber());
        StringBuilder existingDesc = new StringBuilder();
        for (ItineraryStop s : dayStops) {
            if (!s.getId().equals(stopId)) {
                existingDesc.append("- ").append(s.getTime() != null ? s.getTime() : "TBD").append(": ")
                        .append(s.getName()).append(" [").append(s.getCategory()).append("]\n");
            }
        }

        String city = getCityForDay(tripId, old.getDayNumber(), trip.getCity());
        String currency = extractCurrency(trip.getBudget());

        String json = geminiService.suggestReplacement(city, old.getDayNumber(), itemDesc, userHint,
                existingDesc.toString(), previouslyRejected, currency);
        if (json == null) throw new IllegalStateException("AI unavailable");

        try {
            String cleaned = json.replaceAll("^```json\\s*", "").replaceAll("```\\s*$", "").strip();
            Map<String, Object> item = objectMapper.readValue(cleaned, new TypeReference<>() {});
            old.setName(stripEmojis(truncate((String) item.getOrDefault("name", "Activity"), 80)));
            old.setNote(stripEmojis((String) item.getOrDefault("note", "")));
            old.setCategory((String) item.getOrDefault("category", old.getCategory()));
            old.setTime((String) item.getOrDefault("time", old.getTime()));
            old.setStatus("PROPOSED");
            Integer duration = item.get("duration") instanceof Number nd ? nd.intValue() : null;
            if (duration != null) old.setDuration(duration);
            Double cost = item.get("estimatedCostPerPerson") instanceof Number nc ? nc.doubleValue() : null;
            if (cost != null) old.setEstimatedCostPerPerson(cost);
            Double lat = item.get("latitude") instanceof Number nl ? nl.doubleValue() : null;
            Double lng = item.get("longitude") instanceof Number nlg ? nlg.doubleValue() : null;
            if (lat != null) old.setLatitude(lat);
            if (lng != null) old.setLongitude(lng);
            if (old.getTime() != null && old.getDuration() != null) {
                LocalTime start = LocalTime.parse(old.getTime(), DateTimeFormatter.ofPattern("HH:mm"));
                old.setEndTime(start.plusMinutes(old.getDuration()).format(DateTimeFormatter.ofPattern("HH:mm")));
            }
            return itineraryStopRepository.save(old);
        } catch (Exception e) {
            throw new IllegalStateException("Failed to parse AI replacement: " + e.getMessage());
        }
    }

    private void markInspirationsUsed(List<Inspiration> inspirations) {
        for (Inspiration insp : inspirations) {
            if ("COMPLETE".equals(insp.getProcessingStatus())) {
                insp.setProcessingStatus("USED");
                inspirationRepository.save(insp);
            }
        }
    }

    private String truncate(String s, int max) {
        return s != null && s.length() > max ? s.substring(0, max) : s;
    }

    private String getCityForDay(Long tripId, int dayNumber, String fallbackCity) {
        List<TripLeg> legs = tripLegRepository.findByTripIdOrderByOrderIndexAsc(tripId);
        if (legs.isEmpty()) return fallbackCity;
        for (TripLeg leg : legs) {
            if (dayNumber >= leg.getStartDay() && dayNumber <= leg.getEndDay()) {
                return leg.getCity();
            }
        }
        return fallbackCity;
    }

    private String buildLocationContext(Long tripId, String fallbackCity) {
        List<TripLeg> legs = tripLegRepository.findByTripIdOrderByOrderIndexAsc(tripId);
        if (legs.isEmpty()) return "The trip is based in " + fallbackCity + ".";
        StringBuilder sb = new StringBuilder("This is a multi-city trip:\n");
        for (TripLeg leg : legs) {
            sb.append("- Days ").append(leg.getStartDay()).append("-").append(leg.getEndDay())
              .append(": ").append(leg.getCity()).append("\n");
        }
        return sb.toString();
    }

    private String extractCurrency(String budget) {
        if (budget == null) return "USD";
        budget = budget.trim();
        if (budget.startsWith("NZ$")) return "NZD";
        if (budget.startsWith("A$")) return "AUD";
        if (budget.startsWith("C$")) return "CAD";
        if (budget.startsWith("S$")) return "SGD";
        if (budget.startsWith("Rp")) return "IDR";
        if (budget.startsWith("$")) return "USD";
        if (budget.startsWith("€")) return "EUR";
        if (budget.startsWith("£")) return "GBP";
        if (budget.startsWith("¥")) return "JPY";
        if (budget.startsWith("฿")) return "THB";
        return "USD";
    }

    private String stripEmojis(String text) {
        if (text == null) return null;
        return text.replaceAll("[^\\p{L}\\p{N}\\p{P}\\p{Z}\\p{S}&&[^\\p{So}]]", "")
                   .replaceAll("\\s{2,}", " ").trim();
    }

    public ItineraryStop updateStop(Long stopId, String time, String name, String note, String category, Integer dayNumber, Integer duration, Double estimatedCostPerPerson, boolean clearEstimatedCostPerPerson) {
        ItineraryStop stop = itineraryStopRepository.findById(stopId)
                .orElseThrow(() -> new IllegalArgumentException("Stop not found"));
        if (time != null) stop.setTime(time);
        if (name != null) stop.setName(name);
        if (note != null) stop.setNote(note);
        if (category != null) stop.setCategory(category);
        if (dayNumber != null) stop.setDayNumber(dayNumber);
        if (duration != null) stop.setDuration(duration);
        if (clearEstimatedCostPerPerson || estimatedCostPerPerson != null) stop.setEstimatedCostPerPerson(estimatedCostPerPerson);

        String effectiveTime = time != null ? time : stop.getTime();
        Integer effectiveDuration = duration != null ? duration : stop.getDuration();
        if (effectiveTime != null && effectiveDuration != null) {
            try {
                LocalTime start = LocalTime.parse(effectiveTime, DateTimeFormatter.ofPattern("HH:mm"));
                LocalTime end = start.plusMinutes(effectiveDuration);
                stop.setEndTime(end.format(DateTimeFormatter.ofPattern("HH:mm")));
            } catch (Exception ignored) {
            }
        }

        return itineraryStopRepository.save(stop);
    }

    @Transactional
    public void deleteTrip(Long tripId, Long userId) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));

        TripMember member = tripMemberRepository.findByTripIdAndUserId(tripId, userId)
                .orElseThrow(() -> new IllegalStateException("Not a member of this trip"));
        if (!"OWNER".equals(member.getRole())) {
            throw new IllegalStateException("Only the trip owner can delete a trip");
        }

        chatMessageRepository.deleteByTripId(tripId);
        invitationRepository.deleteAll(invitationRepository.findByTripId(tripId));
        budgetItemRepository.deleteAll(budgetItemRepository.findByTripId(tripId));
        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        expenses.forEach(e -> expenseShareRepository.deleteByExpenseId(e.getId()));
        expenseRepository.deleteAll(expenses);
        List<ItineraryStop> stops = itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
        stops.forEach(s -> voteRepository.deleteByItemId(s.getId()));
        itineraryStopRepository.deleteByTripId(tripId);
        inspirationRepository.deleteAll(inspirationRepository.findByTripIdOrderByCreatedAtDesc(tripId));
        tripLegRepository.deleteByTripId(tripId);
        tripMemberRepository.deleteAll(tripMemberRepository.findByTripId(tripId));
        tripRepository.delete(trip);
    }

    public Invitation inviteFriend(Long tripId, Long invitedById, String email, String role) {
        // Invitees need not have a TripDump account yet; they must have a valid email.
        String address = LoginCodeService.normalize(email);
        String memberRole = role == null ? "EDITOR" : role.trim().toUpperCase(java.util.Locale.ROOT);
        if (!"EDITOR".equals(memberRole) && !"VIEWER".equals(memberRole)) {
            throw new IllegalArgumentException("Choose Editor or Viewer access.");
        }
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        var membership = tripMemberRepository.findByTripIdAndUserId(tripId, invitedById)
                .orElseThrow(() -> new IllegalStateException("You are not a member of this trip"));
        if (!"OWNER".equals(membership.getRole())) {
            throw new IllegalStateException("Only the trip owner can invite members");
        }
        if (tripMemberRepository.findByTripId(tripId).stream()
                .anyMatch(m -> address.equalsIgnoreCase(m.getUser().getEmail()))) {
            throw new IllegalArgumentException("This person is already a member of the trip.");
        }
        if (invitationRepository.findByTripId(tripId).stream()
                .anyMatch(inv -> "PENDING".equals(inv.getStatus()) && address.equalsIgnoreCase(inv.getEmail()))) {
            throw new IllegalArgumentException("A pending invitation already exists for this address.");
        }
        User inviter = userRepository.findById(invitedById)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        Invitation inv = Invitation.builder()
                .trip(trip).email(address).role(memberRole).invitedBy(inviter)
                .build();
        return invitationRepository.save(inv);
    }

}
