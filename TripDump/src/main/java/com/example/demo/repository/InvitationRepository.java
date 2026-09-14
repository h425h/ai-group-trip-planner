package com.example.demo.repository;

import com.example.demo.model.Invitation;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface InvitationRepository extends JpaRepository<Invitation, Long> {
    List<Invitation> findByTripId(Long tripId);
    List<Invitation> findByEmail(String email);
}
