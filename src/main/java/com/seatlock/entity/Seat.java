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
import jakarta.persistence.Version;

@Entity
@Table(name = "seats")
public class Seat {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    private Event event;

    private int seatNumber;

    @Enumerated(EnumType.STRING)
    private SeatStatus status;

    @Version
    private long version;

    protected Seat() {
        // required by JPA
    }

    public Seat(Event event, int seatNumber) {
        this.event = event;
        this.seatNumber = seatNumber;
        this.status = SeatStatus.AVAILABLE;
    }

    public void hold() {
        requireStatus(SeatStatus.AVAILABLE);
        this.status = SeatStatus.HELD;
    }

    public void book() {
        requireStatus(SeatStatus.HELD);
        this.status = SeatStatus.BOOKED;
    }

    public void release() {
        requireStatus(SeatStatus.HELD);
        this.status = SeatStatus.AVAILABLE;
    }

    private void requireStatus(SeatStatus expected) {
        if (status != expected) {
            throw new IllegalStateException(
                    "Seat " + id + " is " + status + ", expected " + expected);
        }
    }

    public Long getId() { return id; }
    public Event getEvent() { return event; }
    public int getSeatNumber() { return seatNumber; }
    public SeatStatus getStatus() { return status; }
    public long getVersion() { return version; }
}