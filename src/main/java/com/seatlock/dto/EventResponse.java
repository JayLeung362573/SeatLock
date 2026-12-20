package com.seatlock.dto;

import java.time.Instant;

public record EventResponse(Long id, String name, Instant startsAt, int seatCount) {
}