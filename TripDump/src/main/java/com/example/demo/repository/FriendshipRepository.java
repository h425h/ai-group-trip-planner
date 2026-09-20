package com.example.demo.repository;

import com.example.demo.model.Friendship;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;

public interface FriendshipRepository extends JpaRepository<Friendship, Long> {

    @Query("SELECT f FROM Friendship f WHERE f.status = 'ACCEPTED' AND (f.sender.id = :uid OR f.receiver.id = :uid)")
    List<Friendship> findAcceptedFriendships(@Param("uid") Long userId);

    @Query("SELECT f FROM Friendship f WHERE f.status = 'PENDING' AND f.receiver.id = :uid")
    List<Friendship> findPendingReceived(@Param("uid") Long userId);

    @Query("SELECT f FROM Friendship f WHERE f.status = 'PENDING' AND f.sender.id = :uid")
    List<Friendship> findPendingSent(@Param("uid") Long userId);

    @Query("SELECT f FROM Friendship f WHERE (f.sender.id = :a AND f.receiver.id = :b) OR (f.sender.id = :b AND f.receiver.id = :a)")
    Optional<Friendship> findBetween(@Param("a") Long userA, @Param("b") Long userB);
}
