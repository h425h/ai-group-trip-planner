package com.example.demo.service;

import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.SignupRequest;
import com.example.demo.dto.UpdateAccountRequest;
import com.example.demo.model.User;
import com.example.demo.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final BCryptPasswordEncoder passwordEncoder;
    private final InvitationRepository invitationRepository;
    private final TripMemberRepository tripMemberRepository;
    private final EmailService emailService;
    private final VoteRepository voteRepository;
    private final ExpenseShareRepository expenseShareRepository;
    private final ExpenseRepository expenseRepository;
    private final ItineraryStopRepository itineraryStopRepository;
    private final InspirationRepository inspirationRepository;
    private final NotificationRepository notificationRepository;

    public User signup(SignupRequest request) {
        if (request.getEmail() == null || request.getEmail().isBlank()) {
            throw new IllegalArgumentException("Email is required");
        }
        if (request.getName() == null || request.getName().isBlank()) {
            throw new IllegalArgumentException("Name is required");
        }
        validatePassword(request.getPassword());
        request.setEmail(LoginCodeService.normalize(request.getEmail()));
        if (userRepository.findByEmailIgnoreCase(request.getEmail()).isPresent()) {
            throw new IllegalArgumentException("Email already in use");
        }


        User user = User.builder()
                .name(request.getName())
                .email(request.getEmail())
                .password(passwordEncoder.encode(request.getPassword()))
                .emailVerified(false)
                .build();
        user = userRepository.save(user);

        return user;
    }

    public User login(LoginRequest request) {
        User user = userRepository.findByEmailIgnoreCase(LoginCodeService.normalize(request.getEmail()))
                .orElseThrow(() -> new IllegalArgumentException("Invalid email or password"));
        if (request.getPassword() == null || !passwordEncoder.matches(request.getPassword(), user.getPassword())) {
            throw new IllegalArgumentException("Invalid email or password");
        }
        if (!user.isEmailVerified()) {
            throw new IllegalArgumentException("Please verify your email before logging in");
        }
        return user;
    }

    public User updateAccount(Long userId, UpdateAccountRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        if (request.getName() != null && !request.getName().isBlank()) {
            user.setName(request.getName());
        }
        if (request.getEmail() != null && !request.getEmail().isBlank()
                && !LoginCodeService.normalize(request.getEmail()).equalsIgnoreCase(user.getEmail())) {
            throw new IllegalArgumentException("Your sign-in email cannot be changed here. Sign in with the new email to create a separate account.");
        }
        if (request.getPassword() != null && !request.getPassword().isBlank()) {
            if (request.getCurrentPassword() == null || !passwordEncoder.matches(request.getCurrentPassword(), user.getPassword())) {
                throw new IllegalArgumentException("Current password is incorrect");
            }
            validatePassword(request.getPassword());
            user.setPassword(passwordEncoder.encode(request.getPassword()));
            user.setSessionVersion((user.getSessionVersion() == null ? 0L : user.getSessionVersion()) + 1);
        }
        if (request.getDefaultCurrency() != null) {
            user.setDefaultCurrency(request.getDefaultCurrency());
        }
        if (request.getAvatarColor() != null) {
            user.setAvatarColor(request.getAvatarColor());
        }
        if (request.getProfilePicture() != null) {
            user.setProfilePicture(request.getProfilePicture().isBlank() ? null : request.getProfilePicture());
        }
        if (request.getTimezone() != null) {
            user.setTimezone(request.getTimezone());
        }
        if (request.getDefaultBudget() != null) {
            user.setDefaultBudget(request.getDefaultBudget() <= 0 ? null : request.getDefaultBudget());
        }
        return userRepository.save(user);
    }

    @Transactional
    public void deleteAccount(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        var ownedTrips = tripMemberRepository.findByUserId(userId).stream()
                .filter(m -> "OWNER".equals(m.getRole()))
                .toList();
        if (!ownedTrips.isEmpty()) {
            throw new IllegalArgumentException("Transfer ownership of your trips before deleting your account");
        }

        notificationRepository.deleteByUserId(userId);
        voteRepository.deleteByUserId(userId);
        expenseShareRepository.deleteByUserId(userId);
        tripMemberRepository.deleteByUserId(userId);
        inspirationRepository.deleteByAddedById(userId);
        userRepository.delete(user);
    }

    public User getUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
    }

    static void validatePassword(String password) {
        if (password == null || password.length() < 8) {
            throw new IllegalArgumentException("Password must be at least 8 characters");
        }
        if (!password.matches(".*[A-Z].*")) {
            throw new IllegalArgumentException("Password must contain at least one uppercase letter");
        }
        if (!password.matches(".*[a-z].*")) {
            throw new IllegalArgumentException("Password must contain at least one lowercase letter");
        }
        if (!password.matches(".*\\d.*")) {
            throw new IllegalArgumentException("Password must contain at least one number");
        }
    }
}
