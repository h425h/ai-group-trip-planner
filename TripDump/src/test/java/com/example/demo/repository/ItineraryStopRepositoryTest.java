package com.example.demo.repository;

import com.example.demo.model.Inspiration;
import com.example.demo.model.ItineraryStop;
import com.example.demo.model.Trip;
import com.example.demo.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
class ItineraryStopRepositoryTest {

    @Autowired private TestEntityManager em;
    @Autowired private ItineraryStopRepository itineraryStopRepository;

    private Trip createTrip(String city) {
        return em.persistAndFlush(Trip.builder().city(city).title(city + " trip").build());
    }

    @Test
    void findByTripIdAndDayNumber_shouldReturnOrderedStops() {
        Trip trip = createTrip("Tokyo");
        em.persistAndFlush(ItineraryStop.builder().trip(trip).dayNumber(1).orderIndex(1).name("Lunch").build());
        em.persistAndFlush(ItineraryStop.builder().trip(trip).dayNumber(1).orderIndex(0).name("Temple").build());
        em.persistAndFlush(ItineraryStop.builder().trip(trip).dayNumber(2).orderIndex(0).name("Museum").build());

        List<ItineraryStop> day1 = itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(trip.getId(), 1);

        assertEquals(2, day1.size());
        assertEquals("Temple", day1.get(0).getName());
        assertEquals("Lunch", day1.get(1).getName());
    }

    @Test
    void findByTripIdAndDayNumber_shouldReturnEmpty_whenNoneForDay() {
        Trip trip = createTrip("Tokyo");
        em.persistAndFlush(ItineraryStop.builder().trip(trip).dayNumber(1).orderIndex(0).name("Temple").build());

        List<ItineraryStop> day2 = itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(trip.getId(), 2);
        assertTrue(day2.isEmpty());
    }

    @Test
    void findByTripIdOrdered_shouldReturnAllStopsSorted() {
        Trip trip = createTrip("Tokyo");
        em.persistAndFlush(ItineraryStop.builder().trip(trip).dayNumber(2).orderIndex(0).name("Museum").build());
        em.persistAndFlush(ItineraryStop.builder().trip(trip).dayNumber(1).orderIndex(1).name("Lunch").build());
        em.persistAndFlush(ItineraryStop.builder().trip(trip).dayNumber(1).orderIndex(0).name("Temple").build());

        List<ItineraryStop> all = itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(trip.getId());

        assertEquals(3, all.size());
        assertEquals("Temple", all.get(0).getName());
        assertEquals("Lunch", all.get(1).getName());
        assertEquals("Museum", all.get(2).getName());
    }

    @Test
    void deleteByTripId_shouldRemoveAllStopsForTrip() {
        Trip t1 = createTrip("Tokyo");
        Trip t2 = createTrip("Paris");
        em.persistAndFlush(ItineraryStop.builder().trip(t1).dayNumber(1).orderIndex(0).name("Temple").build());
        em.persistAndFlush(ItineraryStop.builder().trip(t1).dayNumber(1).orderIndex(1).name("Lunch").build());
        em.persistAndFlush(ItineraryStop.builder().trip(t2).dayNumber(1).orderIndex(0).name("Eiffel").build());

        itineraryStopRepository.deleteByTripId(t1.getId());
        em.flush();

        assertTrue(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(t1.getId()).isEmpty());
        assertEquals(1, itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(t2.getId()).size());
    }

    @Test
    void clearInspirationReference_shouldNullifyInspiration() {
        Trip trip = createTrip("Tokyo");
        User user = em.persistAndFlush(User.builder().name("Alice").email("alice@test.com").password("hash").build());
        Inspiration insp = em.persistAndFlush(Inspiration.builder()
                .trip(trip).addedBy(user).type("TEXT").content("sushi").build());
        ItineraryStop stop = em.persistAndFlush(ItineraryStop.builder()
                .trip(trip).dayNumber(1).orderIndex(0).name("Sushi Place").inspiration(insp).build());

        itineraryStopRepository.clearInspirationReference(insp.getId());
        em.flush();
        em.clear();

        ItineraryStop reloaded = em.find(ItineraryStop.class, stop.getId());
        assertNull(reloaded.getInspiration());
    }
}
