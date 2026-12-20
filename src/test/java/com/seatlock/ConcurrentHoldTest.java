package com.seatlock;

import com.seatlock.entity.Event;
import com.seatlock.entity.HoldStatus;
import com.seatlock.entity.SeatStatus;
import com.seatlock.repository.HoldRepository;
import com.seatlock.repository.SeatRepository;
import com.seatlock.service.EventService;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ConcurrentHoldTest {

    private static final int THREADS = 50;

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private EventService eventService;

    @Autowired
    private SeatRepository seatRepository;

    @Autowired
    private HoldRepository holdRepository;

    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .build();

    @RepeatedTest(5)
    void fiftyConcurrentHoldsOnOneSeatProduceExactlyOneWinner() throws Exception {
        Long seatId = newSeatId();
        CountDownLatch startGate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);

        Map<Integer, Integer> statusCounts = new TreeMap<>();
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                String customerId = "customer-" + i;
                results.add(pool.submit(() -> {
                    startGate.await();
                    return sendHold(seatId, customerId);
                }));
            }
            startGate.countDown();

            for (Future<Integer> result : results) {
                statusCounts.merge(result.get(30, TimeUnit.SECONDS), 1, Integer::sum);
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(statusCounts)
                .as("HTTP status counts: %s", statusCounts)
                .containsOnlyKeys(201, 409)
                .containsEntry(201, 1);
        assertThat(seatRepository.findById(seatId).orElseThrow().getStatus())
                .isEqualTo(SeatStatus.HELD);
        assertThat(holdRepository.countBySeatIdAndStatus(seatId, HoldStatus.ACTIVE))
                .isEqualTo(1);
    }

    private Long newSeatId() {
        Event event = eventService.createEvent("Race test", Instant.parse("2030-01-01T19:00:00Z"), 1);
        return eventService.getSeats(event.getId()).get(0).getId();
    }

    private int sendHold(Long seatId, String customerId) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/holds"))
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"seatId": %d, "customerId": "%s"}
                        """.formatted(seatId, customerId)))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}