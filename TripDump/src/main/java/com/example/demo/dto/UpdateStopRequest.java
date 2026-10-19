package com.example.demo.dto;

import lombok.Data;

@Data
public class UpdateStopRequest {
    private String time;
    private String name;
    private String note;
    private String category;
    private Integer dayNumber;
    private Integer duration;
    private Double estimatedCostPerPerson;
    private Boolean clearEstimatedCostPerPerson;
}
