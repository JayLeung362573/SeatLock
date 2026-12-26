package com.seatlock.repository;

import com.seatlock.entity.Hold;
import com.seatlock.entity.HoldStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface HoldRepository extends JpaRepository<Hold, Long> {

    Optional<Hold> findByIdempotencyKey(String idempotencyKey);

    long countBySeatIdAndStatus(Long seatId, HoldStatus status);

    @Query("select h from Hold h join fetch h.seat where h.id = :id")
    Optional<Hold> findWithSeatById(@Param("id") Long id);

    @Query("""
            select h.id from Hold h
            where h.status = com.seatlock.entity.HoldStatus.ACTIVE and h.expiresAt <= :now
            order by h.expiresAt
            """)
    List<Long> findDueHoldIds(@Param("now") Instant now, Pageable pageable);
}