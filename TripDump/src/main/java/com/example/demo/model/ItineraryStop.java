package com.example.demo.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "itinerary_stop")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ItineraryStop {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "trip_id", nullable = false)
    private Trip trip;

    private int dayNumber;

    private int orderIndex;

    private String time;

    private Integer duration;

    private String endTime;

    private String name;

    private String location;

    private String note;

    @Builder.Default
    private String category = "ACTIVITY";

    @Builder.Default
    private String source = "AI";

    private String aiReason;

    private Double estimatedCostPerPerson;

    private Double latitude;
    private Double longitude;

    @Column(length = 2048)
    private String imageUrl;

    /** Stable catalog identity used to make repeated starter-pack requests idempotent. */
    private String destinationAttractionId;

    @Builder.Default
    private String status = "PROPOSED";

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private User createdBy;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "inspiration_id")
    private Inspiration inspiration;

    /** Read-only provenance identifier; the Inspiration entity itself stays excluded from JSON. */
    public Long getSourceInspirationId() {
        return inspiration == null ? null : inspiration.getId();
    }

    @Transient
    private int voteCount;

    @Transient
    private boolean votedByCurrentUser;
}
