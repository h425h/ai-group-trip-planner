package com.example.demo.config;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Component
@Order(100)
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.demo-data", havingValue = "true")
public class DemoCalendarInitializer implements CommandLineRunner {
    private final TripRepository trips;
    private final UserRepository users;
    private final TripMemberRepository members;
    private final ItineraryStopRepository stops;

    @Override
    @org.springframework.transaction.annotation.Transactional
    public void run(String... args) {
        var demo = users.findByEmail("abdul@example.com");
        if (demo.isEmpty()) return;
        for (var membership : members.findByUserId(demo.get().getId())) {
            Trip trip = membership.getTrip();
            if (trip.getRawStartDate() != null || !"OWNER".equals(membership.getRole())) continue;
            int offset = "Tokyo".equals(trip.getCity()) ? 3 : "Athens".equals(trip.getCity()) ? 24 : 45;
            LocalDate start = LocalDate.now(java.time.ZoneId.of("Australia/Sydney")).plusDays(offset);
            int duration = "Adelaide".equals(trip.getCity()) ? 4 : 6;
            trip.setRawStartDate(start.toString()); trip.setRawEndDate(start.plusDays(duration-1).toString());
            var format = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
            trip.setDates(start.format(format) + " – " + start.plusDays(duration-1).format(format));
            trips.save(trip);
            if (!stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(trip.getId()).isEmpty()) continue;
            if ("Tokyo".equals(trip.getCity())) {
                add(trip,demo.get(),1,"09:00",90,"A slow morning in Asakusa","Sensō-ji, Asakusa","ACTIVITY","CONFIRMED",0d);
                add(trip,demo.get(),1,"12:30",60,"Ramen & a little people watching","Asakusa, Tokyo","FOOD","CONFIRMED",22d);
                add(trip,demo.get(),1,"16:00",120,"Check in, settle in","Shinjuku, Tokyo","STAY","CONFIRMED",120d);
                add(trip,demo.get(),2,"10:00",120,"Art without boundaries","teamLab Borderless, Azabudai Hills","ACTIVITY","PROPOSED",45d);
                add(trip,demo.get(),2,"18:30",90,"Dinner with the crew","Shibuya, Tokyo","FOOD","PROPOSED",38d);
                add(trip,demo.get(),3,"09:30",60,"Train to Kamakura","Tokyo Station","TRANSPORT","PROPOSED",18d);
            } else {
                add(trip,demo.get(),1,"10:00",90,"Arrive & explore the neighbourhood",trip.getCity(),"ACTIVITY","PROPOSED",0d);
                add(trip,demo.get(),2,"12:00",90,"A long lunch together",trip.getCity(),"FOOD","PROPOSED",35d);
            }
        }
    }
    private void add(Trip trip, User user, int day, String time, int duration, String name, String location, String category, String status, Double cost) {
        stops.save(ItineraryStop.builder().trip(trip).createdBy(user).dayNumber(day).time(time).duration(duration)
                .name(name).location(location).category(category).status(status).source("MANUAL").estimatedCostPerPerson(cost)
                .note("Sample activity — make it your own.").build());
    }
}
