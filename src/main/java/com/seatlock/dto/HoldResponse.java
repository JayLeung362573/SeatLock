package com.seatlock.dto;

import com.seatlock.entity.Hold;
import com.seatlock.entity.HoldStatus;

import java.time.Instant;

public record HoldResponse(Long id, Long seatId, String customerId, HoldStatus status, Instant expiresAt) {

    public static HoldResponse from(Hold hold) {
        return new HoldResponse(hold.getId(), hold.getSeat().getId(), hold.getCustomerId(),
                hold.getStatus(), hold.getExpiresAt());
    }
}