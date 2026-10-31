package com.example.demo.dto;

import java.math.BigDecimal;

/** A member's exact share of one expense. */
public record CustomShareInput(Long userId, BigDecimal amount) { }
