package com.seatlock.service;

import com.seatlock.entity.Hold;
import com.seatlock.entity.HoldStatus;
import com.seatlock.entity.Seat;
import com.seatlock.entity.SeatStatus;
import com.seatlock.exception.ConflictException;
import com.seatlock.exception.NotFoundException;
import com.seatlock.repository.HoldRepository;
import com.seatlock.repository.SeatRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

@Service
public class HoldService {

    private final HoldRepository holdRepository;
    private final SeatRepository seatRepository;
    private final Clock clock;
    private final Duration holdDuration;

    public HoldService(HoldRepository holdRepository,
                       SeatRepository seatRepository,
                       Clock clock,
                       @Value("${seatlock.hold-duration}") Duration holdDuration) {
        this.holdRepository = holdRepository;
        this.seatRepository = seatRepository;
        this.clock = clock;
        this.holdDuration = holdDuration;
    }

    @Transactional
    public Hold createHold(Long seatId, String customerId, String idempotencyKey) {
        Optional<Hold> existing = holdRepository.findByIdempotencyKey(idempotencyKey);
        if (existing.isPresent()) {
            return replay(existing.get(), seatId, customerId);
        }

        Seat seat = seatRepository.findById(seatId)
                .orElseThrow(() -> new NotFoundException("Seat " + seatId + " not found"));
        if (seat.getStatus() != SeatStatus.AVAILABLE) {
            throw new ConflictException("Seat " + seatId + " is " + seat.getStatus());
        }

        seat.hold();

        seatRepository.flush();
        
        Instant expiresAt = clock.instant().plus(holdDuration);
        return holdRepository.save(new Hold(seat, customerId, idempotencyKey, expiresAt));
    }

    @Transactional
    public Hold confirmHold(Long holdId, String customerId) {
        Hold hold = holdRepository.findById(holdId)
                .filter(h -> h.getCustomerId().equals(customerId))
                .orElseThrow(() -> new NotFoundException("Hold " + holdId + " not found"));
        if (hold.getStatus() != HoldStatus.ACTIVE) {
            throw new ConflictException("Hold " + holdId + " is " + hold.getStatus());
        }
        if (hold.isExpiredAt(clock.instant())) {
            throw new ConflictException("Hold " + holdId + " has expired");
        }

        hold.confirm();
        hold.getSeat().book();
        return hold;
    }

    private Hold replay(Hold existing, Long seatId, String customerId) {
        boolean sameRequest = existing.getSeat().getId().equals(seatId)
                && existing.getCustomerId().equals(customerId);
        if (!sameRequest) {
            throw new ConflictException("Idempotency-Key was already used for a different request");
        }
        return existing;
    }
}