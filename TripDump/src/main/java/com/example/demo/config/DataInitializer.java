package com.example.demo.config;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import java.math.BigDecimal;

@Component
@org.springframework.core.annotation.Order(0)
@ConditionalOnProperty(name = "app.demo-data", havingValue = "true")
@RequiredArgsConstructor
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final InspirationRepository inspirationRepository;
    private final BudgetItemRepository budgetItemRepository;
    private final BCryptPasswordEncoder passwordEncoder;

    @Override
    public void run(String... args) {
        if (userRepository.count() > 0) return;

        User abdul = userRepository.save(User.builder()
                .name("Abdul Ababneh").email("abdul@example.com")
                .password(passwordEncoder.encode("Demo1234")).emailVerified(true).build());

        User sam = userRepository.save(User.builder()
                .name("Sam Lee").email("sam@example.com")
                .password(passwordEncoder.encode("Demo1234")).emailVerified(true).build());

        User maya = userRepository.save(User.builder()
                .name("Maya Chen").email("maya@example.com")
                .password(passwordEncoder.encode("Demo1234")).emailVerified(true).build());

        Trip tokyo = tripRepository.save(Trip.builder()
                .city("Tokyo").title("Tokyo, but cinematic.")
                .dates("6-11 July").budget("$1,400 pp").status("Planning")
                .imageUrl("https://images.unsplash.com/photo-1540959733332-eab4deabeeaf?auto=format&fit=crop&w=1400&q=80")
                .build());

        Trip athens = tripRepository.save(Trip.builder()
                .city("Athens").title("Ruins, rooftops & islands.")
                .dates("2-8 September").budget("€1,100 pp").status("Ideas")
                .imageUrl("https://images.unsplash.com/photo-1555993539-1732b0258235?auto=format&fit=crop&w=1400&q=80")
                .build());

        Trip adelaide = tripRepository.save(Trip.builder()
                .city("Adelaide").title("Long weekend escape.")
                .dates("16-19 October").budget("$900 pp").status("Booked")
                .imageUrl("https://images.unsplash.com/photo-1500530855697-b586d89ba3ee?auto=format&fit=crop&w=1400&q=80")
                .build());

        tripMemberRepository.save(TripMember.builder().trip(tokyo).user(abdul).role("OWNER").build());
        tripMemberRepository.save(TripMember.builder().trip(tokyo).user(sam).role("EDITOR").build());
        tripMemberRepository.save(TripMember.builder().trip(tokyo).user(maya).role("EDITOR").build());

        tripMemberRepository.save(TripMember.builder().trip(athens).user(abdul).role("OWNER").build());
        tripMemberRepository.save(TripMember.builder().trip(athens).user(sam).role("EDITOR").build());

        tripMemberRepository.save(TripMember.builder().trip(adelaide).user(abdul).role("OWNER").build());
        tripMemberRepository.save(TripMember.builder().trip(adelaide).user(maya).role("EDITOR").build());

        inspirationRepository.save(Inspiration.builder().trip(tokyo).addedBy(abdul).type("VIDEO").content("tokyo_night.mp4").metadata("4 places recognised").build());
        inspirationRepository.save(Inspiration.builder().trip(tokyo).addedBy(maya).type("VOICE").content("Maya voice note").metadata("transcribed").build());
        inspirationRepository.save(Inspiration.builder().trip(tokyo).addedBy(sam).type("PDF").content("ideas.pdf").metadata("6 ideas extracted").build());

        budgetItemRepository.save(BudgetItem.builder().trip(tokyo).category("Stay").amount(new BigDecimal("2180")).build());
        budgetItemRepository.save(BudgetItem.builder().trip(tokyo).category("Food").amount(new BigDecimal("1012")).build());
        budgetItemRepository.save(BudgetItem.builder().trip(tokyo).category("Activities").amount(new BigDecimal("890")).build());
    }
}
