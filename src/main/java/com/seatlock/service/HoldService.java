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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.data.domain.PageRequest;

import java.util.List;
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
    private final TransactionTemplate transactionTemplate;

    public HoldService(HoldRepository holdRepository,
                       SeatRepository seatRepository,
                       Clock clock,
                       @Value("${seatlock.hold-duration}") Duration holdDuration,
                       PlatformTransactionManager transactionManager) {
        this.holdRepository = holdRepository;
        this.seatRepository = seatRepository;
        this.clock = clock;
        this.holdDuration = holdDuration;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * Deliberately NOT @Transactional. The attempt runs in its own transaction. If that
     * transaction fails because of a concurrent request, we check in a fresh query whether
     * a request with the same Idempotency-Key won; if so, this is a retry → replay it.
     */
    public Hold createHold(Long seatId, String customerId, String idempotencyKey) {
        try {
            return transactionTemplate.execute(status -> tryCreateHold(seatId, customerId, idempotencyKey));
        } catch (ConflictException | ObjectOptimisticLockingFailureException | DataIntegrityViolationException e) {
            Hold winner = holdRepository.findByIdempotencyKey(idempotencyKey).orElseThrow(() -> e);
            return replay(winner, seatId, customerId);
        }
    }

    @Transactional
    public Hold confirmHold(Long holdId, String customerId) {
        Hold hold = holdRepository.findWithSeatById(holdId)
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

    @Transactional(readOnly = true)
    public List<Long> findDueHoldIds(int limit) {
        return holdRepository.findDueHoldIds(clock.instant(), PageRequest.of(0, limit));
    }

    /** Returns false if the hold was confirmed or already expired in the meantime. */
    @Transactional
    public boolean expireHold(Long holdId) {
        Hold hold = holdRepository.findWithSeatById(holdId)
                .orElseThrow(() -> new NotFoundException("Hold " + holdId + " not found"));
        if (!hold.isExpiredAt(clock.instant())) {
            return false;
        }
        hold.expire();
        hold.getSeat().release();
        return true;
    }

    /** Runs inside the TransactionTemplate's transaction. */
    private Hold tryCreateHold(Long seatId, String customerId, String idempotencyKey) {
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
        // Send "UPDATE seats ... WHERE version = ?" now, not at commit.
        // If another request changed this seat first, this throws
        // ObjectOptimisticLockingFailureException.
        seatRepository.flush();

        Instant expiresAt = clock.instant().plus(holdDuration);
        return holdRepository.save(new Hold(seat, customerId, idempotencyKey, expiresAt));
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