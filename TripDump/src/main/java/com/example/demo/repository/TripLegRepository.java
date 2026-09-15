package com.example.demo.repository;

import com.example.demo.model.TripLeg;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface TripLegRepository extends JpaRepository<TripLeg, Long> {
    List<TripLeg> findByTripIdOrderByOrderIndexAsc(Long tripId);
    void deleteByTripId(Long tripId);
}
