package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Validates import-only ownership migration and refuses invalid or non-existent paths. */
class LegacyUploadMigrationBranchMatrixTest {
    private final UploadedMediaRepository media = mock(UploadedMediaRepository.class);
    private final InspirationRepository inspirations = mock(InspirationRepository.class);
    private final TripRepository trips = mock(TripRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final TripMemberRepository members = mock(TripMemberRepository.class);
    private final LegacyUploadMigration migration = new LegacyUploadMigration(media, inspirations, trips, users, members);

    private static String name(String extension) { return UUID.randomUUID().toString() + "." + extension; }
    private void register(String url, Long userId, Long tripId) {
        ReflectionTestUtils.invokeMethod(migration, "register", url, userId, tripId);
    }

    @Test void onlyActualReferencedFilesWithRecognizedMimeTypesAreImported() throws Exception {
        Path uploads = Files.createDirectories(Path.of("uploads"));
        String image = name("png"), audio = name("mp3"), unsupported = name("txt");
        Path imagePath = uploads.resolve(image), audioPath = uploads.resolve(audio), badPath = uploads.resolve(unsupported);
        try {
            Files.write(imagePath, new byte[]{1,2,3});
            Files.write(audioPath, new byte[]{4,5,6});
            Files.write(badPath, new byte[]{7});
            register("/uploads/" + image, 9L, 2L);
            register("/uploads/" + audio, 9L, null);
            register("/uploads/" + unsupported, 9L, 2L);
            register("/uploads/" + name("gif"), 9L, 2L);
            register("/uploads/not-valid.png", 9L, 2L);
            register("/uploads/../../etc/passwd", 9L, 2L);
            register("/uploads/" + image, null, 2L);
            register(null, 9L, 2L);
            when(media.existsById(image)).thenReturn(true);
            register("/uploads/" + image, 9L, 2L);
            verify(media, times(2)).save(any(UploadedMedia.class));
            verify(media).save(argThat(m -> m.getFilename().equals(image) && m.getUploadedBy().equals(9L)
                    && m.getTripId().equals(2L) && m.getContentType().equals("image/png")));
            verify(media).save(argThat(m -> m.getFilename().equals(audio) && m.getContentType().equals("audio/mpeg")));
        } finally {
            Files.deleteIfExists(imagePath); Files.deleteIfExists(audioPath); Files.deleteIfExists(badPath);
        }
    }

    @Test void migrationUsesOwnersForOldTripAssetsAndDirectUploadersForProfileAssets() throws Exception {
        Path uploads = Files.createDirectories(Path.of("uploads"));
        String image = name("jpg"); Path path = uploads.resolve(image);
        Files.write(path, new byte[]{1,2,3});
        Trip trip = Trip.builder().id(2L).imageUrl("/uploads/"+image).build();
        User owner = User.builder().id(9L).profilePicture("/uploads/"+image).build();
        User viewer = User.builder().id(10L).build();
        Inspiration photo = Inspiration.builder().type("IMAGE").trip(trip).content("/uploads/"+image).build();
        Inspiration voice = Inspiration.builder().type("VOICE").trip(trip).content("/uploads/"+image).addedBy(owner).build();
        Inspiration text = Inspiration.builder().type("TEXT").trip(trip).content("not uploaded").build();
        when(inspirations.findAll()).thenReturn(List.of(photo, voice, text));
        when(trips.findAll()).thenReturn(List.of(trip));
        when(users.findAll()).thenReturn(List.of(owner));
        when(members.findByTripId(2L)).thenReturn(List.of(
                TripMember.builder().role("VIEWER").user(viewer).build(),
                TripMember.builder().role("OWNER").user(owner).build()));
        try {
            migration.importExistingReferences();
            verify(media, times(4)).save(any(UploadedMedia.class));
            assertEquals(Long.valueOf(9L), ReflectionTestUtils.invokeMethod(migration, "owner", 2L));
            when(members.findByTripId(2L)).thenReturn(List.of(TripMember.builder().role("OWNER").build()));
            assertNull(ReflectionTestUtils.invokeMethod(migration, "owner", 2L));
            when(members.findByTripId(2L)).thenReturn(List.of(TripMember.builder().role("VIEWER").user(viewer).build()));
            assertNull(ReflectionTestUtils.invokeMethod(migration, "owner", 2L));
        } finally { Files.deleteIfExists(path); }
    }
}
