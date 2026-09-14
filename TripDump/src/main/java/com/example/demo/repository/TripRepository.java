package com.example.demo.repository;

import com.example.demo.model.Trip;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import java.util.List;

public interface TripRepository extends JpaRepository<Trip, Long> {

    @Query("SELECT t FROM Trip t JOIN TripMember m ON m.trip = t WHERE m.user.id = :userId ORDER BY t.createdAt DESC")
    List<Trip> findTripsByUserId(Long userId);
}
