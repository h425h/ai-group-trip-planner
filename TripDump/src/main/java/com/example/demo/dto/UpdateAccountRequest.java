package com.example.demo.dto;

import lombok.Data;

@Data
public class UpdateAccountRequest {
    private String name;
    private String email;
    private String password;
    private String currentPassword;
    private String defaultCurrency;
    private String avatarColor;
    private String profilePicture;
    private String timezone;
    private Integer defaultBudget;
}
