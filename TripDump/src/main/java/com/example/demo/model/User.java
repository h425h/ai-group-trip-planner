package com.example.demo.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "app_user")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String email;

    @JsonIgnore
    @Column(nullable = false)
    private String password;

    @Builder.Default
    @Column(columnDefinition = "boolean default true")
    private boolean emailVerified = false;

    @JsonIgnore
    private String verificationToken;

    /** Incremented on password change to revoke previously issued sessions. */
    @JsonIgnore
    @Builder.Default
    private Long sessionVersion = 0L;

    @Builder.Default
    @Column(length = 10)
    private String defaultCurrency = "AUD";

    @Column(length = 7)
    private String avatarColor;

    private String profilePicture;

    @Column(length = 64)
    private String timezone;

    private Integer defaultBudget;

    @Builder.Default
    private LocalDateTime createdAt = LocalDateTime.now();
}
