package com.example.demo.controller;

import com.example.demo.service.DestinationService;
import com.example.demo.service.TripExperienceService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

@RestController
@RequiredArgsConstructor
public class TripExperienceController {
    private final DestinationService destinations;
    private final TripExperienceService experiences;

    @GetMapping("/api/destinations")
    public DestinationService.Catalog destinations() { return destinations.catalog(); }

    @PostMapping("/api/trips/{id}/starter-pack")
    public ResponseEntity<?> starterPack(@PathVariable Long id, @RequestBody TripExperienceService.StarterPackRequest request, HttpSession session) {
        try {
            return ResponseEntity.ok(experiences.addStarterPack(id, (Long) session.getAttribute("userId"), request));
        } catch (ResponseStatusException e) {
            return ResponseEntity.status(e.getStatusCode()).body(Map.of("error", e.getReason() == null ? "Could not add these places." : e.getReason()));
        }
    }
}
