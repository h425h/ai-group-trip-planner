package com.example.demo.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TripTest {

    @Test
    void getEffectiveCurrency_shouldReturnCurrency_whenSet() {
        Trip trip = Trip.builder().currency("EUR").build();
        assertEquals("EUR", trip.getEffectiveCurrency());
    }

    @Test
    void getEffectiveCurrency_shouldReturnUSD_whenNull() {
        Trip trip = Trip.builder().build();
        trip.setCurrency(null);
        assertEquals("USD", trip.getEffectiveCurrency());
    }

    @Test
    void getEffectiveCurrency_shouldReturnUSD_whenBlank() {
        Trip trip = Trip.builder().build();
        trip.setCurrency("  ");
        assertEquals("USD", trip.getEffectiveCurrency());
    }

    @Test
    void getEffectiveCurrency_shouldReturnUSD_whenEmpty() {
        Trip trip = Trip.builder().build();
        trip.setCurrency("");
        assertEquals("USD", trip.getEffectiveCurrency());
    }
}
