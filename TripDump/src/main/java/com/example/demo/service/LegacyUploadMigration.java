package com.example.demo.service;

import com.example.demo.repository.InspirationRepository;
import com.example.demo.repository.TripMemberRepository;
import com.example.demo.repository.TripRepository;
import com.example.demo.repository.UploadedMediaRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.model.UploadedMedia;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

/** One-time compatibility for media saved before upload ownership was introduced.
 * Only imports files already referenced by an existing trip, inspiration or profile.
 * Unreferenced orphan files remain inaccessible until reuploaded.
 */
@Component
@RequiredArgsConstructor
public class LegacyUploadMigration {
    private static final Path DIRECTORY = Paths.get("uploads").toAbsolutePath().normalize();
    private static final Map<String, String> TYPES = Map.ofEntries(
            Map.entry("jpg", "image/jpeg"), Map.entry("jpeg", "image/jpeg"),
            Map.entry("png", "image/png"), Map.entry("gif", "image/gif"),
            Map.entry("webp", "image/webp"), Map.entry("webm", "audio/webm"),
            Map.entry("ogg", "audio/ogg"), Map.entry("mp3", "audio/mpeg"),
            Map.entry("wav", "audio/wav"), Map.entry("m4a", "audio/mp4")
    );

    private final UploadedMediaRepository media;
    private final InspirationRepository inspirations;
    private final TripRepository trips;
    private final UserRepository users;
    private final TripMemberRepository members;

    @EventListener(ApplicationReadyEvent.class)
    public void importExistingReferences() {
        for (var insp : inspirations.findAll()) {
            if ("IMAGE".equals(insp.getType()) || "VOICE".equals(insp.getType())) {
                Long userId = insp.getAddedBy() == null ? null : insp.getAddedBy().getId();
                if (userId == null) userId = owner(insp.getTrip().getId());
                register(insp.getContent(), userId, insp.getTrip().getId());
            }
        }
        for (var trip : trips.findAll()) {
            register(trip.getImageUrl(), owner(trip.getId()), trip.getId());
        }
        for (var user : users.findAll()) {
            register(user.getProfilePicture(), user.getId(), null);
        }
    }

    private Long owner(Long tripId) {
        return members.findByTripId(tripId).stream().filter(m -> "OWNER".equals(m.getRole()))
                .map(m -> m.getUser() == null ? null : m.getUser().getId())
                .filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    private void register(String url, Long uploaderId, Long tripId) {
        if (uploaderId == null || url == null || !url.matches("/uploads/[a-f0-9-]{36}\\.[a-z0-9]{2,5}")) return;
        String filename = url.substring("/uploads/".length());
        if (media.existsById(filename)) return;
        String extension = filename.substring(filename.lastIndexOf('.') + 1);
        String mime = TYPES.get(extension);
        if (mime == null) return;
        Path path = DIRECTORY.resolve(filename);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) return;
        media.save(new UploadedMedia(filename, uploaderId, tripId, mime));
    }
}
