package com.example.demo.repository;

import com.example.demo.model.ItineraryStop;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import java.util.List;

public interface ItineraryStopRepository extends JpaRepository<ItineraryStop, Long> {
    List<ItineraryStop> findByTripIdAndDayNumberOrderByOrderIndex(Long tripId, int dayNumber);
    List<ItineraryStop> findByTripIdOrderByDayNumberAscOrderIndexAsc(Long tripId);
    void deleteByTripId(Long tripId);

    @Modifying
    @Query("UPDATE ItineraryStop s SET s.inspiration = null WHERE s.inspiration.id = :inspirationId")
    void clearInspirationReference(Long inspirationId);
}
