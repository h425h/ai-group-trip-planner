package com.example.demo.config;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import com.example.demo.service.DestinationService;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Checks that fresh demo installations seed only once and preserve user-selected covers. */
class BootstrapCoverageTest {
    @Test void freshDemoDatabaseSeedsAccountsTripsMembershipsAndIdeas() {
        UserRepository users = mock(UserRepository.class);
        TripRepository trips = mock(TripRepository.class);
        TripMemberRepository members = mock(TripMemberRepository.class);
        InspirationRepository inspirations = mock(InspirationRepository.class);
        BudgetItemRepository budgets = mock(BudgetItemRepository.class);
        BCryptPasswordEncoder encoder = mock(BCryptPasswordEncoder.class);
        when(encoder.encode("Demo1234")).thenReturn("encoded");
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        when(trips.save(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));
        new DataInitializer(users, trips, members, inspirations, budgets, encoder).run();
        verify(users, times(3)).save(argThat(u -> "encoded".equals(u.getPassword()) && u.isEmailVerified()));
        verify(trips, times(3)).save(any(Trip.class));
        verify(members, times(7)).save(any(TripMember.class));
        verify(inspirations, times(3)).save(any(Inspiration.class));
        verify(budgets, times(3)).save(any(BudgetItem.class));
    }

    @Test void existingUsersPreventDemoReseeding() {
        UserRepository users = mock(UserRepository.class);
        TripRepository trips = mock(TripRepository.class);
        when(users.count()).thenReturn(1L);
        new DataInitializer(users, trips, mock(TripMemberRepository.class),
                mock(InspirationRepository.class), mock(BudgetItemRepository.class),
                mock(BCryptPasswordEncoder.class)).run();
        verifyNoInteractions(trips);
        verify(users, never()).save(any());
    }

    @Test void sampleCalendarSeedsActivitiesOnlyOnUndatedOwnedTrips() {
        TripRepository trips = mock(TripRepository.class);
        UserRepository users = mock(UserRepository.class);
        TripMemberRepository members = mock(TripMemberRepository.class);
        ItineraryStopRepository stops = mock(ItineraryStopRepository.class);
        User owner = User.builder().id(42L).email("abdul@example.com").build();
        Trip tokyo = Trip.builder().id(1L).city("Tokyo").build();
        Trip athens = Trip.builder().id(2L).city("Athens").build();
        Trip alreadyScheduled = Trip.builder().id(3L).city("Adelaide").rawStartDate("2026-11-01").build();
        when(users.findByEmail("abdul@example.com")).thenReturn(Optional.of(owner));
        when(members.findByUserId(42L)).thenReturn(List.of(
                TripMember.builder().role("OWNER").trip(tokyo).build(),
                TripMember.builder().role("OWNER").trip(athens).build(),
                TripMember.builder().role("OWNER").trip(alreadyScheduled).build()));
        new DemoCalendarInitializer(trips, users, members, stops).run();
        assertNotNull(tokyo.getRawStartDate());
        assertNotNull(tokyo.getRawEndDate());
        assertNotNull(athens.getRawStartDate());
        assertEquals("2026-11-01", alreadyScheduled.getRawStartDate());
        verify(stops, times(8)).save(any(ItineraryStop.class));
        verify(trips, times(2)).save(any(Trip.class));
    }

    @Test void missingDemoAccountDoesNotModifyCalendarData() {
        TripRepository trips = mock(TripRepository.class);
        UserRepository users = mock(UserRepository.class);
        new DemoCalendarInitializer(trips, users, mock(TripMemberRepository.class),
                mock(ItineraryStopRepository.class)).run();
        verifyNoInteractions(trips);
    }

    @Test void oldStockImagesAreUpdatedButCustomCoversPreserved() {
        TripRepository trips = mock(TripRepository.class);
        DestinationService destinations = mock(DestinationService.class);
        var photo = new DestinationService.Photo("https://example.org/sydney.jpg", "https://source.example", "Author", "CC", null);
        var city = new DestinationService.City("sydney", "Sydney", "AU", "Australia", List.of(), null,
                null, null, null, photo, List.of());
        Trip legacy = Trip.builder().id(1L).city("Sydney").country("Australia")
                .imageUrl("https://images.unsplash.com/photo-1540959733332-eab4deabeeaf?x=1").build();
        Trip chosen = Trip.builder().id(2L).city("Sydney").country("Australia")
                .imageUrl("https://private.example/cover.jpg").build();
        when(trips.findAll()).thenReturn(List.of(legacy, chosen));
        when(destinations.findCity("Sydney", "Australia")).thenReturn(Optional.of(city));
        new DestinationCoverInitializer(trips, destinations).run();
        assertEquals(photo.url(), legacy.getImageUrl());
        assertEquals("CC", legacy.getCoverLicense());
        assertEquals("https://private.example/cover.jpg", chosen.getImageUrl());
        verify(trips).save(legacy);
        verify(trips, never()).save(chosen);
    }
}
