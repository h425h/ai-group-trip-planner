package com.example.demo.dto;

import lombok.Data;
import java.util.List;

@Data
public class CreateTripRequest {
    private String destination;
    private String destinationId;
    private String country;
    private String dates;
    private String startDate;
    private String endDate;
    private String budget;
    private int people;
    private List<LegInput> legs;

    @Data
    public static class LegInput {
        private String city;
        private int startDay;
        private int endDay;
    }
}
