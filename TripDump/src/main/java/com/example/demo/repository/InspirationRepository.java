package com.example.demo.repository;

import com.example.demo.model.Inspiration;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface InspirationRepository extends JpaRepository<Inspiration, Long> {
    List<Inspiration> findByTripIdOrderByCreatedAtDesc(Long tripId);
    long countByTripId(Long tripId);
    void deleteByAddedById(Long userId);
}
