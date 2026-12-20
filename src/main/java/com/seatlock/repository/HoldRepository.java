package com.seatlock.repository;

import com.seatlock.entity.Hold;
import com.seatlock.entity.HoldStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface HoldRepository extends JpaRepository<Hold, Long> {

    Optional<Hold> findByIdempotencyKey(String idempotencyKey);

    long countBySeatIdAndStatus(Long seatId, HoldStatus status);
}