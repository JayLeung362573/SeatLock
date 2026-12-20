package com.seatlock;

import com.jayway.jsonpath.JsonPath;
import com.seatlock.entity.Event;
import com.seatlock.entity.SeatStatus;
import com.seatlock.repository.SeatRepository;
import com.seatlock.service.EventService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class HoldControllerTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private EventService eventService;

    @Autowired
    private SeatRepository seatRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    void holdingAvailableSeatReturns201AndMarksSeatHeld() throws Exception {
        Long seatId = newSeatId();

        hold(seatId, "alice", newKey())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.seatId").value(seatId.intValue()))
                .andExpect(jsonPath("$.expiresAt").exists());

        assertThat(seatStatus(seatId)).isEqualTo(SeatStatus.HELD);
    }

    @Test
    void holdingAHeldSeatReturns409() throws Exception {
        Long seatId = newSeatId();
        hold(seatId, "alice", newKey()).andExpect(status().isCreated());

        hold(seatId, "bob", newKey())
                .andExpect(status().isConflict());
    }

    @Test
    void sameIdempotencyKeyReturnsTheSameHold() throws Exception {
        Long seatId = newSeatId();
        String key = newKey();

        Number firstId = holdId(hold(seatId, "alice", key).andExpect(status().isCreated()));
        Number secondId = holdId(hold(seatId, "alice", key).andExpect(status().isCreated()));

        assertThat(secondId).isEqualTo(firstId);
    }

    @Test
    void sameIdempotencyKeyWithDifferentRequestReturns409() throws Exception {
        Long seatId = newSeatId();
        String key = newKey();
        hold(seatId, "alice", key).andExpect(status().isCreated());

        hold(seatId, "bob", key)
                .andExpect(status().isConflict());
    }

    @Test
    void confirmingAHoldBooksTheSeat() throws Exception {
        Long seatId = newSeatId();
        Number holdId = holdId(hold(seatId, "alice", newKey()));

        confirm(holdId, "alice")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        assertThat(seatStatus(seatId)).isEqualTo(SeatStatus.BOOKED);
    }

    @Test
    void confirmingSomeoneElsesHoldReturns404() throws Exception {
        Number holdId = holdId(hold(newSeatId(), "alice", newKey()));

        confirm(holdId, "mallory")
                .andExpect(status().isNotFound());
    }

    // --- helpers ---

    private Long newSeatId() {
        Event event = eventService.createEvent("Test event", Instant.parse("2030-01-01T19:00:00Z"), 1);
        return eventService.getSeats(event.getId()).get(0).getId();
    }

    private String newKey() {
        return UUID.randomUUID().toString();
    }

    private ResultActions hold(Long seatId, String customerId, String key) throws Exception {
        return mockMvc.perform(post("/api/holds")
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"seatId": %d, "customerId": "%s"}
                        """.formatted(seatId, customerId)));
    }

    private ResultActions confirm(Number holdId, String customerId) throws Exception {
        return mockMvc.perform(post("/api/holds/{id}/confirm", holdId)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"customerId": "%s"}
                        """.formatted(customerId)));
    }

    private Number holdId(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private SeatStatus seatStatus(Long seatId) {
        return seatRepository.findById(seatId).orElseThrow().getStatus();
    }
}