package com.seatlock.service;

import com.seatlock.entity.Event;
import com.seatlock.entity.Seat;
import com.seatlock.exception.NotFoundException;
import com.seatlock.repository.EventRepository;
import com.seatlock.repository.SeatRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

@Service
public class EventService {

    private final EventRepository eventRepository;
    private final SeatRepository seatRepository;

    public EventService(EventRepository eventRepository, SeatRepository seatRepository) {
        this.eventRepository = eventRepository;
        this.seatRepository = seatRepository;
    }

    @Transactional
    public Event createEvent(String name, Instant startsAt, int seatCount) {
        Event event = eventRepository.save(new Event(name, startsAt));
        List<Seat> seats = IntStream.rangeClosed(1, seatCount)
                .mapToObj(number -> new Seat(event, number))
                .toList();
        seatRepository.saveAll(seats);
        return event;
    }

    @Transactional(readOnly = true)
    public List<Seat> getSeats(Long eventId) {
        if (!eventRepository.existsById(eventId)) {
            throw new NotFoundException("Event " + eventId + " not found");
        }
        return seatRepository.findByEventIdOrderBySeatNumberAsc(eventId);
    }
}