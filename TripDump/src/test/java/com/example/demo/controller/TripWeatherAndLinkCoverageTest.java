package com.example.demo.controller;

import com.example.demo.dto.TripDetailResponse;
import com.example.demo.model.Trip;
import com.example.demo.service.*;
import com.example.demo.repository.*;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;

import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Stable, offline tests for weather aggregation and link metadata parsing. */
@ExtendWith(MockitoExtension.class)
class TripWeatherAndLinkCoverageTest {
    @Mock TripService trips;
    @Mock DayQuickActionService quick;
    @Mock VoteService votes;
    @Mock ExpenseService expenses;
    @Mock MembershipService memberships;
    @Mock CalendarService calendar;
    @Mock GeminiService ai;
    @Mock NotificationService notices;
    @Mock ChatMessageRepository chat;
    @Mock UserRepository users;
    @Mock InvitationRepository invitations;
    @Mock TripMemberRepository members;
    @InjectMocks TripController controller;

    private HttpSession signedIn() {
        HttpSession session = mock(HttpSession.class);
        when(session.getAttribute("userId")).thenReturn(42L);
        return session;
    }

    @SuppressWarnings("unchecked")
    private static HttpResponse<String> httpResponse(String body) {
        HttpResponse<String> result = mock(HttpResponse.class);
        when(result.body()).thenReturn(body);
        return result;
    }

    private void prepareTrip(LocalDate start, LocalDate end) {
        Trip trip = Trip.builder().id(5L).city("Sydney").country("Australia")
                .rawStartDate(start == null ? null : start.toString())
                .rawEndDate(end == null ? null : end.toString()).build();
        when(trips.getTripDetail(5L, 42L)).thenReturn(TripDetailResponse.builder().trip(trip).build());
    }

    @Test void weatherAggregatesHistoricalAndForecastDaysWithNullValues() throws Exception {
        LocalDate today = LocalDate.now();
        LocalDate past = today.minusDays(2);
        LocalDate future = today.plusDays(2);
        prepareTrip(past, future);
        HttpClient http = mock(HttpClient.class);
        String geocode = "{\"results\":[{\"latitude\":-33.86,\"longitude\":151.21}]}";
        String history = "{\"daily\":{\"time\":[\"" + past + "\"],"
                + "\"temperature_2m_max\":[22.5],\"temperature_2m_min\":[null],\"weather_code\":[2]}}";
        String forecast = "{\"daily\":{\"time\":[\"" + today + "\",\"" + future + "\"],"
                + "\"temperature_2m_max\":[25.5,null],\"temperature_2m_min\":[15.0,12.0],"
                + "\"precipitation_probability_max\":[50,null],\"weathercode\":[null,3]}}";
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenAnswer(inv -> {
                    String uri = ((HttpRequest) inv.getArgument(0)).uri().toString();
                    if (uri.contains("geocoding-api")) return httpResponse(geocode);
                    if (uri.contains("archive-api")) return httpResponse(history);
                    if (uri.contains("api.open-meteo.com")) return httpResponse(forecast);
                    throw new AssertionError("Unexpected URL: " + uri);
                });
        try (MockedStatic<HttpClient> factory = mockStatic(HttpClient.class)) {
            factory.when(HttpClient::newHttpClient).thenReturn(http);
            var response = controller.getWeather(5L, signedIn());
            assertEquals(200, response.getStatusCode().value());
            Map<?, ?> data = (Map<?, ?>) response.getBody();
            assertEquals(Boolean.TRUE, data.get("available"));
            Map<?, ?> daily = (Map<?, ?>) data.get("daily");
            assertEquals(List.of(past.toString(), today.toString(), future.toString()), daily.get("time"));
            assertEquals(List.of(0.0, 15.0, 12.0), daily.get("temperature_2m_min"));
            assertEquals(List.of(0, 50, 0), daily.get("precipitation_probability_max"));
            verify(http, times(3)).send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        }
    }

    @Test void weatherExplainsMissingGeocodeAndBadRemoteData() throws Exception {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        prepareTrip(tomorrow, tomorrow.plusDays(1));
        HttpClient http = mock(HttpClient.class);
        HttpResponse<String> noGeocode = httpResponse("{\"results\":[]}");
        HttpResponse<String> malformed = httpResponse("invalid-json");
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(noGeocode, malformed);
        try (MockedStatic<HttpClient> factory = mockStatic(HttpClient.class)) {
            factory.when(HttpClient::newHttpClient).thenReturn(http);
            Map<?, ?> missing = (Map<?, ?>) controller.getWeather(5L, signedIn()).getBody();
            assertEquals(false, missing.get("available"));
            assertEquals("Could not find location", missing.get("reason"));
            Map<?, ?> bad = (Map<?, ?>) controller.getWeather(5L, signedIn()).getBody();
            assertEquals(false, bad.get("available"));
            assertEquals("Weather data unavailable", bad.get("reason"));
        }
    }

    @Test void scrapedPageUsesDescriptionAndTruncatesLargeBody() throws Exception {
        String address = "https://example.invalid/trip-guide";
        Document html = Jsoup.parse("<html><head><title>Trip guide</title>"
                + "<meta name='description' content='Local highlights'></head><body>"
                + "Museum ".repeat(200) + "</body></html>");
        Connection conn = mock(Connection.class);
        when(conn.userAgent(anyString())).thenReturn(conn);
        when(conn.timeout(8000)).thenReturn(conn);
        when(conn.get()).thenReturn(html);
        try (MockedStatic<Jsoup> factory = mockStatic(Jsoup.class)) {
            factory.when(() -> Jsoup.connect(address)).thenReturn(conn);
            var response = controller.scrapeLink(Map.of("url", address));
            assertEquals(200, response.getStatusCode().value());
            Map<?, ?> body = (Map<?, ?>) response.getBody();
            assertEquals("Trip guide", body.get("title"));
            assertEquals("Local highlights", body.get("description"));
            assertEquals(1000, ((String) body.get("text")).length());
        }
    }

    @Test void scrapedPageFallsBackToOpenGraphAndHandlesFetchFailures() throws Exception {
        String address = "https://example.invalid/info";
        Document html = Jsoup.parse("<html><head><title>Visit Sydney</title>"
                + "<meta property='og:description' content='Places to see'></head><body>Harbour</body></html>");
        Connection conn = mock(Connection.class);
        when(conn.userAgent(anyString())).thenReturn(conn);
        when(conn.timeout(8000)).thenReturn(conn);
        when(conn.get()).thenReturn(html).thenThrow(new java.io.IOException("offline"));
        try (MockedStatic<Jsoup> factory = mockStatic(Jsoup.class)) {
            factory.when(() -> Jsoup.connect(address)).thenReturn(conn);
            assertEquals(400, controller.scrapeLink(Map.of("url", " ")).getStatusCode().value());
            Map<?, ?> info = (Map<?, ?>) controller.scrapeLink(Map.of("url", address)).getBody();
            assertEquals("Places to see", info.get("description"));
            Map<?, ?> failed = (Map<?, ?>) controller.scrapeLink(Map.of("url", address)).getBody();
            assertEquals("Could not fetch page", failed.get("error"));
        }
    }
}
