package com.seatlock;

import com.seatlock.entity.Event;
import com.seatlock.entity.Hold;
import com.seatlock.entity.HoldStatus;
import com.seatlock.entity.SeatStatus;
import com.seatlock.exception.ConflictException;
import com.seatlock.job.HoldExpiryJob;
import com.seatlock.repository.HoldRepository;
import com.seatlock.repository.SeatRepository;
import com.seatlock.service.EventService;
import com.seatlock.service.HoldService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

// The 1-hour interval keeps the timer quiet; tests call the job directly.
@SpringBootTest(properties = "seatlock.expiry-interval=PT1H")
@Import(TestcontainersConfiguration.class)
class HoldExpiryJobTest {

    @TestConfiguration
    static class ClockTestConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    @Autowired
    private MutableClock clock;

    @Autowired
    private HoldExpiryJob job;

    @Autowired
    private EventService eventService;

    @Autowired
    private HoldService holdService;

    @Autowired
    private HoldRepository holdRepository;

    @Autowired
    private SeatRepository seatRepository;

    @BeforeEach
    void resetClock() {
        clock.set(Instant.now());
    }

    @Test
    void expiredHoldFreesTheSeat() {
        Long seatId = newSeatId();
        Hold hold = hold(seatId, "alice");

        clock.advance(Duration.ofMinutes(11));
        job.expireDueHolds();

        assertThat(holdStatus(hold)).isEqualTo(HoldStatus.EXPIRED);
        assertThat(seatStatus(seatId)).isEqualTo(SeatStatus.AVAILABLE);
    }

    @Test
    void holdThatIsNotDueIsLeftAlone() {
        Long seatId = newSeatId();
        Hold hold = hold(seatId, "alice");

        clock.advance(Duration.ofMinutes(9));
        job.expireDueHolds();

        assertThat(holdStatus(hold)).isEqualTo(HoldStatus.ACTIVE);
        assertThat(seatStatus(seatId)).isEqualTo(SeatStatus.HELD);
    }

    @Test
    void confirmedHoldNeverExpires() {
        Long seatId = newSeatId();
        Hold hold = hold(seatId, "alice");
        holdService.confirmHold(hold.getId(), "alice");

        clock.advance(Duration.ofMinutes(11));
        job.expireDueHolds();

        assertThat(holdStatus(hold)).isEqualTo(HoldStatus.CONFIRMED);
        assertThat(seatStatus(seatId)).isEqualTo(SeatStatus.BOOKED);
    }

    @Test
    void freedSeatCanBeHeldByAnotherCustomer() {
        Long seatId = newSeatId();
        hold(seatId, "alice");
        clock.advance(Duration.ofMinutes(11));
        job.expireDueHolds();

        Hold second = hold(seatId, "bob");

        assertThat(holdStatus(second)).isEqualTo(HoldStatus.ACTIVE);
        assertThat(seatStatus(seatId)).isEqualTo(SeatStatus.HELD);
    }

    @RepeatedTest(10)
    void confirmRacingWithExpiryLeavesHoldAndSeatConsistent() throws Exception {
        Long seatId = newSeatId();
        Hold hold = hold(seatId, "alice");
        CountDownLatch startGate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<?> confirm = pool.submit(() -> {
                startGate.await();
                try {
                    holdService.confirmHold(hold.getId(), "alice");
                } catch (ConflictException | ObjectOptimisticLockingFailureException expected) {
                    // Confirm lost the race. Both exceptions become a 409.
                }
                return null;
            });
            Future<?> expire = pool.submit(() -> {
                startGate.await();
                clock.advance(Duration.ofMinutes(11));
                job.expireDueHolds();
                return null;
            });
            startGate.countDown();
            confirm.get(30, TimeUnit.SECONDS);
            expire.get(30, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }

        String result = holdStatus(hold) + "/" + seatStatus(seatId);
        assertThat(result).isIn("CONFIRMED/BOOKED", "EXPIRED/AVAILABLE");
    }

    private Long newSeatId() {
        Event event = eventService.createEvent("Expiry test", Instant.parse("2030-01-01T19:00:00Z"), 1);
        return eventService.getSeats(event.getId()).get(0).getId();
    }

    private Hold hold(Long seatId, String customerId) {
        return holdService.createHold(seatId, customerId, UUID.randomUUID().toString());
    }

    private HoldStatus holdStatus(Hold hold) {
        return holdRepository.findById(hold.getId()).orElseThrow().getStatus();
    }

    private SeatStatus seatStatus(Long seatId) {
        return seatRepository.findById(seatId).orElseThrow().getStatus();
    }
}