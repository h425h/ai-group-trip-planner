package com.example.demo.service;

import com.example.demo.model.Trip;
import com.example.demo.model.TripMember;
import com.example.demo.model.UploadedMedia;
import com.example.demo.model.User;
import com.example.demo.repository.TripMemberRepository;
import com.example.demo.repository.UploadedMediaRepository;
import com.example.demo.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UploadedMediaAccessTest {
    @Mock UploadedMediaRepository assets;
    @Mock TripMemberRepository members;
    @Mock UserRepository users;
    @InjectMocks UploadedMediaAccess access;

    @Test
    void anonymousUsersNeverReceiveStoredUploads() {
        assertTrue(access.allowed("example.png", null).isEmpty());
        verifyNoInteractions(assets, members, users);
    }

    @Test
    void onlyCurrentTripMembersCanViewTripMedia() {
        String file = "trip-photo.png";
        when(assets.findById(file)).thenReturn(Optional.of(new UploadedMedia(file, 3L, 9L, "image/png")));
        when(members.existsByTripIdAndUserId(9L, 2L)).thenReturn(true);
        assertTrue(access.allowed(file, 2L).isPresent());
        assertTrue(access.allowed(file, 4L).isEmpty());
        // The original uploader loses access if removed from the trip.
        assertTrue(access.allowed(file, 3L).isEmpty());
    }

    @Test
    void unregisteredLegacyUploadsAreNotPubliclyAccessible() {
        when(assets.findById("old-photo.png")).thenReturn(Optional.empty());
        assertTrue(access.allowed("old-photo.png", 8L).isEmpty());
    }

    @Test
    void privateUnattachedUploadRemainsOwnerOnly() {
        String file = "draft.png";
        when(assets.findById(file)).thenReturn(Optional.of(new UploadedMedia(file, 7L, null, "image/png")));
        assertTrue(access.allowed(file, 7L).isPresent());
        assertTrue(access.allowed(file, 8L).isEmpty());
    }

    @Test
    void profilePictureCanBeSeenByAnotherTripMember() {
        String file = "avatar.png";
        when(assets.findById(file)).thenReturn(Optional.of(new UploadedMedia(file, 7L, null, "image/png")));
        User owner = new User();
        owner.setId(7L);
        owner.setProfilePicture("/uploads/avatar.png");
        when(users.findById(7L)).thenReturn(Optional.of(owner));
        Trip trip = new Trip();
        trip.setId(9L);
        TripMember membership = new TripMember();
        membership.setTrip(trip);
        when(members.findByUserId(7L)).thenReturn(java.util.List.of(membership));
        when(members.existsByTripIdAndUserId(9L, 8L)).thenReturn(true);
        assertTrue(access.allowed(file, 8L).isPresent());
    }
}
