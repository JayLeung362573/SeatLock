package com.seatlock.controller;

import com.seatlock.dto.CreateEventRequest;
import com.seatlock.dto.EventResponse;
import com.seatlock.dto.SeatResponse;
import com.seatlock.entity.Event;
import com.seatlock.service.EventService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/events")
public class EventController {

    private final EventService eventService;

    public EventController(EventService eventService) {
        this.eventService = eventService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public EventResponse create(@Valid @RequestBody CreateEventRequest request) {
        Event event = eventService.createEvent(request.name(), request.startsAt(), request.seatCount());
        return new EventResponse(event.getId(), event.getName(), event.getStartsAt(), request.seatCount());
    }

    @GetMapping("/{id}/seats")
    public List<SeatResponse> seats(@PathVariable Long id) {
        return eventService.getSeats(id).stream()
                .map(SeatResponse::from)
                .toList();
    }
}