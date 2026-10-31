package com.example.demo.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Ownership metadata for files stored outside the public static resources. */
@Entity
@Table(name = "uploaded_media")
@Getter
@Setter
@NoArgsConstructor
public class UploadedMedia {
    @Id
    @Column(length = 80)
    private String filename;

    @Column(nullable = false)
    private Long uploadedBy;

    /** Null only for account-level uploads (such as a profile photo). */
    private Long tripId;

    @Column(nullable = false, length = 64)
    private String contentType;

    public UploadedMedia(String filename, Long uploadedBy, Long tripId, String contentType) {
        this.filename = filename;
        this.uploadedBy = uploadedBy;
        this.tripId = tripId;
        this.contentType = contentType;
    }
}
