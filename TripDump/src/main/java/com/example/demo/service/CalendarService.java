package com.example.demo.service;

import com.example.demo.model.ItineraryStop;
import com.example.demo.model.Trip;
import com.example.demo.repository.ItineraryStopRepository;
import com.example.demo.repository.TripRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class CalendarService {
    private static final DateTimeFormatter EVENT_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter LEGACY_DATE = new DateTimeFormatterBuilder()
            .parseCaseInsensitive().appendPattern("d MMMM uuuu").toFormatter(Locale.ENGLISH);
    private static final Pattern LEGACY_DAY_FIRST = Pattern.compile("^(\\d{1,2})(?:\\s*[-–—]\\s*\\d{1,2})?\\s+([A-Za-z]+)(?:,?\\s+(\\d{4}))?");
    private static final Pattern LEGACY_MONTH_FIRST = Pattern.compile("^([A-Za-z]+)\\s+(\\d{1,2})(?:\\s*[-–—]\\s*\\d{1,2})?(?:,?\\s+(\\d{4}))?");
    private static final DateTimeFormatter SHORT_MONTH_DATE = new DateTimeFormatterBuilder()
            .parseCaseInsensitive().appendPattern("d MMM uuuu").toFormatter(Locale.ENGLISH);
    private static final DateTimeFormatter TWELVE_HOUR = new DateTimeFormatterBuilder()
            .parseCaseInsensitive().appendPattern("h:mm a").toFormatter(Locale.ENGLISH);

    private final TripRepository tripRepository;
    private final ItineraryStopRepository itineraryStopRepository;

    public String generateIcs(Long tripId, Integer dayFilter) {
        if (dayFilter != null && dayFilter < 1) {
            throw new IllegalArgumentException("Choose a scheduled trip day to export");
        }
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        List<ItineraryStop> stops = dayFilter != null
                ? itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(tripId, dayFilter)
                : itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(tripId);
        LocalDate baseDate = startDate(trip);
        StringBuilder calendar = new StringBuilder();
        appendLine(calendar, "BEGIN:VCALENDAR");
        appendLine(calendar, "VERSION:2.0");
        appendLine(calendar, "PRODID:-//TripDump//Travel Calendar//EN");
        appendLine(calendar, "CALSCALE:GREGORIAN");
        appendLine(calendar, "METHOD:PUBLISH");
        appendLine(calendar, "X-WR-CALNAME:" + escape(trip.getTitle()));
        String stamp = STAMP.format(Instant.now());

        for (ItineraryStop stop : stops) {
            // Backlog and discarded proposals have no place on an exported schedule.
            if (stop.getDayNumber() < 1 || "DISCARDED".equals(stop.getStatus())) continue;
            LocalDate day = baseDate.plusDays(stop.getDayNumber() - 1L);
            LocalDateTime start = day.atTime(parseTime(stop.getTime(), LocalTime.of(9, 0)));
            LocalDateTime end;
            if (stop.getDuration() != null && stop.getDuration() > 0) {
                end = start.plusMinutes(stop.getDuration());
            } else {
                LocalTime explicitEnd = parseTime(stop.getEndTime(), null);
                if (explicitEnd != null && !explicitEnd.equals(start.toLocalTime())) {
                    end = day.atTime(explicitEnd);
                    if (end.isBefore(start)) end = end.plusDays(1);
                } else {
                    end = start.plusHours(1);
                }
            }

            appendLine(calendar, "BEGIN:VEVENT");
            appendLine(calendar, "UID:trip-" + tripId + "-stop-" + stop.getId() + "@tripdump.local");
            appendLine(calendar, "DTSTAMP:" + stamp);
            // Floating local times preserve the destination's wall clock without inventing a timezone.
            appendLine(calendar, "DTSTART:" + start.format(EVENT_TIME));
            appendLine(calendar, "DTEND:" + end.format(EVENT_TIME));
            appendLine(calendar, "SUMMARY:" + escape(stop.getName()));
            appendLine(calendar, "DESCRIPTION:" + escape(stop.getNote()));
            if (stop.getLocation() != null && !stop.getLocation().isBlank()) {
                appendLine(calendar, "LOCATION:" + escape(stop.getLocation()));
            }
            if (stop.getCategory() != null) appendLine(calendar, "CATEGORIES:" + escape(stop.getCategory()));
            appendLine(calendar, "STATUS:" + ("CONFIRMED".equals(stop.getStatus()) ? "CONFIRMED" : "TENTATIVE"));
            appendLine(calendar, "END:VEVENT");
        }
        appendLine(calendar, "END:VCALENDAR");
        return calendar.toString();
    }

    private LocalDate startDate(Trip trip) {
        if (trip.getRawStartDate() != null && !trip.getRawStartDate().isBlank()) {
            try {
                return LocalDate.parse(trip.getRawStartDate());
            } catch (DateTimeParseException ignored) {
                throw new IllegalArgumentException("Set a valid trip start date before exporting your calendar");
            }
        }
        String text = trip.getDates() == null ? "" : trip.getDates().trim();
        Matcher dayFirst = LEGACY_DAY_FIRST.matcher(text);
        Matcher monthFirst = LEGACY_MONTH_FIRST.matcher(text);
        String day, month, year;
        if (dayFirst.find()) {
            day = dayFirst.group(1); month = dayFirst.group(2); year = dayFirst.group(3);
        } else if (monthFirst.find()) {
            day = monthFirst.group(2); month = monthFirst.group(1); year = monthFirst.group(3);
        } else {
            throw new IllegalArgumentException("Set your trip dates before exporting your calendar");
        }
        String value = day + " " + month + " " + (year == null ? LocalDate.now().getYear() : year);
        try {
            return LocalDate.parse(value, LEGACY_DATE.withResolverStyle(java.time.format.ResolverStyle.STRICT));
        } catch (DateTimeParseException ignored) {
            try {
                return LocalDate.parse(value, SHORT_MONTH_DATE.withResolverStyle(java.time.format.ResolverStyle.STRICT));
            } catch (DateTimeParseException invalidDate) {
                throw new IllegalArgumentException("Set valid trip dates before exporting your calendar");
            }
        }
    }

    private LocalTime parseTime(String value, LocalTime fallback) {
        if (value == null || value.isBlank()) return fallback;
        String text = value.trim();
        try {
            return LocalTime.parse(text, DateTimeFormatter.ofPattern("H:mm[:ss]").withResolverStyle(java.time.format.ResolverStyle.STRICT));
        } catch (DateTimeParseException ignored) {
            try {
                return LocalTime.parse(text, TWELVE_HOUR);
            } catch (DateTimeParseException invalidTime) {
                return fallback;
            }
        }
    }

    private String escape(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\").replace("\r\n", "\n").replace("\r", "\n")
                .replace("\n", "\\n").replace(",", "\\,").replace(";", "\\;");
    }

    // RFC 5545 folds content lines at 75 UTF-8 octets, without splitting a code point.
    private void appendLine(StringBuilder output, String line) {
        int bytes = 0;
        for (int offset = 0; offset < line.length();) {
            int codePoint = line.codePointAt(offset);
            String character = new String(Character.toChars(codePoint));
            int length = character.getBytes(StandardCharsets.UTF_8).length;
            if (bytes + length > 75) {
                output.append("\r\n ");
                bytes = 1;
            }
            output.append(character);
            bytes += length;
            offset += Character.charCount(codePoint);
        }
        output.append("\r\n");
    }
}
