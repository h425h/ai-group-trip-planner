package com.example.demo.service;

import com.example.demo.dto.CreateTripRequest;
import com.example.demo.dto.TripDetailResponse;
import com.example.demo.model.*;
import com.example.demo.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
@RequiredArgsConstructor
public class TripService {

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

    public List<Trip> getTripsForUser(Long userId) {
        return tripRepository.findTripsByUserId(userId);
    }

    @Transactional
    public Trip createTrip(CreateTripRequest request, Long userId) {
        String raw = request.getDestination() != null ? request.getDestination() : "New trip";
        String city = raw.contains(",") ? raw.split(",")[0].trim() : raw.trim();

        Trip trip = Trip.builder()
                .city(city)
                .title(city + ", your way.")
                .dates(request.getDates() != null ? request.getDates() : "Dates TBD")
                .budget(request.getBudget() != null ? request.getBudget() : "Budget TBD")
                .groupSize(request.getPeople() > 0 ? request.getPeople() : 1)
                .status("New")
                .imageUrl("https://images.unsplash.com/photo-1503220317375-aaad61436b1b?auto=format&fit=crop&w=1400&q=80")
                .build();
        trip = tripRepository.save(trip);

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

    public TripDetailResponse getTripDetail(Long tripId) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));

        List<TripMember> members = tripMemberRepository.findByTripId(tripId);
        // In a real app, check if current user is in members.
        
        List<Inspiration> inspirations = inspirationRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        List<ItineraryStop> itinerary = itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
        List<BudgetItem> budgetItems = budgetItemRepository.findByTripId(tripId);
        List<Invitation> invitations = invitationRepository.findByTripId(tripId);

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
    public Trip editTrip(Long tripId, String city, String title, String dates, String budget, String status) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        if (city != null && !city.isBlank()) trip.setCity(city);
        if (title != null && !title.isBlank()) trip.setTitle(title);
        if (dates != null) trip.setDates(dates);
        if (budget != null) trip.setBudget(budget);
        if (status != null) trip.setStatus(status);
        return tripRepository.save(trip);
    }

    @Transactional
    public ItineraryStop proposeActivity(Long tripId, Long userId, int dayNumber, String time, String name, String note, String category) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        List<ItineraryStop> existing = itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, dayNumber);
        int nextOrder = existing.isEmpty() ? 0 : existing.get(existing.size() - 1).getOrderIndex() + 1;

        ItineraryStop stop = ItineraryStop.builder()
                .trip(trip).dayNumber(dayNumber).orderIndex(nextOrder)
                .time(time).name(name).note(note)
                .category(category != null ? category : "ACTIVITY")
                .source("MANUAL").status("PROPOSED")
                .createdBy(user)
                .build();
        return itineraryStopRepository.save(stop);
    }

    @Transactional
    public ItineraryStop setItemStatus(Long stopId, String status) {
        ItineraryStop stop = itineraryStopRepository.findById(stopId)
                .orElseThrow(() -> new IllegalArgumentException("Item not found"));
        stop.setStatus(status);
        return itineraryStopRepository.save(stop);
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

        itineraryStopRepository.deleteByTripId(tripId);

        List<Inspiration> inspirations = inspirationRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        String theme = inspirations.stream()
                .filter(i -> i.getType().equals("TEXT"))
                .map(Inspiration::getContent)
                .findFirst()
                .orElse("Exploring " + trip.getCity());

        String[][][] planVariations = {
            {
                {"09:30", "Local Pastry Crawl", "Inspired by group search for 'authentic bites'"},
                {"12:00", "Hidden Garden Exploration", "Quiet spot matched for group's 'low-key' preference"},
                {"15:30", "Modern Art Museum", "Based on shared PDF of cultural highlights"},
                {"19:00", "Rooftop Sunset Dinner", "View requested in voice note transcription"}
            },
            {
                {"10:15", "Riverfront Biking", "Active morning based on video inspiration"},
                {"13:30", "Street Food Market", "Budget-friendly lunch option"},
                {"16:00", "Old Town Photo Walk", "Cinematic locations extracted from multimodal inputs"},
                {"20:45", "Jazz & Cocktails", "Late-night vibe matched from group chat data"}
            }
        };

        for (int d = 0; d < 3; d++) { // Generate 3 days
            String[][] dailyPlan = planVariations[d % planVariations.length];
            for (int i = 0; i < dailyPlan.length; i++) {
                String[] categories = {"FOOD", "ACTIVITY", "ACTIVITY", "FOOD"};
                ItineraryStop stop = ItineraryStop.builder()
                        .trip(trip)
                        .dayNumber(d + 1)
                        .orderIndex(i)
                        .time(dailyPlan[i][0])
                        .name(dailyPlan[i][1])
                        .note(dailyPlan[i][2])
                        .source("AI")
                        .aiReason(dailyPlan[i][2])
                        .category(categories[i % categories.length])
                        .status("PROPOSED")
                        .build();
                itineraryStopRepository.save(stop);
            }
        }

        return itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
    }

    public ItineraryStop updateStop(Long stopId, String time, String name, String note) {
        ItineraryStop stop = itineraryStopRepository.findById(stopId)
                .orElseThrow(() -> new IllegalArgumentException("Stop not found"));
        if (time != null) stop.setTime(time);
        if (name != null) stop.setName(name);
        if (note != null) stop.setNote(note);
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

        invitationRepository.deleteAll(invitationRepository.findByTripId(tripId));
        budgetItemRepository.deleteAll(budgetItemRepository.findByTripId(tripId));
        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        expenses.forEach(e -> expenseShareRepository.deleteByExpenseId(e.getId()));
        expenseRepository.deleteAll(expenses);
        List<ItineraryStop> stops = itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
        stops.forEach(s -> voteRepository.deleteByItemId(s.getId()));
        itineraryStopRepository.deleteByTripId(tripId);
        inspirationRepository.deleteAll(inspirationRepository.findByTripIdOrderByCreatedAtDesc(tripId));
        tripMemberRepository.deleteAll(tripMemberRepository.findByTripId(tripId));
        tripRepository.delete(trip);
    }

    public Invitation inviteFriend(Long tripId, Long invitedById, String email) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        User inviter = userRepository.findById(invitedById)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        Invitation inv = Invitation.builder()
                .trip(trip)
                .email(email)
                .invitedBy(inviter)
                .build();
        return invitationRepository.save(inv);
    }
}
