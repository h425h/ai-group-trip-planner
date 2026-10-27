package com.example.demo.integration;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import com.example.demo.service.EmailService;
import com.example.demo.service.GeminiService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TripFlowIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private TripRepository tripRepository;
    @Autowired private TripMemberRepository tripMemberRepository;
    @Autowired private ItineraryStopRepository itineraryStopRepository;

    private final ObjectMapper om = new ObjectMapper();

    @MockitoBean private GeminiService geminiService;
    @MockitoBean private EmailService emailService;

    private User testUser;
    private MockHttpSession session;

    @BeforeEach
    void setUp() {
        when(geminiService.isAvailable()).thenReturn(false);
        when(geminiService.getProvider()).thenReturn("none");

        testUser = userRepository.save(User.builder()
                .name("IntegrationUser").email("it@test.com")
                .password("hashed").emailVerified(true).build());

        session = new MockHttpSession();
        session.setAttribute("userId", testUser.getId());
    }

    @Test
    void fullTripLifecycle_createEditProposeListDeleteAndAuthChecks() throws Exception {
        // Unauthenticated requests should be rejected
        mockMvc.perform(get("/api/trips"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/trips")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destination\":\"Tokyo\"}"))
                .andExpect(status().isUnauthorized());

        // Create trip
        MvcResult createResult = mockMvc.perform(post("/api/trips").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destination\":\"Sydney, Australia\",\"people\":3,\"budget\":\"$2000\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.city").value("Sydney"))
                .andReturn();

        String body = createResult.getResponse().getContentAsString();
        Long tripId = Long.parseLong(body.replaceAll(".*\"id\":(\\d+).*", "$1"));

        // Read trip detail
        mockMvc.perform(get("/api/trips/" + tripId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trip.city").value("Sydney"));

        // Edit trip
        mockMvc.perform(put("/api/trips/" + tripId).session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"New Title\",\"budget\":\"$3000\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("New Title"));

        // Propose activity (FR10: manual proposal attributes)
        MvcResult proposeResult = mockMvc.perform(post("/api/trips/" + tripId + "/itinerary/propose").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":\"1\",\"name\":\"Opera House\",\"time\":\"09:00\",\"category\":\"ACTIVITY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Opera House"))
                .andReturn();

        JsonNode stopJson = om.readTree(proposeResult.getResponse().getContentAsString());
        long stopId = stopJson.get("id").longValue();

        ItineraryStop savedStop = itineraryStopRepository.findById(stopId).orElseThrow();
        assertThat(savedStop.getCreatedBy().getId()).isEqualTo(testUser.getId());
        assertThat(savedStop.getSource()).isEqualTo("MANUAL");
        assertThat(savedStop.getStatus()).isEqualTo("PROPOSED");

        // List trips
        mockMvc.perform(get("/api/trips").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].city").value("Sydney"));

        // Non-member cannot access the trip
        Trip anotherTrip = tripRepository.save(Trip.builder().city("Paris").title("Paris trip").build());
        User other = userRepository.save(User.builder()
                .name("Other").email("other@test.com").password("hash").build());
        tripMemberRepository.save(TripMember.builder().trip(anotherTrip).user(other).role("OWNER").build());

        mockMvc.perform(get("/api/trips/" + anotherTrip.getId()).session(session))
                .andExpect(status().isForbidden());

        // Delete trip
        mockMvc.perform(delete("/api/trips/" + tripId).session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Trip deleted"));
    }
}
