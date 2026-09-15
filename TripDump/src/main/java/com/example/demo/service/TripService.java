package com.example.demo.service;

import com.example.demo.dto.CreateTripRequest;
import com.example.demo.dto.TripDetailResponse;
import com.example.demo.model.*;
import com.example.demo.repository.*;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class TripService {

    private static final String[] TRIP_IMAGES = {
            "https://images.unsplash.com/photo-1503220317375-aaad61436b1b?auto=format&fit=crop&w=1400&q=80",
            "https://images.unsplash.com/photo-1476514525535-07fb3b4ae5f1?auto=format&fit=crop&w=1400&q=80",
            "https://images.unsplash.com/photo-1530789253388-582c481c54b0?auto=format&fit=crop&w=1400&q=80",
            "https://images.unsplash.com/photo-1488646953014-85cb44e25828?auto=format&fit=crop&w=1400&q=80",
            "https://images.unsplash.com/photo-1507525428034-b723cf961d3e?auto=format&fit=crop&w=1400&q=80",
            "https://images.unsplash.com/photo-1469854523086-cc02fe5d8800?auto=format&fit=crop&w=1400&q=80",
            "https://images.unsplash.com/photo-1433086966358-54859d0ed716?auto=format&fit=crop&w=1400&q=80",
            "https://images.unsplash.com/photo-1501785888041-af3ef285b470?auto=format&fit=crop&w=1400&q=80"
    };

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
    private final com.example.demo.repository.ChatMessageRepository chatMessageRepository;
    private final com.example.demo.repository.TripLegRepository tripLegRepository;
    private final GeminiService geminiService;
    private final ObjectMapper objectMapper;

    public List<Trip> getTripsForUser(Long userId) {
        return tripRepository.findTripsByUserId(userId);
    }

    @Transactional
    public Trip createTrip(CreateTripRequest request, Long userId) {
        String raw = request.getDestination() != null ? request.getDestination() : "New trip";
        String city = raw.contains(",") ? raw.split(",")[0].trim() : raw.trim();

        Trip trip = Trip.builder()
                .city(city)
                .country(request.getCountry())
                .title(city + ", your way.")
                .dates(request.getDates() != null ? request.getDates() : "Dates TBD")
                .rawStartDate(request.getStartDate())
                .rawEndDate(request.getEndDate())
                .budget(request.getBudget() != null ? request.getBudget() : "Budget TBD")
                .groupSize(request.getPeople() > 0 ? request.getPeople() : 1)
                .status("New")
                .imageUrl(TRIP_IMAGES[Math.abs(raw.hashCode()) % TRIP_IMAGES.length])
                .build();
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
        
        List<Inspiration> inspirations = inspirationRepository.findByTripIdOrderByCreatedAtDesc(tripId);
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

        return TripDetailResponse.builder()
                .trip(trip)
                .inspirationCount(inspirations.size())
                .memberCount(members.size())
                .members(memberInfos)
                .inspirations(inspirations)
                .itinerary(itinerary)
                .budgetItems(budgetItems)
                .invitations(invitations)
                .legs(legs)
                .build();
    }

    @Transactional
    public BudgetItem addBudgetItem(Long tripId, Long userId, String category, String amount) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        
        boolean isMember = tripMemberRepository.findByTripId(tripId).stream()
                .anyMatch(m -> m.getUser().getId().equals(userId));
        if (!isMember) throw new IllegalStateException("Not a member of this trip");

        BudgetItem item = BudgetItem.builder()
                .trip(trip)
                .category(category)
                .amount(new java.math.BigDecimal(amount))
                .build();
        return budgetItemRepository.save(item);
    }

    @Transactional
    public void deleteBudgetItem(Long itemId, Long userId) {
        BudgetItem item = budgetItemRepository.findById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Item not found"));
        
        boolean isMember = tripMemberRepository.findByTripId(item.getTrip().getId()).stream()
                .anyMatch(m -> m.getUser().getId().equals(userId));
        if (!isMember) throw new IllegalStateException("Not a member of this trip");

        budgetItemRepository.delete(item);
    }

    @Transactional
    public Trip toggleOwedCleared(Long tripId) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        trip.setOwedCleared(!trip.isOwedCleared());
        return tripRepository.save(trip);
    }

    @Transactional
    public Trip editTrip(Long tripId, String city, String title, String dates, String budget, String status, String imageUrl, String startDate, String endDate, String country, List<com.example.demo.dto.CreateTripRequest.LegInput> legs) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        if (city != null && !city.isBlank()) trip.setCity(city);
        if (title != null && !title.isBlank()) trip.setTitle(title);
        if (dates != null) trip.setDates(dates);
        if (budget != null) trip.setBudget(budget);
        if (status != null) trip.setStatus(status);
        if (imageUrl != null && !imageUrl.isBlank()) trip.setImageUrl(imageUrl);
        if (startDate != null) trip.setRawStartDate(startDate);
        if (endDate != null) trip.setRawEndDate(endDate);
        if (country != null) trip.setCountry(country);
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
                java.time.LocalDate start = java.time.LocalDate.parse(trip.getRawStartDate());
                java.time.LocalDate end = java.time.LocalDate.parse(trip.getRawEndDate());
                long days = java.time.temporal.ChronoUnit.DAYS.between(start, end) + 1;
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
        inspirationRepository.delete(insp);
    }

    @Transactional
    public ItineraryStop proposeActivity(Long tripId, Long userId, int dayNumber, String time, String name, String note, String category, Integer duration, Double estimatedCostPerPerson) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        List<ItineraryStop> existing = itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, dayNumber);
        int nextOrder = existing.isEmpty() ? 0 : existing.get(existing.size() - 1).getOrderIndex() + 1;

        String endTime = null;
        if (time != null && duration != null) {
            java.time.LocalTime start = java.time.LocalTime.parse(time, java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
            endTime = start.plusMinutes(duration).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
        }

        ItineraryStop stop = ItineraryStop.builder()
                .trip(trip).dayNumber(dayNumber).orderIndex(nextOrder)
                .time(time).name(name).note(note)
                .category(category != null ? category : "ACTIVITY")
                .source("MANUAL").status("PROPOSED")
                .duration(duration).endTime(endTime)
                .estimatedCostPerPerson(estimatedCostPerPerson)
                .createdBy(user)
                .build();
        return itineraryStopRepository.save(stop);
    }

    @Transactional
    public ItineraryStop setItemStatus(Long stopId, String status) {
        ItineraryStop stop = itineraryStopRepository.findById(stopId)
                .orElseThrow(() -> new IllegalArgumentException("Item not found"));

        if ("CONFIRMED".equals(status) && stop.getTime() != null && stop.getDayNumber() > 0) {
            String conflict = findTimeConflict(stop);
            if (conflict != null) {
                throw new IllegalArgumentException(conflict);
            }
        }

        stop.setStatus(status);
        return itineraryStopRepository.save(stop);
    }

    private String findTimeConflict(ItineraryStop stop) {
        List<ItineraryStop> dayStops = itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(
                stop.getTrip().getId(), stop.getDayNumber());

        LocalTime newStart;
        try {
            newStart = LocalTime.parse(stop.getTime(), DateTimeFormatter.ofPattern("HH:mm"));
        } catch (Exception e) {
            return null;
        }
        int newDuration = stop.getDuration() != null ? stop.getDuration() : 60;
        LocalTime newEnd = newStart.plusMinutes(newDuration);

        for (ItineraryStop existing : dayStops) {
            if (existing.getId().equals(stop.getId())) continue;
            if (!"CONFIRMED".equals(existing.getStatus())) continue;
            if (existing.getTime() == null) continue;

            LocalTime existStart;
            try {
                existStart = LocalTime.parse(existing.getTime(), DateTimeFormatter.ofPattern("HH:mm"));
            } catch (Exception e) {
                continue;
            }
            int existDuration = existing.getDuration() != null ? existing.getDuration() : 60;
            LocalTime existEnd = existStart.plusMinutes(existDuration);

            if (newStart.isBefore(existEnd) && existStart.isBefore(newEnd)) {
                return "Time conflict with \"" + existing.getName() + "\" (" + existing.getTime()
                        + " - " + existEnd.format(DateTimeFormatter.ofPattern("HH:mm")) + ")";
            }
        }
        return null;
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

        java.util.List<Map<String, Object>> generatedStops = new java.util.ArrayList<>();

        if (geminiService.isAvailable()) {
            try {
                String currency = extractCurrency(trip.getBudget());
                String locationContext = buildLocationContext(tripId, trip.getCity());
                String json = geminiService.processInspiration(type, content, metadata, trip.getCity(), trip.getDates(), currency, locationContext);
                if (json != null) {
                    String cleaned = json.replaceAll("^```json\\s*", "").replaceAll("```\\s*$", "").strip();
                    List<Map<String, Object>> items = objectMapper.readValue(cleaned, new tools.jackson.core.type.TypeReference<>() {});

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

                        ItineraryStop stop = ItineraryStop.builder()
                                .trip(trip).dayNumber(suggestedDay).orderIndex(nextOrder)
                                .time(time).name(stopName)
                                .note(note).source("AI").category(category)
                                .status("PROPOSED").duration(duration).endTime(endTime)
                                .estimatedCostPerPerson(costPerPerson)
                                .createdBy(user).inspiration(insp)
                                .build();
                        ItineraryStop saved = itineraryStopRepository.save(stop);

                        Map<String, Object> stopInfo = new java.util.HashMap<>();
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
            } catch (Exception e) {
                System.err.println("Smart inspiration processing failed: " + e.getMessage());
                insp.setProcessingStatus("FAILED");
                inspirationRepository.save(insp);
            }
        } else {
            insp.setProcessingStatus("COMPLETE");
            inspirationRepository.save(insp);
        }

        Map<String, Object> result = new java.util.HashMap<>();
        result.put("inspiration", insp);
        result.put("generatedStops", generatedStops);
        result.put("aiAvailable", geminiService.isAvailable());
        return result;
    }

    public Inspiration addInspiration(Long tripId, Long userId, String type, String content, String metadata) {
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
                .build();
        return inspirationRepository.save(insp);
    }

    public List<ItineraryStop> getItinerary(Long tripId, int day) {
        return itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, day);
    }

    @Transactional
    public List<ItineraryStop> generateItinerary(Long tripId) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));

        List<ItineraryStop> existingStops = itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);

        // Separate AI-generated stops on real days from everything else
        List<ItineraryStop> aiStopsOnDays = existingStops.stream()
                .filter(s -> "AI".equals(s.getSource()) && s.getDayNumber() > 0)
                .toList();
        List<ItineraryStop> otherStops = existingStops.stream()
                .filter(s -> !("AI".equals(s.getSource()) && s.getDayNumber() > 0))
                .toList();

        // If there are already AI-processed stops on days, keep them and use Gemini to fill gaps
        if (!aiStopsOnDays.isEmpty()) {
            // Move only non-AI (manual) day-assigned stops to backlog
            for (ItineraryStop s : otherStops) {
                if (s.getDayNumber() > 0) {
                    s.setDayNumber(0);
                    itineraryStopRepository.save(s);
                }
            }

            if (geminiService.isAvailable()) {
                try {
                    StringBuilder existingContext = new StringBuilder("These activities are already planned:\n");
                    for (ItineraryStop s : aiStopsOnDays) {
                        existingContext.append("- Day ").append(s.getDayNumber()).append(" ")
                                .append(s.getTime() != null ? s.getTime() : "").append(": ")
                                .append(s.getName())
                                .append(" [").append(s.getCategory()).append("]")
                                .append(s.getDuration() != null ? " (" + s.getDuration() + "min)" : "")
                                .append("\n");
                    }
                    String locationContext = buildLocationContext(tripId, trip.getCity());
                    String currency = extractCurrency(trip.getBudget());

                    List<Inspiration> inspirations = inspirationRepository.findByTripIdOrderByCreatedAtDesc(tripId);
                    List<String> inspirationTexts = inspirations.stream().map(Inspiration::getContent).toList();

                    String json = geminiService.generateItineraryAroundExisting(
                            trip.getCity(), trip.getDates(), trip.getBudget(),
                            trip.getGroupSize(), inspirationTexts,
                            existingContext.toString(), locationContext, currency);
                    if (json != null) {
                        String cleaned = json.replaceAll("^```json\\s*", "").replaceAll("```\\s*$", "").strip();
                        List<Map<String, Object>> items = objectMapper.readValue(cleaned, new TypeReference<>() {});
                        User creator = inspirations.isEmpty() ? null : inspirations.get(0).getAddedBy();
                        for (int i = 0; i < items.size(); i++) {
                            Map<String, Object> item = items.get(i);
                            int day = item.get("dayNumber") instanceof Number n ? n.intValue() : 1;
                            Integer duration = item.get("duration") instanceof Number nd ? nd.intValue() : null;
                            Double cost = item.get("estimatedCostPerPerson") instanceof Number nc ? nc.doubleValue() : null;
                            String time = (String) item.getOrDefault("time", "09:00");
                            String endTime = null;
                            if (time != null && duration != null) {
                                LocalTime start = LocalTime.parse(time, DateTimeFormatter.ofPattern("HH:mm"));
                                endTime = start.plusMinutes(duration).format(DateTimeFormatter.ofPattern("HH:mm"));
                            }
                            List<ItineraryStop> dayStops = itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, day);
                            int nextOrder = dayStops.isEmpty() ? 0 : dayStops.get(dayStops.size() - 1).getOrderIndex() + 1;

                            ItineraryStop stop = ItineraryStop.builder()
                                    .trip(trip).dayNumber(day).orderIndex(nextOrder)
                                    .time(time)
                                    .name(stripEmojis(truncate((String) item.getOrDefault("name", "Activity"), 80)))
                                    .note(stripEmojis((String) item.getOrDefault("note", "")))
                                    .source("AI").category((String) item.getOrDefault("category", "ACTIVITY"))
                                    .status("PROPOSED").duration(duration).endTime(endTime)
                                    .estimatedCostPerPerson(cost)
                                    .createdBy(creator)
                                    .build();
                            itineraryStopRepository.save(stop);
                        }
                    }
                } catch (Exception e) {
                    System.err.println("Gemini gap-fill failed: " + e.getMessage());
                }
            }
            return itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
        }

        // No existing AI stops — move everything to backlog and generate fresh
        for (ItineraryStop s : existingStops) {
            if (s.getDayNumber() > 0) {
                s.setDayNumber(0);
                itineraryStopRepository.save(s);
            }
        }

        List<Inspiration> inspirations = inspirationRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        List<String> inspirationTexts = inspirations.stream().map(Inspiration::getContent).toList();

        if (geminiService.isAvailable()) {
            try {
                String locationContext = buildLocationContext(tripId, trip.getCity());
                String currency = extractCurrency(trip.getBudget());
                String json = geminiService.generateItinerary(
                        trip.getCity(), trip.getDates(), trip.getBudget(),
                        trip.getGroupSize(), inspirationTexts, locationContext, currency);
                if (json != null) {
                    String cleaned = json.replaceAll("^```json\\s*", "").replaceAll("```\\s*$", "").strip();
                    List<Map<String, Object>> items = objectMapper.readValue(
                            cleaned, new TypeReference<>() {});
                    User creator = inspirations.isEmpty() ? null : inspirations.get(0).getAddedBy();
                    for (int i = 0; i < items.size(); i++) {
                        Map<String, Object> item = items.get(i);
                        int day = item.get("dayNumber") instanceof Number n ? n.intValue() : 1;
                        Integer duration = item.get("duration") instanceof Number nd ? nd.intValue() : null;
                        Double cost = item.get("estimatedCostPerPerson") instanceof Number nc ? nc.doubleValue() : null;
                        String time = (String) item.getOrDefault("time", "09:00");
                        String endTime = null;
                        if (time != null && duration != null) {
                            LocalTime start = LocalTime.parse(time, DateTimeFormatter.ofPattern("HH:mm"));
                            endTime = start.plusMinutes(duration).format(DateTimeFormatter.ofPattern("HH:mm"));
                        }

                        ItineraryStop stop = ItineraryStop.builder()
                                .trip(trip).dayNumber(day).orderIndex(i)
                                .time(time)
                                .name(stripEmojis(truncate((String) item.getOrDefault("name", "Activity"), 80)))
                                .note(stripEmojis((String) item.getOrDefault("note", "")))
                                .source("AI").category((String) item.getOrDefault("category", "ACTIVITY"))
                                .status("PROPOSED").duration(duration).endTime(endTime)
                                .estimatedCostPerPerson(cost)
                                .createdBy(creator)
                                .build();
                        itineraryStopRepository.save(stop);
                    }
                    return itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
                }
            } catch (Exception e) {
                System.err.println("Gemini itinerary parsing failed, falling back to basic: " + e.getMessage());
            }
        }

        if (inspirations.isEmpty()) {
            return List.of();
        }

        String[] defaultTimes = {"09:00", "10:30", "12:00", "14:00", "15:30", "17:00", "19:00", "20:30"};
        int itemsPerDay = Math.min(Math.max(inspirations.size(), 1), 4);
        int dayNum = 1;
        int orderInDay = 0;

        for (int i = 0; i < inspirations.size(); i++) {
            Inspiration insp = inspirations.get(i);
            String time = defaultTimes[orderInDay % defaultTimes.length];
            String displayName = insp.getContent();
            if ("IMAGE".equals(insp.getType()) || "VOICE".equals(insp.getType()) || "VIDEO".equals(insp.getType()) || "PDF".equals(insp.getType())) {
                displayName = insp.getMetadata() != null && !insp.getMetadata().isBlank()
                        && !"uploaded image".equals(insp.getMetadata()) && !"voice note".equals(insp.getMetadata())
                        && !"video upload".equals(insp.getMetadata()) && !"document upload".equals(insp.getMetadata())
                        ? insp.getMetadata()
                        : insp.getType().charAt(0) + insp.getType().substring(1).toLowerCase() + " inspiration";
            }
            String category = guessCategory(displayName);

            ItineraryStop stop = ItineraryStop.builder()
                    .trip(trip)
                    .dayNumber(dayNum)
                    .orderIndex(orderInDay)
                    .time(time)
                    .name(truncate(displayName, 80))
                    .note("From " + insp.getType().toLowerCase() + " inspiration")
                    .source("MANUAL")
                    .category(category)
                    .status("PROPOSED")
                    .createdBy(insp.getAddedBy())
                    .build();
            itineraryStopRepository.save(stop);

            orderInDay++;
            if (orderInDay >= itemsPerDay) {
                orderInDay = 0;
                dayNum++;
            }
        }

        return itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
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
        if (budget.startsWith("A$")) return "AUD";
        if (budget.startsWith("$")) return "USD";
        if (budget.startsWith("€")) return "EUR";
        if (budget.startsWith("£")) return "GBP";
        if (budget.startsWith("¥")) return "JPY";
        return "USD";
    }

    private String stripEmojis(String text) {
        if (text == null) return null;
        return text.replaceAll("[^\\p{L}\\p{N}\\p{P}\\p{Z}\\p{S}&&[^\\p{So}]]", "")
                   .replaceAll("\\s{2,}", " ").trim();
    }

    private String guessCategory(String content) {
        if (content == null) return "ACTIVITY";
        String lower = content.toLowerCase();
        if (lower.contains("food") || lower.contains("eat") || lower.contains("restaurant")
                || lower.contains("cafe") || lower.contains("dinner") || lower.contains("lunch")
                || lower.contains("breakfast") || lower.contains("brunch")) return "FOOD";
        if (lower.contains("hotel") || lower.contains("stay") || lower.contains("hostel")
                || lower.contains("airbnb") || lower.contains("accommodation")) return "STAY";
        if (lower.contains("flight") || lower.contains("train") || lower.contains("bus")
                || lower.contains("taxi") || lower.contains("transport") || lower.contains("drive")) return "TRANSPORT";
        return "ACTIVITY";
    }

    public ItineraryStop updateStop(Long stopId, String time, String name, String note, String category, Integer dayNumber, Integer duration, Double estimatedCostPerPerson) {
        ItineraryStop stop = itineraryStopRepository.findById(stopId)
                .orElseThrow(() -> new IllegalArgumentException("Stop not found"));
        if (time != null) stop.setTime(time);
        if (name != null) stop.setName(name);
        if (note != null) stop.setNote(note);
        if (category != null) stop.setCategory(category);
        if (dayNumber != null) stop.setDayNumber(dayNumber);
        if (duration != null) stop.setDuration(duration);
        if (estimatedCostPerPerson != null) stop.setEstimatedCostPerPerson(estimatedCostPerPerson);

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
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        User inviter = userRepository.findById(invitedById)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        Invitation inv = Invitation.builder()
                .trip(trip)
                .email(email)
                .role(role != null ? role : "EDITOR")
                .invitedBy(inviter)
                .build();
        return invitationRepository.save(inv);
    }
}
