package com.example.demo.service;

import org.springframework.stereotype.Service;

@Service
public class EmailService {

    public void sendVerificationEmail(String to, String token) {
        String verifyUrl = "http://localhost:8080/api/auth/verify?token=" + token;
        System.out.println("==========================================================");
        System.out.println("  VERIFICATION EMAIL");
        System.out.println("  To: " + to);
        System.out.println("  Subject: Verify your TripDump account");
        System.out.println();
        System.out.println("  Hi there! Welcome to TripDump.");
        System.out.println("  Click the link below to verify your email:");
        System.out.println();
        System.out.println("  >>> " + verifyUrl);
        System.out.println();
        System.out.println("  (Or enter this code manually: " + token + ")");
        System.out.println("==========================================================");
    }
}
