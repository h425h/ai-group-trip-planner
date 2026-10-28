package com.example.demo.repository;

import com.example.demo.model.Vote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import java.util.*;



public interface VoteRepository extends JpaRepository<Vote, Long> {
    Optional<Vote> findByItemIdAndUserId(Long itemId, Long userId);
    int countByItemId(Long itemId);
    void deleteByItemId(Long itemId);
    void deleteByUserId(Long userId);
    List<Vote> findByItemIdIn(List<Long> itemIds);

    @Modifying
    @Query("DELETE FROM Vote v WHERE v.user.id = :userId AND v.item.id IN (SELECT s.id FROM ItineraryStop s WHERE s.trip.id = :tripId)")
    void deleteByUserIdAndTripId(Long userId, Long tripId);

    @Modifying
    @Query("DELETE FROM Vote v WHERE v.item.id IN (SELECT s.id FROM ItineraryStop s WHERE s.trip.id = :tripId)")
    void deleteByTripId(Long tripId);
}
