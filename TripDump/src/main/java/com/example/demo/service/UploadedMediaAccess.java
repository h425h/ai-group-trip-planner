package com.example.demo.service;

import com.example.demo.model.UploadedMedia;
import com.example.demo.repository.TripMemberRepository;
import com.example.demo.repository.UploadedMediaRepository;
import com.example.demo.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;

/** Check access when downloading stored media. Never use a public static resource handler. */
@Service
@RequiredArgsConstructor
public class UploadedMediaAccess {
    private final UploadedMediaRepository media;
    private final TripMemberRepository members;
    private final UserRepository users;

    public boolean belongsToTrip(String url, Long tripId) {
        if (url == null || !url.startsWith("/uploads/")) return false;
        return media.findById(url.substring("/uploads/".length()))
                .map(asset -> tripId.equals(asset.getTripId()))
                .orElse(false);
    }

    public Optional<UploadedMedia> allowed(String filename, Long viewerId) {
        if (viewerId == null) return Optional.empty();
        return media.findById(filename).filter(asset -> {
            if (asset.getTripId() != null) {
                return members.existsByTripIdAndUserId(asset.getTripId(), viewerId);
            }
            if (asset.getUploadedBy().equals(viewerId)) return true;
            // An account avatar can be displayed to people sharing a trip with its owner.
            String url = "/uploads/" + filename;
            return users.findById(asset.getUploadedBy())
                    .filter(user -> url.equals(user.getProfilePicture()))
                    .map(user -> members.findByUserId(user.getId()).stream()
                            .anyMatch(m -> members.existsByTripIdAndUserId(m.getTrip().getId(), viewerId)))
                    .orElse(false);
        });
    }
}
