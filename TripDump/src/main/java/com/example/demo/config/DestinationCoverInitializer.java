package com.example.demo.config;

import com.example.demo.repository.TripRepository;
import com.example.demo.service.DestinationService;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;

/** Replaces only the application's old stock defaults; uploaded/user-selected covers are preserved. */
@Component
@Order(200)
@RequiredArgsConstructor
public class DestinationCoverInitializer implements CommandLineRunner {
    private final TripRepository trips;
    private final DestinationService destinations;
    private static final Set<String> LEGACY = Set.of("1503220317375-aaad61436b1b", "1476514525535-07fb3b4ae5f1",
            "1530789253388-582c481c54b0", "1488646953014-85cb44e25828", "1507525428034-b723cf961d3e",
            "1469854523086-cc02fe5d8800", "1433086966358-54859d0ed716", "1501785888041-af3ef285b470",
            "1540959733332-eab4deabeeaf", "1555993539-1732b0258235", "1500530855697-b586d89ba3ee");

    @Override @Transactional
    public void run(String... args) {
        for (var trip : trips.findAll()) {
            String url = trip.getImageUrl();
            if (url != null && !url.isBlank() && !url.equals("/images/custom-destination.svg")
                    && LEGACY.stream().noneMatch(id -> url.startsWith("https://images.unsplash.com/photo-" + id + "?"))) continue;
            destinations.findCity(trip.getCity(), trip.getCountry()).ifPresent(city -> {
                if (city.photo() == null) return;
                trip.setImageUrl(city.photo().url()); trip.setCoverSourceUrl(city.photo().sourceUrl());
                trip.setCoverCredit(city.photo().credit()); trip.setCoverLicense(city.photo().license());
                trips.save(trip);
            });
        }
    }
}
