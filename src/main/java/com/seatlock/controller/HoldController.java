package com.seatlock.controller;

import com.seatlock.dto.ConfirmHoldRequest;
import com.seatlock.dto.CreateHoldRequest;
import com.seatlock.dto.HoldResponse;
import com.seatlock.service.HoldService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/holds")
public class HoldController {

    private final HoldService holdService;

    public HoldController(HoldService holdService) {
        this.holdService = holdService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public HoldResponse create(@RequestHeader("Idempotency-Key") String idempotencyKey,
                               @Valid @RequestBody CreateHoldRequest request) {
        if (idempotencyKey.isBlank() || idempotencyKey.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Idempotency-Key must be 1-100 characters");
        }
        return HoldResponse.from(
                holdService.createHold(request.seatId(), request.customerId(), idempotencyKey));
    }

    @PostMapping("/{id}/confirm")
    public HoldResponse confirm(@PathVariable Long id, @Valid @RequestBody ConfirmHoldRequest request) {
        return HoldResponse.from(holdService.confirmHold(id, request.customerId()));
    }
}