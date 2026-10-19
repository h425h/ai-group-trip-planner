package com.example.demo.model;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "trip")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Trip {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String country;

    @Column(nullable = false)
    private String city;

    @Column(nullable = false)
    private String title;

    private String dates;
    private String rawStartDate;
    private String rawEndDate;

    private String budget;

    @Builder.Default
    private int groupSize = 1;

    @Builder.Default
    private String status = "Planning";

    @Column(length = 2048)
    private String imageUrl;

    @Column(length = 2048)
    private String coverSourceUrl;

    @Column(columnDefinition = "TEXT")
    private String coverCredit;

    @Column(length = 512)
    private String coverLicense;

    @Column(columnDefinition = "TEXT")
    private String groupProfile;

    @Builder.Default
    private boolean owedCleared = false;

    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}
