package com.example.demo.dto;

import lombok.Data;

@Data
public class CreateTripRequest {
    private String destination;
    private String dates;
    private String budget;
    private int people;
}
