package com.example.demo.repository;

import com.example.demo.model.ItineraryStop;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ItineraryStopRepository extends JpaRepository<ItineraryStop, Long> {
    List<ItineraryStop> findByTripIdAndDayNumberOrderByOrderIndex(Long tripId, int dayNumber);
    List<ItineraryStop> findByTripIdOrderByDayNumberAscOrderIndexAsc(Long tripId);
    void deleteByTripId(Long tripId);
}
