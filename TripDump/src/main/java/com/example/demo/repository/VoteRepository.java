package com.example.demo.repository;

import com.example.demo.model.Vote;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface VoteRepository extends JpaRepository<Vote, Long> {
    List<Vote> findByItemId(Long itemId);
    Optional<Vote> findByItemIdAndUserId(Long itemId, Long userId);
    boolean existsByItemIdAndUserId(Long itemId, Long userId);
    int countByItemId(Long itemId);
    void deleteByItemId(Long itemId);
    void deleteByUserId(Long userId);
    List<Vote> findByItemIdIn(List<Long> itemIds);
}
