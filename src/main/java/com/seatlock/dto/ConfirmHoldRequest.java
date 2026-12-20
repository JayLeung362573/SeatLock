package com.seatlock.dto;

import jakarta.validation.constraints.NotBlank;

public record ConfirmHoldRequest(@NotBlank String customerId) {
}