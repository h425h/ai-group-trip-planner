package com.example.demo.service;

import com.example.demo.model.ItineraryStop;
import com.example.demo.model.Trip;
import com.example.demo.repository.ItineraryStopRepository;
import com.example.demo.repository.TripRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CalendarService {

    private final TripRepository tripRepository;
    private final ItineraryStopRepository itineraryStopRepository;

    public String generateIcs(Long tripId, Integer dayFilter) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));

        List<ItineraryStop> stops;
        if (dayFilter != null) {
            stops = itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, dayFilter);
        } else {
            stops = itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
        }

        LocalDate baseDate = trip.getRawStartDate() != null
                ? LocalDate.parse(trip.getRawStartDate())
                : parseStartDate(trip.getDates());
        StringBuilder sb = new StringBuilder();
        sb.append("BEGIN:VCALENDAR\r\n");
        sb.append("VERSION:2.0\r\n");
        sb.append("PRODID:-//TripDump//TripDump//EN\r\n");
        sb.append("CALSCALE:GREGORIAN\r\n");
        sb.append("X-WR-CALNAME:").append(escape(trip.getTitle())).append("\r\n");

        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");

        for (ItineraryStop stop : stops) {
            LocalDate day = baseDate.plusDays(stop.getDayNumber() - 1);
            int hour = 9, minute = 0;
            try {
                String[] parts = stop.getTime().split(":");
                hour = Integer.parseInt(parts[0].trim());
                minute = Integer.parseInt(parts[1].trim());
            } catch (Exception ignored) {}

            LocalDateTime start = day.atTime(hour, minute);
            int durationMinutes = stop.getDuration() != null ? stop.getDuration() : 120;
            LocalDateTime end = start.plusMinutes(durationMinutes);

            sb.append("BEGIN:VEVENT\r\n");
            sb.append("DTSTART:").append(start.format(dtf)).append("\r\n");
            sb.append("DTEND:").append(end.format(dtf)).append("\r\n");
            sb.append("SUMMARY:").append(escape(stop.getName())).append("\r\n");
            String desc = stop.getNote() != null ? stop.getNote() : "";
            if (stop.getLocation() != null) desc += " | " + stop.getLocation();
            sb.append("DESCRIPTION:").append(escape(desc.trim())).append("\r\n");
            if (stop.getLocation() != null) {
                sb.append("LOCATION:").append(escape(stop.getLocation())).append("\r\n");
            }
            sb.append("STATUS:").append("CONFIRMED".equals(stop.getStatus()) ? "CONFIRMED" : "TENTATIVE").append("\r\n");
            sb.append("END:VEVENT\r\n");
        }

        sb.append("END:VCALENDAR\r\n");
        return sb.toString();
    }

    private LocalDate parseStartDate(String dates) {
        if (dates == null) return LocalDate.now().plusMonths(1);
        try {
            String[] months = {"January","February","March","April","May","June","July","August","September","October","November","December"};
            String cleaned = dates.replaceAll("[–—-].*?,", ",").trim();
            for (int i = 0; i < months.length; i++) {
                if (dates.toLowerCase().contains(months[i].toLowerCase())) {
                    String dayStr = dates.replaceAll("[^0-9]", " ").trim().split("\\s+")[0];
                    return LocalDate.of(LocalDate.now().getYear(), i + 1, Integer.parseInt(dayStr));
                }
            }
        } catch (Exception ignored) {}
        return LocalDate.now().plusMonths(1);
    }

    private String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace(",", "\\,").replace(";", "\\;").replace("\n", "\\n");
    }
}
