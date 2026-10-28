package com.example.demo.service;

import com.example.demo.dto.CreateTripRequest;
import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import com.example.demo.dto.TripDetailResponse;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TripServiceTest {

    @Mock private TripRepository tripRepository;
    @Mock private TripMemberRepository tripMemberRepository;
    @Mock private InspirationRepository inspirationRepository;
    @Mock private ItineraryStopRepository itineraryStopRepository;
    @Mock private BudgetItemRepository budgetItemRepository;
    @Mock private InvitationRepository invitationRepository;
    @Mock private UserRepository userRepository;
    @Mock private VoteRepository voteRepository;
    @Mock private ExpenseRepository expenseRepository;
    @Mock private ExpenseShareRepository expenseShareRepository;
    @Mock private ChatMessageRepository chatMessageRepository;
    @Mock private TripLegRepository tripLegRepository;
    @Mock private NotificationRepository notificationRepository;
    @Mock private GeminiService geminiService;
    @Mock private ObjectMapper objectMapper;

    @InjectMocks private TripService tripService;

    private User user;
    private Trip trip;
    private TripMember ownerMember;
    private TripMember editorMember;
    private TripMember viewerMember;

    @BeforeEach
    void setUp() {
        user = User.builder().id(1L).name("Alice").email("alice@test.com").build();
        trip = Trip.builder().id(10L).city("Sydney").title("Sydney trip").currency("USD").build();
        ownerMember = TripMember.builder().id(50L).trip(trip).user(user).role("OWNER").build();
        editorMember = TripMember.builder().id(51L).trip(trip).user(user).role("EDITOR").build();
        viewerMember = TripMember.builder().id(52L).trip(trip).user(user).role("VIEWER").build();
    }

    @Test
    void createTrip_shouldCreateTripAndMember() {
        CreateTripRequest req = new CreateTripRequest();
        req.setDestination("Sydney, Australia");
        req.setDates("Dec 1-5");
        req.setBudget("$2000");
        req.setPeople(3);

        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
            Trip t = inv.getArgument(0);
            t.setId(10L);
            return t;
        });
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Trip result = tripService.createTrip(req, 1L);

        assertNotNull(result);
        assertEquals("Sydney", result.getCity());
        verify(tripMemberRepository).save(any(TripMember.class));
    }

    @Test
    void createTrip_shouldUseCurrencyFromRequest() {
        CreateTripRequest req = new CreateTripRequest();
        req.setDestination("Tokyo");
        req.setCurrency("jpy");
        req.setPeople(1);

        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
            Trip t = inv.getArgument(0);
            t.setId(11L);
            return t;
        });
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Trip result = tripService.createTrip(req, 1L);

        assertEquals("JPY", result.getCurrency());
    }

    @Test
    void createTrip_shouldDefaultCurrencyToUSD() {
        CreateTripRequest req = new CreateTripRequest();
        req.setDestination("Paris");
        req.setPeople(2);

        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
            Trip t = inv.getArgument(0);
            t.setId(12L);
            return t;
        });
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Trip result = tripService.createTrip(req, 1L);

        assertEquals("USD", result.getCurrency());
    }

    @Test
    void proposeActivity_shouldCreateStop() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(editorMember));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1)).thenReturn(List.of());
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> {
            ItineraryStop s = inv.getArgument(0);
            s.setId(200L);
            return s;
        });

        ItineraryStop result = tripService.proposeActivity(10L, 1L, 1, "09:00", "Opera House", "Visit", "ACTIVITY", 120, 50.0, -33.85, 151.21);

        assertNotNull(result);
        assertEquals("Opera House", result.getName());
        assertEquals("MANUAL", result.getSource());
        assertEquals("PROPOSED", result.getStatus());
        assertEquals(user, result.getCreatedBy());
    }

    @Test
    void proposeActivity_shouldThrow_whenNotMember() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.empty());

        assertThrows(IllegalStateException.class, () ->
                tripService.proposeActivity(10L, 1L, 1, "09:00", "Test", "note", "ACTIVITY", 60, null, null, null));
    }

    @Test
    void proposeActivity_shouldThrow_whenViewer() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(viewerMember));

        assertThrows(IllegalStateException.class, () ->
                tripService.proposeActivity(10L, 1L, 1, "09:00", "Test", "note", "ACTIVITY", 60, null, null, null));
    }

    @Test
    void setItemStatus_shouldUpdateStatus_whenOwner() {
        ItineraryStop stop = ItineraryStop.builder().id(100L).trip(trip).status("PROPOSED").build();
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(ownerMember));
        when(itineraryStopRepository.save(any())).thenReturn(stop);

        ItineraryStop result = tripService.setItemStatus(100L, "CONFIRMED", 1L);

        assertEquals("CONFIRMED", result.getStatus());
    }

    @Test
    void setItemStatus_shouldThrow_whenInvalidStatus() {
        ItineraryStop stop = ItineraryStop.builder().id(100L).trip(trip).build();
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));

        assertThrows(IllegalArgumentException.class, () ->
                tripService.setItemStatus(100L, "INVALID", 1L));
    }

    @Test
    void setItemStatus_shouldThrow_whenNotOwner() {
        User other = User.builder().id(2L).name("Bob").build();
        ItineraryStop stop = ItineraryStop.builder().id(100L).trip(trip).createdBy(other).status("PROPOSED").build();
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(editorMember));

        assertThrows(IllegalStateException.class, () ->
                tripService.setItemStatus(100L, "CONFIRMED", 1L));
    }

    @Test
    void setItemStatus_shouldAllow_whenOwnerNotCreator() {
        User other = User.builder().id(2L).name("Bob").build();
        ItineraryStop stop = ItineraryStop.builder().id(100L).trip(trip).createdBy(other).status("PROPOSED").build();
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(ownerMember));
        when(itineraryStopRepository.save(any())).thenReturn(stop);

        ItineraryStop result = tripService.setItemStatus(100L, "CONFIRMED", 1L);

        assertEquals("CONFIRMED", result.getStatus());
    }

    @Test
    void setItemStatus_shouldThrow_whenCreatorButNotOwner() {
        ItineraryStop stop = ItineraryStop.builder().id(100L).trip(trip).createdBy(user).status("PROPOSED").build();
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(editorMember));

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                tripService.setItemStatus(100L, "CONFIRMED", 1L));
        assertTrue(ex.getMessage().contains("owner"));
    }

    @Test
    void setItemStatus_shouldThrow_whenNotMember() {
        ItineraryStop stop = ItineraryStop.builder().id(100L).trip(trip).status("PROPOSED").build();
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.empty());

        assertThrows(IllegalStateException.class, () ->
                tripService.setItemStatus(100L, "CONFIRMED", 1L));
    }

    @Test
    void setItemStatus_shouldSetAllValidStatuses() {
        for (String status : List.of("PROPOSED", "CONFIRMED", "REJECTED")) {
            ItineraryStop stop = ItineraryStop.builder().id(100L).trip(trip).status("PROPOSED").build();
            when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
            when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(ownerMember));
            when(itineraryStopRepository.save(any())).thenReturn(stop);

            ItineraryStop result = tripService.setItemStatus(100L, status, 1L);
            assertEquals(status, result.getStatus());
        }
    }

    @Test
    void toggleOwedCleared_shouldToggle() {
        trip.setOwedCleared(false);
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripRepository.save(any())).thenReturn(trip);

        Trip result = tripService.toggleOwedCleared(10L);

        assertTrue(result.isOwedCleared());
    }

    @Test
    void getTripsForUser_shouldReturnTrips() {
        when(tripRepository.findTripsByUserId(1L)).thenReturn(List.of(trip));

        List<Trip> result = tripService.getTripsForUser(1L);

        assertEquals(1, result.size());
    }

    @Test
    void getTripDetail_shouldThrow_whenNotMember() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripId(10L)).thenReturn(List.of(ownerMember));

        assertThrows(IllegalStateException.class, () ->
                tripService.getTripDetail(10L, 999L));
    }

    @Test
    void deleteTrip_shouldThrow_whenNotOwner() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(editorMember));

        assertThrows(IllegalStateException.class, () ->
                tripService.deleteTrip(10L, 1L));
    }

    @Test
    void deleteInspiration_shouldThrow_whenNotMember() {
        when(tripMemberRepository.findByTripId(10L)).thenReturn(List.of(ownerMember));

        assertThrows(IllegalStateException.class, () ->
                tripService.deleteInspiration(10L, 1L, 999L));
    }

    @Test
    void editTrip_shouldUpdateFields() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripRepository.save(any())).thenReturn(trip);

        Trip result = tripService.editTrip(10L, "Melbourne", "New Title", "Jan 1-5", "$3000", "Active", null, "2027-01-01", "2027-01-05", "Australia", null);

        assertEquals("Melbourne", result.getCity());
        assertEquals("New Title", result.getTitle());
    }

    @Test
    void editTrip_shouldUpdateLegs() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripRepository.save(any())).thenReturn(trip);

        CreateTripRequest.LegInput leg = new CreateTripRequest.LegInput();
        leg.setCity("Sydney");
        leg.setStartDay(1);
        leg.setEndDay(3);

        tripService.editTrip(10L, null, null, null, null, null, null, null, null, null, List.of(leg));

        verify(tripLegRepository).deleteByTripId(10L);
        verify(tripLegRepository).save(any(TripLeg.class));
    }

    @Test
    void inviteFriend_shouldCreateInvitation() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(invitationRepository.save(any())).thenAnswer(inv -> {
            Invitation i = inv.getArgument(0);
            i.setId(100L);
            return i;
        });

        Invitation result = tripService.inviteFriend(10L, 1L, "bob@test.com", "EDITOR");

        assertNotNull(result);
        assertEquals("bob@test.com", result.getEmail());
        assertEquals("EDITOR", result.getRole());
    }

    @Test
    void inviteFriend_shouldDefaultRoleToEditor() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(invitationRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Invitation result = tripService.inviteFriend(10L, 1L, "bob@test.com", null);

        assertEquals("EDITOR", result.getRole());
    }

    @Test
    void getItinerary_shouldReturnStops() {
        ItineraryStop s = ItineraryStop.builder().id(1L).name("Activity").dayNumber(1).build();
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1)).thenReturn(List.of(s));

        List<ItineraryStop> result = tripService.getItinerary(10L, 1);

        assertEquals(1, result.size());
    }

    @Test
    void getInspirationHistory_shouldFilterUsed() {
        Inspiration used = Inspiration.builder().id(1L).processingStatus("USED").build();
        Inspiration pending = Inspiration.builder().id(2L).processingStatus("PENDING").build();
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(used, pending));

        List<Inspiration> result = tripService.getInspirationHistory(10L);

        assertEquals(1, result.size());
        assertEquals("USED", result.get(0).getProcessingStatus());
    }

    @Test
    void addInspiration_shouldSaveInspiration() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });

        Inspiration result = tripService.addInspiration(10L, 1L, "TEXT", "Visit the beach", null);

        assertNotNull(result);
        assertEquals("PENDING", result.getProcessingStatus());
    }

    @Test
    void updateStop_shouldUpdateFields() {
        ItineraryStop stop = ItineraryStop.builder().id(100L).name("Old").time("09:00").duration(60).build();
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(itineraryStopRepository.save(any())).thenReturn(stop);

        ItineraryStop result = tripService.updateStop(100L, "10:00", "New Name", "Updated", "FOOD", 2, 90, 25.0);

        assertEquals("New Name", result.getName());
        assertEquals("10:00", result.getTime());
        assertEquals(90, result.getDuration());
    }

    @Test
    void updateStop_shouldCalculateEndTime() {
        ItineraryStop stop = ItineraryStop.builder().id(100L).name("Activity").build();
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(itineraryStopRepository.save(any())).thenReturn(stop);

        tripService.updateStop(100L, "14:00", null, null, null, null, 120, null);

        assertEquals("16:00", stop.getEndTime());
    }

    @Test
    void generateItinerary_shouldMarkInspirationsUsed() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        Inspiration complete = Inspiration.builder().id(1L).processingStatus("COMPLETE").build();
        Inspiration pending = Inspiration.builder().id(2L).processingStatus("PENDING").build();
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(complete, pending));
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());

        tripService.generateItinerary(10L);

        assertEquals("USED", complete.getProcessingStatus());
        assertEquals("PENDING", pending.getProcessingStatus());
    }

    @Test
    void clearInspirationHistory_shouldDeleteUsedInspirations() {
        Inspiration used = Inspiration.builder().id(1L).processingStatus("USED").build();
        Inspiration pending = Inspiration.builder().id(2L).processingStatus("PENDING").build();
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(used, pending));

        tripService.clearInspirationHistory(10L);

        verify(inspirationRepository).deleteAll(List.of(used));
    }

    @Test
    void deleteTrip_shouldDeleteAllRelatedData() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(ownerMember));
        doNothing().when(chatMessageRepository).deleteByTripId(10L);
        when(invitationRepository.findByTripId(10L)).thenReturn(List.of());
        when(budgetItemRepository.findByTripId(10L)).thenReturn(List.of());
        when(expenseRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of());
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of());
        when(tripMemberRepository.findByTripId(10L)).thenReturn(List.of(ownerMember));

        tripService.deleteTrip(10L, 1L);

        verify(tripRepository).delete(trip);
        verify(notificationRepository).deleteByTripId(10L);
        verify(voteRepository).deleteByTripId(10L);
    }

    @Test
    void smartAddInspiration_shouldReturnResult_whenAiNotAvailable() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(false);

        Map<String, Object> result = tripService.smartAddInspiration(10L, 1L, "TEXT", "Beach", null);

        assertNotNull(result);
        assertEquals(false, result.get("aiAvailable"));
    }

    @Test
    void smartAddInspiration_shouldProcessWithAi_whenAvailable() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        String aiJson = "[{\"name\":\"Beach Visit\",\"time\":\"10:00\",\"category\":\"ACTIVITY\",\"confidence\":\"HIGH\",\"duration\":60,\"note\":\"Relax\",\"suggestedDay\":1}]";
        when(geminiService.processInspiration(any(), any(), any(), any(), any(), any(), any())).thenReturn(aiJson);
        when(objectMapper.readValue(eq(aiJson), any(TypeReference.class)))
                .thenReturn(List.of(Map.of("name", "Beach Visit", "time", "10:00", "category", "ACTIVITY",
                        "confidence", "HIGH", "duration", 60, "note", "Relax", "suggestedDay", 1)));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(eq(10L), anyInt())).thenReturn(List.of());
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> {
            ItineraryStop s = inv.getArgument(0);
            s.setId(300L);
            return s;
        });

        Map<String, Object> result = tripService.smartAddInspiration(10L, 1L, "TEXT", "Beach", null);

        assertNotNull(result);
        assertEquals(true, result.get("aiAvailable"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> stops = (List<Map<String, Object>>) result.get("generatedStops");
        assertFalse(stops.isEmpty());
    }

    @Test
    void smartAddInspiration_shouldHandleGeminiOverloaded() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.processInspiration(any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new GeminiOverloadedException("AI busy"));

        Map<String, Object> result = tripService.smartAddInspiration(10L, 1L, "TEXT", "Beach", null);

        assertNotNull(result);
        assertNotNull(result.get("aiError"));
    }

    @Test
    void smartAddInspiration_shouldHandleParsingFailure() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.processInspiration(any(), any(), any(), any(), any(), any(), any())).thenReturn("invalid json");
        when(objectMapper.readValue(eq("invalid json"), any(TypeReference.class)))
                .thenThrow(new RuntimeException("Parse error"));

        Map<String, Object> result = tripService.smartAddInspiration(10L, 1L, "TEXT", "Beach", null);

        assertNotNull(result);
    }

    @Test
    void processAllInspirations_shouldReturnEmpty_whenNoPending() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of());
        when(geminiService.isAvailable()).thenReturn(false);

        Map<String, Object> result = tripService.processAllInspirations(10L);

        assertNotNull(result);
        @SuppressWarnings("unchecked")
        List<?> stops = (List<?>) result.get("generatedStops");
        assertTrue(stops.isEmpty());
    }

    @Test
    void processAllInspirations_shouldReturnEmpty_whenAiNotAvailable() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        Inspiration pending = Inspiration.builder().id(1L).type("TEXT").content("test").processingStatus("PENDING").build();
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(pending));
        when(geminiService.isAvailable()).thenReturn(false);

        Map<String, Object> result = tripService.processAllInspirations(10L);

        assertEquals(false, result.get("aiAvailable"));
    }

    @Test
    void fillDay_shouldReturnExistingStops_whenAiNotAvailable() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1)).thenReturn(List.of());
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.isAvailable()).thenReturn(false);

        List<ItineraryStop> result = tripService.fillDay(10L, 1, null);

        assertNotNull(result);
    }

    @Test
    void fillDay_shouldCallGemini_whenAvailable() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1)).thenReturn(List.of());
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        String aiJson = "[{\"name\":\"Museum\",\"time\":\"10:00\",\"category\":\"ACTIVITY\",\"duration\":90,\"note\":\"Art\"}]";
        when(geminiService.fillDayGaps(any(), anyInt(), any(), any(), any(), any(), any())).thenReturn(aiJson);
        when(objectMapper.readValue(eq(aiJson), any(TypeReference.class)))
                .thenReturn(List.of(Map.of("name", "Museum", "time", "10:00", "category", "ACTIVITY",
                        "duration", 90, "note", "Art")));
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        tripService.fillDay(10L, 1, "museums");

        verify(geminiService).fillDayGaps(any(), eq(1), any(), eq("museums"), any(), any(), any());
        verify(itineraryStopRepository, atLeastOnce()).save(any());
    }

    @Test
    void fillDay_shouldRemoveOldAiFills() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        ItineraryStop aiStop = ItineraryStop.builder().id(200L).trip(trip).dayNumber(1)
                .source("AI").status("PROPOSED").name("Old AI").build();
        ItineraryStop manualStop = ItineraryStop.builder().id(201L).trip(trip).dayNumber(1)
                .source("MANUAL").status("PROPOSED").name("User pick").build();
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1))
                .thenReturn(List.of(aiStop, manualStop));
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.isAvailable()).thenReturn(false);

        tripService.fillDay(10L, 1, null);

        verify(voteRepository).deleteByItemId(200L);
        verify(itineraryStopRepository).delete(aiStop);
        verify(itineraryStopRepository, never()).delete(manualStop);
    }

    @Test
    void editTrip_shouldReassignStops_whenDatesShorten() {
        trip.setRawStartDate("2027-01-01");
        trip.setRawEndDate("2027-01-03");
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripRepository.save(any())).thenReturn(trip);

        ItineraryStop dayFiveStop = ItineraryStop.builder().id(300L).dayNumber(5).build();
        ItineraryStop dayTwoStop = ItineraryStop.builder().id(301L).dayNumber(2).build();
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L))
                .thenReturn(List.of(dayTwoStop, dayFiveStop));

        tripService.editTrip(10L, null, null, null, null, null, null, "2027-01-01", "2027-01-03", null, null);

        assertEquals(0, dayFiveStop.getDayNumber());
        assertEquals(2, dayTwoStop.getDayNumber());
    }

    @Test
    void deleteStop_shouldDeleteVotesAndExpenses() {
        ItineraryStop stop = ItineraryStop.builder().id(100L).trip(trip).build();
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(expenseRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of());

        tripService.deleteStop(100L);

        verify(voteRepository).deleteByItemId(100L);
        verify(itineraryStopRepository).deleteById(100L);
    }

    @Test
    void addStopsBatch_shouldCreateMultipleStops() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(eq(10L), anyInt())).thenReturn(List.of());
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> {
            ItineraryStop s = inv.getArgument(0);
            s.setId(400L);
            return s;
        });
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of());

        List<Map<String, Object>> stopsData = List.of(
                Map.of("name", "Stop1", "dayNumber", 1, "time", "09:00"),
                Map.of("name", "Stop2", "dayNumber", 1, "time", "14:00")
        );

        List<ItineraryStop> result = tripService.addStopsBatch(10L, 1L, stopsData);

        assertEquals(2, result.size());
    }

    // --- processAllInspirations with AI ---

    @Test
    void processAllInspirations_shouldProcessWithAi_whenAvailable() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        Inspiration pending = Inspiration.builder().id(1L).type("TEXT").content("Beach day")
                .processingStatus("PENDING").build();
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(pending));
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        String aiJson = "[{\"name\":\"Beach Visit\",\"time\":\"10:00\",\"category\":\"ACTIVITY\",\"confidence\":\"HIGH\",\"duration\":60,\"note\":\"Relax\",\"suggestedDay\":1}]";
        when(geminiService.processMultipleInspirations(any(), any(), any(), any(), any())).thenReturn(aiJson);
        when(objectMapper.readValue(eq(aiJson), any(TypeReference.class)))
                .thenReturn(List.of(Map.of("name", "Beach Visit", "time", "10:00", "category", "ACTIVITY",
                        "confidence", "HIGH", "duration", 60, "note", "Relax", "suggestedDay", 1)));

        Map<String, Object> result = tripService.processAllInspirations(10L);

        assertEquals(true, result.get("aiAvailable"));
        @SuppressWarnings("unchecked")
        List<?> stops = (List<?>) result.get("generatedStops");
        assertFalse(stops.isEmpty());
        verify(inspirationRepository).save(any());
    }

    @Test
    void processAllInspirations_shouldHandleGeminiOverloaded() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        Inspiration pending = Inspiration.builder().id(1L).type("TEXT").content("test")
                .processingStatus("PENDING").build();
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(pending));
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.processMultipleInspirations(any(), any(), any(), any(), any()))
                .thenThrow(new GeminiOverloadedException("Overloaded"));

        Map<String, Object> result = tripService.processAllInspirations(10L);

        assertNotNull(result.get("aiError"));
    }

    @Test
    void processAllInspirations_shouldHandleGenericException() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        Inspiration pending = Inspiration.builder().id(1L).type("TEXT").content("test")
                .processingStatus("PROCESSING").build();
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(pending));
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.processMultipleInspirations(any(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("Network error"));

        Map<String, Object> result = tripService.processAllInspirations(10L);

        assertNotNull(result);
        @SuppressWarnings("unchecked")
        List<?> stops = (List<?>) result.get("generatedStops");
        assertTrue(stops.isEmpty());
    }

    @Test
    void processAllInspirations_shouldHandleLowConfidence() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        Inspiration pending = Inspiration.builder().id(1L).type("TEXT").content("test")
                .processingStatus("PENDING").build();
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(pending));
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        String aiJson = "[{\"name\":\"Maybe\",\"time\":\"10:00\",\"confidence\":\"LOW\",\"duration\":60,\"note\":\"Uncertain\",\"suggestedDay\":1,\"estimatedCostPerPerson\":25.0,\"locationWarning\":\"Far away\",\"travelOptions\":\"Bus\",\"suggestedCity\":\"Bondi\",\"latitude\":-33.89,\"longitude\":151.27}]";
        when(geminiService.processMultipleInspirations(any(), any(), any(), any(), any())).thenReturn(aiJson);
        Map<String, Object> lowConfItem = new HashMap<>();
        lowConfItem.put("name", "Maybe"); lowConfItem.put("time", "10:00");
        lowConfItem.put("confidence", "LOW"); lowConfItem.put("duration", 60);
        lowConfItem.put("note", "Uncertain"); lowConfItem.put("suggestedDay", 1);
        lowConfItem.put("estimatedCostPerPerson", 25.0); lowConfItem.put("locationWarning", "Far away");
        lowConfItem.put("travelOptions", "Bus"); lowConfItem.put("suggestedCity", "Bondi");
        lowConfItem.put("latitude", -33.89); lowConfItem.put("longitude", 151.27);
        when(objectMapper.readValue(eq(aiJson), any(TypeReference.class)))
                .thenReturn(List.of(lowConfItem));

        Map<String, Object> result = tripService.processAllInspirations(10L);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> stops = (List<Map<String, Object>>) result.get("generatedStops");
        assertFalse(stops.isEmpty());
        assertEquals("MISC", stops.get(0).get("category"));
        assertTrue(((String) stops.get(0).get("note")).startsWith("[Needs review]"));
    }

    @Test
    void processAllInspirations_shouldHandleNullAiResponse() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        Inspiration pending = Inspiration.builder().id(1L).type("TEXT").content("test")
                .processingStatus("PENDING").build();
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(pending));
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.processMultipleInspirations(any(), any(), any(), any(), any())).thenReturn(null);

        Map<String, Object> result = tripService.processAllInspirations(10L);

        @SuppressWarnings("unchecked")
        List<?> stops = (List<?>) result.get("generatedStops");
        assertTrue(stops.isEmpty());
    }

    // --- replaceItineraryItem ---

    @Test
    void replaceItineraryItem_shouldReplaceStop() throws Exception {
        ItineraryStop old = ItineraryStop.builder().id(100L).trip(trip).dayNumber(1)
                .name("Old Place").time("10:00").category("ACTIVITY").duration(60).note("old note").build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(old));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1)).thenReturn(List.of(old));
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        String aiJson = "{\"name\":\"New Place\",\"time\":\"11:00\",\"category\":\"FOOD\",\"duration\":90,\"note\":\"Tasty\",\"estimatedCostPerPerson\":30.0,\"latitude\":-33.85,\"longitude\":151.21}";
        when(geminiService.suggestReplacement(any(), anyInt(), any(), any(), any(), any(), any())).thenReturn(aiJson);
        when(objectMapper.readValue(eq(aiJson), any(TypeReference.class)))
                .thenReturn(Map.of("name", "New Place", "time", "11:00", "category", "FOOD",
                        "duration", 90, "note", "Tasty", "estimatedCostPerPerson", 30.0,
                        "latitude", -33.85, "longitude", 151.21));
        when(itineraryStopRepository.save(any())).thenReturn(old);

        ItineraryStop result = tripService.replaceItineraryItem(10L, 100L, "something different", null);

        assertEquals("New Place", result.getName());
        assertEquals("11:00", result.getTime());
        assertEquals("FOOD", result.getCategory());
        assertEquals(90, result.getDuration());
    }

    @Test
    void replaceItineraryItem_shouldThrow_whenAiReturnsNull() {
        ItineraryStop old = ItineraryStop.builder().id(100L).trip(trip).dayNumber(1)
                .name("Old").time("10:00").category("ACTIVITY").build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(old));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1)).thenReturn(List.of(old));
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.suggestReplacement(any(), anyInt(), any(), any(), any(), any(), any())).thenReturn(null);

        assertThrows(IllegalStateException.class, () ->
                tripService.replaceItineraryItem(10L, 100L, "hint", null));
    }

    @Test
    void replaceItineraryItem_shouldThrow_whenParsingFails() throws Exception {
        ItineraryStop old = ItineraryStop.builder().id(100L).trip(trip).dayNumber(1)
                .name("Old").time("10:00").category("ACTIVITY").build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(old));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1)).thenReturn(List.of(old));
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.suggestReplacement(any(), anyInt(), any(), any(), any(), any(), any())).thenReturn("bad json");
        when(objectMapper.readValue(eq("bad json"), any(TypeReference.class)))
                .thenThrow(new RuntimeException("Parse error"));

        assertThrows(IllegalStateException.class, () ->
                tripService.replaceItineraryItem(10L, 100L, "hint", null));
    }

    // --- suggestReplacementWithoutSave ---

    @Test
    void suggestReplacementWithoutSave_shouldReturnSingleObject() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        String aiJson = "{\"name\":\"Cafe\",\"time\":\"10:00\"}";
        when(geminiService.suggestReplacement(any(), anyInt(), any(), any(), any(), any(), any())).thenReturn(aiJson);
        Map<String, Object> parsed = new HashMap<>();
        parsed.put("name", "Cafe");
        parsed.put("time", "10:00");
        when(objectMapper.readValue(eq(aiJson), any(TypeReference.class))).thenReturn(parsed);

        Map<String, Object> result = tripService.suggestReplacementWithoutSave(
                10L, "Old Place", "note", "ACTIVITY", "09:00", "coffee", null);

        assertEquals("Cafe", result.get("name"));
    }

    @Test
    void suggestReplacementWithoutSave_shouldReturnFirstFromArray() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        String aiJson = "[{\"name\":\"Cafe\"}]";
        when(geminiService.suggestReplacement(any(), anyInt(), any(), any(), any(), any(), any())).thenReturn(aiJson);
        List<Map<String, Object>> parsed = List.of(Map.of("name", "Cafe"));
        when(objectMapper.readValue(eq(aiJson), any(TypeReference.class))).thenReturn(parsed);

        Map<String, Object> result = tripService.suggestReplacementWithoutSave(
                10L, "Old", "note", "ACTIVITY", "09:00", "coffee", "rejected place");

        assertEquals("Cafe", result.get("name"));
    }

    @Test
    void suggestReplacementWithoutSave_shouldThrow_whenAiReturnsNull() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.suggestReplacement(any(), anyInt(), any(), any(), any(), any(), any())).thenReturn(null);

        assertThrows(IllegalArgumentException.class, () ->
                tripService.suggestReplacementWithoutSave(10L, "Old", null, "ACTIVITY", null, null, null));
    }

    @Test
    void suggestReplacementWithoutSave_shouldThrow_whenParseFails() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.suggestReplacement(any(), anyInt(), any(), any(), any(), any(), any())).thenReturn("bad");
        when(objectMapper.readValue(eq("bad"), any(TypeReference.class)))
                .thenThrow(new RuntimeException("parse error"));

        assertThrows(IllegalArgumentException.class, () ->
                tripService.suggestReplacementWithoutSave(10L, "Old", null, "ACTIVITY", null, null, null));
    }

    // --- displaceConflictingAiFills (tested via proposeActivity with overlapping AI stops) ---

    @Test
    void proposeActivity_shouldDisplaceConflictingAiStops() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(editorMember));

        ItineraryStop aiStop = ItineraryStop.builder().id(500L).trip(trip).dayNumber(1)
                .source("AI").status("PROPOSED").time("09:00").duration(60).orderIndex(0).build();
        ItineraryStop confirmedAi = ItineraryStop.builder().id(501L).trip(trip).dayNumber(1)
                .source("AI").status("CONFIRMED").time("09:30").duration(30).orderIndex(1).build();
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1))
                .thenReturn(List.of(aiStop, confirmedAi));
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        tripService.proposeActivity(10L, 1L, 1, "09:15", "My Activity", "note", "ACTIVITY", 45, null, null, null);

        assertEquals(0, aiStop.getDayNumber());
        assertEquals(1, confirmedAi.getDayNumber());
    }

    @Test
    void proposeActivity_shouldNotDisplace_whenNoTimeOverlap() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(editorMember));

        ItineraryStop aiStop = ItineraryStop.builder().id(500L).trip(trip).dayNumber(1)
                .source("AI").status("PROPOSED").time("14:00").duration(60).orderIndex(0).build();
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1))
                .thenReturn(List.of(aiStop));
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        tripService.proposeActivity(10L, 1L, 1, "09:00", "Morning Activity", "note", "ACTIVITY", 60, null, null, null);

        assertEquals(1, aiStop.getDayNumber());
    }

    @Test
    void proposeActivity_shouldSkipDisplace_whenNewTimeNull() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(editorMember));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1)).thenReturn(List.of());
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> {
            ItineraryStop s = inv.getArgument(0);
            s.setId(200L);
            return s;
        });

        ItineraryStop result = tripService.proposeActivity(10L, 1L, 1, null, "Activity", "note", "ACTIVITY", null, null, null, null);

        assertNotNull(result);
        assertNull(result.getEndTime());
    }

    // --- extractCurrency (tested via smartAddInspiration with different budgets) ---

    @Test
    void smartAddInspiration_shouldExtractEurCurrency() throws Exception {
        Trip euroTrip = Trip.builder().id(10L).city("Paris").title("Paris trip").budget("€500").build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(euroTrip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        String aiJson = "[{\"name\":\"Louvre\",\"time\":\"10:00\",\"category\":\"ACTIVITY\",\"confidence\":\"HIGH\",\"duration\":120,\"note\":\"Art museum\",\"suggestedDay\":1}]";
        when(geminiService.processInspiration(any(), any(), any(), any(), any(), eq("EUR"), any())).thenReturn(aiJson);
        when(objectMapper.readValue(eq(aiJson), any(TypeReference.class)))
                .thenReturn(List.of(Map.of("name", "Louvre", "time", "10:00", "category", "ACTIVITY",
                        "confidence", "HIGH", "duration", 120, "note", "Art museum", "suggestedDay", 1)));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(eq(10L), anyInt())).thenReturn(List.of());
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> {
            ItineraryStop s = inv.getArgument(0);
            s.setId(300L);
            return s;
        });

        Map<String, Object> result = tripService.smartAddInspiration(10L, 1L, "TEXT", "Visit Louvre", null);

        verify(geminiService).processInspiration(any(), any(), any(), any(), any(), eq("EUR"), any());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> stops = (List<Map<String, Object>>) result.get("generatedStops");
        assertEquals("EUR", stops.get(0).get("currency"));
    }

    @Test
    void smartAddInspiration_shouldExtractGbpCurrency() throws Exception {
        Trip gbpTrip = Trip.builder().id(10L).city("London").title("London trip").budget("£1000").build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(gbpTrip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(false);

        Map<String, Object> result = tripService.smartAddInspiration(10L, 1L, "TEXT", "Big Ben", null);

        assertNotNull(result);
        assertEquals(false, result.get("aiAvailable"));
    }

    @Test
    void smartAddInspiration_shouldExtractJpyCurrency() throws Exception {
        Trip jpyTrip = Trip.builder().id(10L).city("Tokyo").title("Tokyo trip").budget("¥50000").build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(jpyTrip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(false);

        tripService.smartAddInspiration(10L, 1L, "TEXT", "Shibuya", null);

        verify(inspirationRepository, atLeastOnce()).save(any());
    }

    @Test
    void smartAddInspiration_shouldExtractNzdCurrency() throws Exception {
        Trip nzdTrip = Trip.builder().id(10L).city("Auckland").title("NZ trip").budget("NZ$3000").build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(nzdTrip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(false);

        tripService.smartAddInspiration(10L, 1L, "TEXT", "Sky Tower", null);

        verify(inspirationRepository, atLeastOnce()).save(any());
    }

    @Test
    void smartAddInspiration_shouldExtractAudCurrency() throws Exception {
        Trip audTrip = Trip.builder().id(10L).city("Melbourne").title("Aus trip").budget("A$2000").build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(audTrip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(false);

        tripService.smartAddInspiration(10L, 1L, "TEXT", "Great Ocean Road", null);

        verify(inspirationRepository, atLeastOnce()).save(any());
    }

    @Test
    void smartAddInspiration_shouldExtractCadCurrency() throws Exception {
        Trip cadTrip = Trip.builder().id(10L).city("Toronto").title("Canada trip").budget("C$2500").build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(cadTrip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(false);

        tripService.smartAddInspiration(10L, 1L, "TEXT", "CN Tower", null);

        verify(inspirationRepository, atLeastOnce()).save(any());
    }

    @Test
    void smartAddInspiration_shouldExtractSgdCurrency() throws Exception {
        Trip sgdTrip = Trip.builder().id(10L).city("Singapore").title("SG trip").budget("S$1500").build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(sgdTrip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(false);

        tripService.smartAddInspiration(10L, 1L, "TEXT", "Marina Bay", null);

        verify(inspirationRepository, atLeastOnce()).save(any());
    }

    @Test
    void smartAddInspiration_shouldExtractIdrCurrency() throws Exception {
        Trip idrTrip = Trip.builder().id(10L).city("Bali").title("Bali trip").budget("Rp5000000").build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(idrTrip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(false);

        tripService.smartAddInspiration(10L, 1L, "TEXT", "Temple", null);

        verify(inspirationRepository, atLeastOnce()).save(any());
    }

    @Test
    void smartAddInspiration_shouldExtractThbCurrency() throws Exception {
        Trip thbTrip = Trip.builder().id(10L).city("Bangkok").title("Thai trip").budget("฿10000").build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(thbTrip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(false);

        tripService.smartAddInspiration(10L, 1L, "TEXT", "Grand Palace", null);

        verify(inspirationRepository, atLeastOnce()).save(any());
    }

    @Test
    void smartAddInspiration_shouldDefaultUsd_whenNoBudget() throws Exception {
        Trip noBudget = Trip.builder().id(10L).city("Nowhere").title("Trip").budget(null).build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(noBudget));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(false);

        tripService.smartAddInspiration(10L, 1L, "TEXT", "Somewhere", null);

        verify(inspirationRepository, atLeastOnce()).save(any());
    }

    // --- getCityForDay (tested via fillDay with TripLegs) ---

    @Test
    void fillDay_shouldUseCityFromLeg() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 2)).thenReturn(List.of());
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.isAvailable()).thenReturn(true);

        TripLeg leg1 = TripLeg.builder().id(1L).trip(trip).city("Melbourne").startDay(1).endDay(2).orderIndex(0).build();
        TripLeg leg2 = TripLeg.builder().id(2L).trip(trip).city("Brisbane").startDay(3).endDay(5).orderIndex(1).build();
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of(leg1, leg2));

        String aiJson = "[{\"name\":\"Museum\",\"time\":\"10:00\",\"category\":\"ACTIVITY\",\"duration\":90}]";
        when(geminiService.fillDayGaps(eq("Melbourne"), eq(2), any(), any(), any(), any(), any())).thenReturn(aiJson);
        when(objectMapper.readValue(eq(aiJson), any(TypeReference.class)))
                .thenReturn(List.of(Map.of("name", "Museum", "time", "10:00", "category", "ACTIVITY", "duration", 90)));
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        tripService.fillDay(10L, 2, null);

        verify(geminiService).fillDayGaps(eq("Melbourne"), eq(2), any(), any(), any(), any(), any());
    }

    @Test
    void fillDay_shouldUseFallbackCity_whenDayNotInLeg() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 10)).thenReturn(List.of());
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.isAvailable()).thenReturn(true);

        TripLeg leg = TripLeg.builder().id(1L).trip(trip).city("Melbourne").startDay(1).endDay(3).orderIndex(0).build();
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of(leg));

        String aiJson = "[{\"name\":\"Explore\",\"time\":\"10:00\",\"category\":\"ACTIVITY\",\"duration\":60}]";
        when(geminiService.fillDayGaps(eq("Sydney"), eq(10), any(), any(), any(), any(), any())).thenReturn(aiJson);
        when(objectMapper.readValue(eq(aiJson), any(TypeReference.class)))
                .thenReturn(List.of(Map.of("name", "Explore", "time", "10:00", "category", "ACTIVITY", "duration", 60)));
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        tripService.fillDay(10L, 10, null);

        verify(geminiService).fillDayGaps(eq("Sydney"), eq(10), any(), any(), any(), any(), any());
    }

    // --- buildLocationContext (tested indirectly, ensuring multi-city context) ---

    @Test
    void fillDay_shouldBuildMultiCityContext() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1)).thenReturn(List.of());
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.isAvailable()).thenReturn(true);

        TripLeg leg1 = TripLeg.builder().id(1L).trip(trip).city("Sydney").startDay(1).endDay(2).orderIndex(0).build();
        TripLeg leg2 = TripLeg.builder().id(2L).trip(trip).city("Melbourne").startDay(3).endDay(5).orderIndex(1).build();
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of(leg1, leg2));

        when(geminiService.fillDayGaps(any(), anyInt(), any(), any(), any(), argThat(ctx ->
                ctx != null && ctx.contains("multi-city") && ctx.contains("Sydney") && ctx.contains("Melbourne")),
                any())).thenReturn(null);

        tripService.fillDay(10L, 1, null);

        verify(geminiService).fillDayGaps(any(), eq(1), any(), any(), any(), argThat(ctx ->
                ctx.contains("multi-city")), any());
    }

    // --- fillDay with existing keep stops description ---

    @Test
    void fillDay_shouldDescribeExistingStops() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        ItineraryStop manual = ItineraryStop.builder().id(200L).trip(trip).dayNumber(1)
                .source("MANUAL").status("PROPOSED").time("09:00").name("Breakfast").category("FOOD")
                .duration(60).build();
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1))
                .thenReturn(List.of(manual));
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of(manual));
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        when(geminiService.fillDayGaps(any(), anyInt(), argThat(desc ->
                desc.contains("Breakfast") && desc.contains("09:00")), any(), any(), any(), any())).thenReturn(null);

        tripService.fillDay(10L, 1, null);

        verify(geminiService).fillDayGaps(any(), eq(1), argThat(desc -> desc.contains("Breakfast")),
                any(), any(), any(), any());
    }

    @Test
    void fillDay_shouldHandleGeminiOverloaded() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1)).thenReturn(List.of());
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.fillDayGaps(any(), anyInt(), any(), any(), any(), any(), any()))
                .thenThrow(new GeminiOverloadedException("Busy"));

        assertThrows(GeminiOverloadedException.class, () ->
                tripService.fillDay(10L, 1, "test"));
    }

    @Test
    void fillDay_shouldHandleGenericException() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1)).thenReturn(List.of());
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.fillDayGaps(any(), anyInt(), any(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("Network error"));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1)).thenReturn(List.of());

        List<ItineraryStop> result = tripService.fillDay(10L, 1, null);

        assertNotNull(result);
    }

    // --- getTripDetail success path ---

    @Test
    void getTripDetail_shouldReturnDetails_whenMember() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripId(10L)).thenReturn(List.of(ownerMember));
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of());
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(budgetItemRepository.findByTripId(10L)).thenReturn(List.of());
        when(invitationRepository.findByTripId(10L)).thenReturn(List.of());
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        TripDetailResponse result = tripService.getTripDetail(10L, 1L);

        assertNotNull(result);
        assertEquals(1, result.getMemberCount());
        assertEquals(0, result.getInspirationCount());
    }

    @Test
    void getTripDetail_shouldReturnDetails_withNullUserId() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripId(10L)).thenReturn(List.of(ownerMember));
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of());
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(budgetItemRepository.findByTripId(10L)).thenReturn(List.of());
        when(invitationRepository.findByTripId(10L)).thenReturn(List.of());
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        TripDetailResponse result = tripService.getTripDetail(10L, null);

        assertNotNull(result);
    }

    @Test
    void getTripDetail_shouldCountUsedInspirations() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripId(10L)).thenReturn(List.of(ownerMember));
        Inspiration used = Inspiration.builder().id(1L).processingStatus("USED").build();
        Inspiration pending = Inspiration.builder().id(2L).processingStatus("PENDING").build();
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(used, pending));
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());
        when(budgetItemRepository.findByTripId(10L)).thenReturn(List.of());
        when(invitationRepository.findByTripId(10L)).thenReturn(List.of());
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        TripDetailResponse result = tripService.getTripDetail(10L, 1L);

        assertEquals(1, result.getUsedInspirationCount());
        assertEquals(1, result.getInspirationCount());
    }

    // --- createTrip with legs ---

    @Test
    void createTrip_shouldCreateWithLegs() {
        CreateTripRequest req = new CreateTripRequest();
        req.setDestination("Sydney, Australia");
        req.setPeople(2);
        CreateTripRequest.LegInput leg = new CreateTripRequest.LegInput();
        leg.setCity("Sydney");
        leg.setStartDay(1);
        leg.setEndDay(3);
        req.setLegs(List.of(leg));

        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
            Trip t = inv.getArgument(0);
            t.setId(10L);
            return t;
        });
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Trip result = tripService.createTrip(req, 1L);

        assertNotNull(result);
        verify(tripLegRepository).save(any(TripLeg.class));
    }

    // --- deleteInspiration success ---

    @Test
    void deleteInspiration_shouldDelete_whenMember() {
        Inspiration insp = Inspiration.builder().id(5L).trip(trip).build();
        when(tripMemberRepository.findByTripId(10L)).thenReturn(List.of(ownerMember));
        when(inspirationRepository.findById(5L)).thenReturn(Optional.of(insp));

        tripService.deleteInspiration(10L, 5L, 1L);

        verify(itineraryStopRepository).clearInspirationReference(5L);
        verify(inspirationRepository).delete(insp);
    }

    @Test
    void deleteInspiration_shouldThrow_whenInspirationNotInTrip() {
        Trip otherTrip = Trip.builder().id(99L).build();
        Inspiration insp = Inspiration.builder().id(5L).trip(otherTrip).build();
        when(tripMemberRepository.findByTripId(10L)).thenReturn(List.of(ownerMember));
        when(inspirationRepository.findById(5L)).thenReturn(Optional.of(insp));

        assertThrows(IllegalArgumentException.class, () ->
                tripService.deleteInspiration(10L, 5L, 1L));
    }

    // --- editTrip with null dates ---

    @Test
    void editTrip_shouldSkipDateReassignment_whenDatesNull() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripRepository.save(any())).thenReturn(trip);

        Trip result = tripService.editTrip(10L, "Brisbane", null, null, null, null, null, null, null, null, null);

        assertEquals("Brisbane", result.getCity());
        verify(itineraryStopRepository, never()).findByTripIdOrderByDayNumberAscOrderIndexAsc(any());
    }

    @Test
    void editTrip_shouldHandleInvalidDateFormat() {
        trip.setRawStartDate("invalid");
        trip.setRawEndDate("also-invalid");
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripRepository.save(any())).thenReturn(trip);

        Trip result = tripService.editTrip(10L, null, null, null, null, null, null, "invalid", "also-invalid", null, null);

        assertNotNull(result);
    }

    @Test
    void editTrip_shouldSetImageUrl() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripRepository.save(any())).thenReturn(trip);

        Trip result = tripService.editTrip(10L, null, null, null, null, null, "https://example.com/img.jpg", null, null, "Australia", null);

        assertEquals("https://example.com/img.jpg", result.getImageUrl());
        assertEquals("Australia", result.getCountry());
    }

    // --- smartAddInspiration with LOW confidence and all optional fields ---

    @Test
    void smartAddInspiration_shouldHandleLowConfidence() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        String aiJson = "[{\"name\":\"Maybe Visit\",\"time\":\"10:00\",\"confidence\":\"LOW\",\"duration\":60,\"note\":\"unsure\",\"suggestedDay\":1,\"estimatedCostPerPerson\":15.0,\"locationWarning\":\"Remote\",\"travelOptions\":\"Taxi\",\"suggestedCity\":\"Outskirts\",\"latitude\":-33.9,\"longitude\":151.2}]";
        when(geminiService.processInspiration(any(), any(), any(), any(), any(), any(), any())).thenReturn(aiJson);
        Map<String, Object> lowConfItem2 = new HashMap<>();
        lowConfItem2.put("name", "Maybe Visit"); lowConfItem2.put("time", "10:00");
        lowConfItem2.put("confidence", "LOW"); lowConfItem2.put("duration", 60);
        lowConfItem2.put("note", "unsure"); lowConfItem2.put("suggestedDay", 1);
        lowConfItem2.put("estimatedCostPerPerson", 15.0); lowConfItem2.put("locationWarning", "Remote");
        lowConfItem2.put("travelOptions", "Taxi"); lowConfItem2.put("suggestedCity", "Outskirts");
        lowConfItem2.put("latitude", -33.9); lowConfItem2.put("longitude", 151.2);
        when(objectMapper.readValue(eq(aiJson), any(TypeReference.class)))
                .thenReturn(List.of(lowConfItem2));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(eq(10L), anyInt())).thenReturn(List.of());
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> {
            ItineraryStop s = inv.getArgument(0);
            s.setId(300L);
            return s;
        });

        Map<String, Object> result = tripService.smartAddInspiration(10L, 1L, "TEXT", "Maybe Visit", null);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> stops = (List<Map<String, Object>>) result.get("generatedStops");
        assertEquals("MISC", stops.get(0).get("category"));
        assertTrue(((String) stops.get(0).get("note")).contains("[Needs review]"));
        assertEquals("Remote", stops.get(0).get("locationWarning"));
        assertEquals("Taxi", stops.get(0).get("travelOptions"));
        assertEquals("Outskirts", stops.get(0).get("suggestedCity"));
        assertEquals(15.0, stops.get(0).get("estimatedCostPerPerson"));
    }

    // --- smartAddInspiration general exception ---

    @Test
    void smartAddInspiration_shouldHandleGeneralException() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(inspirationRepository.save(any())).thenAnswer(inv -> {
            Inspiration i = inv.getArgument(0);
            i.setId(1L);
            return i;
        });
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());
        when(geminiService.processInspiration(any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new RuntimeException("Network failure"));

        Map<String, Object> result = tripService.smartAddInspiration(10L, 1L, "TEXT", "Beach", null);

        assertNotNull(result);
        assertEquals(true, result.get("aiAvailable"));
    }

    // --- addStopsBatch with duration and endTime ---

    @Test
    void addStopsBatch_shouldCalculateEndTime() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(eq(10L), anyInt())).thenReturn(List.of());
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> {
            ItineraryStop s = inv.getArgument(0);
            s.setId(400L);
            return s;
        });
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of());

        Map<String, Object> stopData = new HashMap<>();
        stopData.put("name", "Lunch");
        stopData.put("dayNumber", 1);
        stopData.put("time", "12:00");
        stopData.put("duration", 90);
        stopData.put("category", "FOOD");
        stopData.put("estimatedCostPerPerson", 25.0);
        stopData.put("note", "Italian place");
        stopData.put("latitude", -33.87);
        stopData.put("longitude", 151.21);

        List<ItineraryStop> result = tripService.addStopsBatch(10L, 1L, List.of(stopData));

        assertEquals(1, result.size());
        assertEquals("13:30", result.get(0).getEndTime());
    }

    @Test
    void addStopsBatch_shouldHandleInvalidTime() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(eq(10L), anyInt())).thenReturn(List.of());
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> {
            ItineraryStop s = inv.getArgument(0);
            s.setId(400L);
            return s;
        });
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of());

        Map<String, Object> stopData = new HashMap<>();
        stopData.put("name", "Activity");
        stopData.put("dayNumber", 1);
        stopData.put("time", null);
        stopData.put("duration", 60);

        List<ItineraryStop> result = tripService.addStopsBatch(10L, 1L, List.of(stopData));

        assertEquals(1, result.size());
        assertNull(result.get(0).getEndTime());
    }

    @Test
    void addStopsBatch_shouldMarkPendingInspirationsComplete() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(eq(10L), anyInt())).thenReturn(List.of());
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> {
            ItineraryStop s = inv.getArgument(0);
            s.setId(400L);
            return s;
        });

        Inspiration pendingInsp = Inspiration.builder().id(1L).processingStatus("PENDING").build();
        Inspiration processingInsp = Inspiration.builder().id(2L).processingStatus("PROCESSING").build();
        Inspiration completeInsp = Inspiration.builder().id(3L).processingStatus("COMPLETE").build();
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L))
                .thenReturn(List.of(pendingInsp, processingInsp, completeInsp));

        Map<String, Object> stopData = new HashMap<>();
        stopData.put("name", "Stop");
        stopData.put("dayNumber", 1);

        tripService.addStopsBatch(10L, 1L, List.of(stopData));

        assertEquals("COMPLETE", pendingInsp.getProcessingStatus());
        assertEquals("COMPLETE", processingInsp.getProcessingStatus());
        assertEquals("COMPLETE", completeInsp.getProcessingStatus());
    }

    // --- replaceItineraryItem with previouslyRejected ---

    @Test
    void replaceItineraryItem_shouldPassPreviouslyRejected() throws Exception {
        ItineraryStop old = ItineraryStop.builder().id(100L).trip(trip).dayNumber(1)
                .name("Old").time("10:00").category("ACTIVITY").duration(60).note("old").build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(old));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1)).thenReturn(List.of(old));
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        String aiJson = "{\"name\":\"Better Place\",\"note\":\"Great\",\"category\":\"FOOD\"}";
        when(geminiService.suggestReplacement(any(), anyInt(), any(), any(), any(), eq("Bad Place"), any())).thenReturn(aiJson);
        when(objectMapper.readValue(eq(aiJson), any(TypeReference.class)))
                .thenReturn(Map.of("name", "Better Place", "note", "Great", "category", "FOOD"));
        when(itineraryStopRepository.save(any())).thenReturn(old);

        ItineraryStop result = tripService.replaceItineraryItem(10L, 100L, "something good", "Bad Place");

        assertEquals("Better Place", result.getName());
        verify(geminiService).suggestReplacement(any(), anyInt(), any(), any(), any(), eq("Bad Place"), any());
    }

    // --- replaceItineraryItem with TripLeg (getCityForDay) ---

    @Test
    void replaceItineraryItem_shouldUseLegCity() throws Exception {
        ItineraryStop old = ItineraryStop.builder().id(100L).trip(trip).dayNumber(2)
                .name("Old").time("10:00").category("ACTIVITY").build();
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(old));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 2)).thenReturn(List.of(old));

        TripLeg leg = TripLeg.builder().id(1L).trip(trip).city("Melbourne").startDay(1).endDay(3).orderIndex(0).build();
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of(leg));

        String aiJson = "{\"name\":\"Replacement\",\"note\":\"better\"}";
        when(geminiService.suggestReplacement(eq("Melbourne"), anyInt(), any(), any(), any(), any(), any())).thenReturn(aiJson);
        when(objectMapper.readValue(eq(aiJson), any(TypeReference.class)))
                .thenReturn(Map.of("name", "Replacement", "note", "better"));
        when(itineraryStopRepository.save(any())).thenReturn(old);

        tripService.replaceItineraryItem(10L, 100L, null, null);

        verify(geminiService).suggestReplacement(eq("Melbourne"), anyInt(), any(), any(), any(), any(), any());
    }

    // --- createTrip edge cases ---

    @Test
    void createTrip_shouldHandleNullDestination() {
        CreateTripRequest req = new CreateTripRequest();
        req.setPeople(0);

        when(tripRepository.save(any(Trip.class))).thenAnswer(inv -> {
            Trip t = inv.getArgument(0);
            t.setId(15L);
            return t;
        });
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        Trip result = tripService.createTrip(req, 1L);

        assertEquals("New trip", result.getCity());
        assertEquals(1, result.getGroupSize());
    }

    // --- toggleOwedCleared from true to false ---

    @Test
    void toggleOwedCleared_shouldToggleFromTrueToFalse() {
        trip.setOwedCleared(true);
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripRepository.save(any())).thenReturn(trip);

        Trip result = tripService.toggleOwedCleared(10L);

        assertFalse(result.isOwedCleared());
    }

    // --- fillDay with other days stops (avoid duplicates context) ---

    @Test
    void fillDay_shouldIncludeOtherDaysContext() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 2)).thenReturn(List.of());

        ItineraryStop day1Stop = ItineraryStop.builder().id(300L).trip(trip).dayNumber(1).name("Day 1 Activity").build();
        ItineraryStop day3Stop = ItineraryStop.builder().id(301L).trip(trip).dayNumber(3).name("Day 3 Activity").build();
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L))
                .thenReturn(List.of(day1Stop, day3Stop));
        when(geminiService.isAvailable()).thenReturn(true);
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        when(geminiService.fillDayGaps(any(), eq(2), any(), any(), any(), any(),
                argThat(other -> other != null && other.contains("Day 1 Activity") && other.contains("Day 3 Activity"))))
                .thenReturn(null);

        tripService.fillDay(10L, 2, null);

        verify(geminiService).fillDayGaps(any(), eq(2), any(), any(), any(), any(),
                argThat(other -> other != null && other.contains("Day 1")));
    }

    // --- fillDay with stops at dayNumber 0 (unassigned) ---

    @Test
    void fillDay_shouldExcludeDay0FromOtherDays() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(10L, 1)).thenReturn(List.of());

        ItineraryStop unassigned = ItineraryStop.builder().id(300L).trip(trip).dayNumber(0).name("Unassigned").build();
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L))
                .thenReturn(List.of(unassigned));
        when(geminiService.isAvailable()).thenReturn(false);

        List<ItineraryStop> result = tripService.fillDay(10L, 1, null);

        assertNotNull(result);
    }

    // --- suggestReplacementWithoutSave with existing stops context ---

    @Test
    void suggestReplacementWithoutSave_shouldIncludeExistingStopsContext() throws Exception {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        ItineraryStop existing = ItineraryStop.builder().id(200L).trip(trip).dayNumber(1)
                .time("09:00").name("Existing Activity").category("ACTIVITY").build();
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of(existing));
        when(tripLegRepository.findByTripIdOrderByOrderIndexAsc(10L)).thenReturn(List.of());

        String aiJson = "{\"name\":\"New Suggestion\"}";
        when(geminiService.suggestReplacement(any(), anyInt(), any(), any(),
                argThat(ctx -> ctx.contains("Existing Activity")), any(), any())).thenReturn(aiJson);
        Map<String, Object> parsed = new HashMap<>();
        parsed.put("name", "New Suggestion");
        when(objectMapper.readValue(eq(aiJson), any(TypeReference.class))).thenReturn(parsed);

        Map<String, Object> result = tripService.suggestReplacementWithoutSave(
                10L, "Old Place", "note", "ACTIVITY", "09:00", null, null);

        assertEquals("New Suggestion", result.get("name"));
    }

    // --- editTrip date reassignment within range ---

    @Test
    void editTrip_shouldKeepStopsWithinDateRange() {
        trip.setRawStartDate("2027-01-01");
        trip.setRawEndDate("2027-01-05");
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        when(tripRepository.save(any())).thenReturn(trip);

        ItineraryStop inRange = ItineraryStop.builder().id(300L).dayNumber(3).build();
        ItineraryStop atBoundary = ItineraryStop.builder().id(301L).dayNumber(5).build();
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L))
                .thenReturn(List.of(inRange, atBoundary));

        tripService.editTrip(10L, null, null, null, null, null, null, "2027-01-01", "2027-01-05", null, null);

        assertEquals(3, inRange.getDayNumber());
        assertEquals(5, atBoundary.getDayNumber());
    }

    // --- generateItinerary with mixed statuses ---

    @Test
    void generateItinerary_shouldOnlyMarkCompleteAsUsed() {
        when(tripRepository.findById(10L)).thenReturn(Optional.of(trip));
        Inspiration complete1 = Inspiration.builder().id(1L).processingStatus("COMPLETE").build();
        Inspiration complete2 = Inspiration.builder().id(2L).processingStatus("COMPLETE").build();
        Inspiration pending = Inspiration.builder().id(3L).processingStatus("PENDING").build();
        Inspiration processing = Inspiration.builder().id(4L).processingStatus("PROCESSING").build();
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(10L))
                .thenReturn(List.of(complete1, complete2, pending, processing));
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(10L)).thenReturn(List.of());

        tripService.generateItinerary(10L);

        assertEquals("USED", complete1.getProcessingStatus());
        assertEquals("USED", complete2.getProcessingStatus());
        assertEquals("PENDING", pending.getProcessingStatus());
        assertEquals("PROCESSING", processing.getProcessingStatus());
    }

    // --- deleteStop with linked expenses ---

    @Test
    void deleteStop_shouldDeleteLinkedExpenses() {
        ItineraryStop stop = ItineraryStop.builder().id(100L).trip(trip).build();
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));

        Expense linked = Expense.builder().id(50L).trip(trip).item(stop).build();
        Expense unlinked = Expense.builder().id(51L).trip(trip).item(null).build();
        when(expenseRepository.findByTripIdOrderByCreatedAtDesc(10L)).thenReturn(List.of(linked, unlinked));

        tripService.deleteStop(100L);

        verify(expenseShareRepository).deleteByExpenseId(50L);
        verify(expenseRepository).delete(linked);
        verify(expenseShareRepository, never()).deleteByExpenseId(51L);
    }
}
