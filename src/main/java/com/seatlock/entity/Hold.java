package com.seatlock.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "holds")
public class Hold {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Seat seat;

    private String customerId;

    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    private HoldStatus status;

    private Instant expiresAt;

    private Instant createdAt;

    protected Hold() {
        // required by JPA
    }

    public Hold(Seat seat, String customerId, String idempotencyKey, Instant expiresAt) {
        this.seat = seat;
        this.customerId = customerId;
        this.idempotencyKey = idempotencyKey;
        this.expiresAt = expiresAt;
        this.status = HoldStatus.ACTIVE;
        this.createdAt = Instant.now();
    }

    public boolean isExpiredAt(Instant now) {
        return status == HoldStatus.ACTIVE && !now.isBefore(expiresAt);
    }

    public void confirm() {
        requireActive();
        this.status = HoldStatus.CONFIRMED;
    }

    public void expire() {
        requireActive();
        this.status = HoldStatus.EXPIRED;
    }

    public void release() {
        requireActive();
        this.status = HoldStatus.RELEASED;
    }

    private void requireActive() {
        if (status != HoldStatus.ACTIVE) {
            throw new IllegalStateException("Hold " + id + " is " + status + ", expected ACTIVE");
        }
    }

    public Long getId() { return id; }
    public Seat getSeat() { return seat; }
    public String getCustomerId() { return customerId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public HoldStatus getStatus() { return status; }
    public Instant getExpiresAt() { return expiresAt; }
    public Instant getCreatedAt() { return createdAt; }
}