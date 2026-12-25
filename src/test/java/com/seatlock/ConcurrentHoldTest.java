package com.seatlock;

import com.jayway.jsonpath.JsonPath;
import com.seatlock.entity.Event;
import com.seatlock.entity.HoldStatus;
import com.seatlock.entity.Seat;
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
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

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

    // Step 6: different customers, different keys, one seat → exactly one winner
    @RepeatedTest(5)
    void fiftyConcurrentHoldsOnOneSeatProduceExactlyOneWinner() throws Exception {
        Long seatId = newSeatIds(1).get(0);

        List<HttpResponse<String>> responses =
                race(i -> sendHold(seatId, "customer-" + i, UUID.randomUUID().toString()));

        Map<Integer, Long> counts = statusCounts(responses);
        assertThat(counts).as("HTTP status counts: %s", counts)
                .containsOnlyKeys(201, 409)
                .containsEntry(201, 1L);
        assertThat(seatRepository.findById(seatId).orElseThrow().getStatus()).isEqualTo(SeatStatus.HELD);
        assertThat(holdRepository.countBySeatIdAndStatus(seatId, HoldStatus.ACTIVE)).isEqualTo(1);
    }

    // Step 7: the same request retried concurrently → everyone gets the same hold
    @RepeatedTest(5)
    void concurrentRetriesWithSameKeyAllGetTheSameHold() throws Exception {
        Long seatId = newSeatIds(1).get(0);
        String key = UUID.randomUUID().toString();

        List<HttpResponse<String>> responses = race(i -> sendHold(seatId, "alice", key));

        Map<Integer, Long> counts = statusCounts(responses);
        assertThat(counts).as("HTTP status counts: %s", counts)
                .containsOnlyKeys(201);
        Set<Object> holdIds = responses.stream()
                .map(response -> JsonPath.read(response.body(), "$.id"))
                .collect(Collectors.toSet());
        assertThat(holdIds).as("distinct hold ids").hasSize(1);
        assertThat(holdRepository.countBySeatIdAndStatus(seatId, HoldStatus.ACTIVE)).isEqualTo(1);
    }

    // Step 7: one key reused for different seats concurrently → one hold, the rest 409
    @RepeatedTest(5)
    void sameKeyRacingForDifferentSeatsCreatesOnlyOneHold() throws Exception {
        List<Long> seatIds = newSeatIds(THREADS);
        String key = UUID.randomUUID().toString();

        List<HttpResponse<String>> responses = race(i -> sendHold(seatIds.get(i), "alice", key));

        Map<Integer, Long> counts = statusCounts(responses);
        assertThat(counts).as("HTTP status counts: %s", counts)
                .containsOnlyKeys(201, 409)
                .containsEntry(201, 1L);
        long heldSeats = seatRepository.findAllById(seatIds).stream()
                .filter(seat -> seat.getStatus() == SeatStatus.HELD)
                .count();
        assertThat(heldSeats).as("seats left HELD").isEqualTo(1);
    }

    // --- helpers ---

    @FunctionalInterface
    private interface RequestSender {
        HttpResponse<String> send(int threadIndex) throws Exception;
    }

    /** Releases all threads at once and collects every response. */
    private List<HttpResponse<String>> race(RequestSender sender) throws Exception {
        CountDownLatch startGate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            List<Future<HttpResponse<String>>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                int index = i;
                futures.add(pool.submit(() -> {
                    startGate.await();
                    return sender.send(index);
                }));
            }
            startGate.countDown();

            List<HttpResponse<String>> responses = new ArrayList<>();
            for (Future<HttpResponse<String>> future : futures) {
                responses.add(future.get(30, TimeUnit.SECONDS));
            }
            return responses;
        } finally {
            pool.shutdownNow();
        }
    }

    private Map<Integer, Long> statusCounts(List<HttpResponse<String>> responses) {
        return responses.stream().collect(Collectors.groupingBy(
                HttpResponse::statusCode, TreeMap::new, Collectors.counting()));
    }

    private List<Long> newSeatIds(int count) {
        Event event = eventService.createEvent("Race test", Instant.parse("2030-01-01T19:00:00Z"), count);
        return eventService.getSeats(event.getId()).stream().map(Seat::getId).toList();
    }

    private HttpResponse<String> sendHold(Long seatId, String customerId, String key) throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/holds"))
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", key)
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {"seatId": %d, "customerId": "%s"}
                        """.formatted(seatId, customerId)))
                .build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }
}