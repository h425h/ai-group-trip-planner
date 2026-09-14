package com.example.demo.dto;

import lombok.Data;

@Data
public class AddInspirationRequest {
    private String type;
    private String content;
    private String metadata;
}
