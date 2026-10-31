package com.example.demo.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Service
public class EmailService {
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    @Value("${resend.api.key:}") private String apiKey;
    @Value("${resend.from:TripDump <onboarding@resend.dev>}") private String from;

    public void sendVerificationEmail(String to, String token) {
        sendCodeEmail(to, token, "Your TripDump sign-in code", "sign in");
    }

    public void sendPasswordResetEmail(String to, String token) {
        sendCodeEmail(to, token, "Reset your TripDump password", "reset your password");
    }

    private void sendCodeEmail(String to, String token, String subject, String action) {
        if (apiKey == null || apiKey.isBlank())
            throw new IllegalStateException("Email delivery is not configured.");
        String html = "<div style='font-family:Arial,sans-serif;max-width:480px;margin:40px auto;color:#173c32'>"
                + "<h2>TripDump</h2>"
                + "<p>Use this code to " + action + ":</p>"
                + "<p style='font-size:36px;letter-spacing:8px;font-weight:700'>" + token + "</p>"
                + "<p>This code expires in 10 minutes and works only once.</p>"
                + "<p>If you didn't request this, ignore this email.</p></div>";
        try {
            var request = HttpRequest.newBuilder(URI.create("https://api.resend.com/emails"))
                    .timeout(Duration.ofSeconds(25))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(Map.of(
                            "from", from, "to", List.of(to), "subject", subject,
                            "html", html, "text", "Your TripDump code to " + action + " is " + token + ". It expires in 10 minutes."
                    )))).build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 401)
                throw new IllegalStateException("The email service API key is invalid. Please use password sign-in while it is updated.");
            if (response.statusCode() == 403)
                throw new IllegalStateException("Email delivery is restricted by Resend. Configure RESEND_FROM with a verified domain, or use the Resend account email for testing.");
            if (response.statusCode() == 429) throw new IllegalStateException("Email service is busy. Please try again in a minute.");
            if (response.statusCode() < 200 || response.statusCode() >= 300)
                throw new IllegalStateException("Could not send the sign-in email. Check the email service configuration or use password sign-in.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Email delivery was interrupted. Please try again.");
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot reach the email service. Please try again.");
        }
    }
}
