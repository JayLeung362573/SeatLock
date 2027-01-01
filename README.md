# SeatLock

[![CI](https://github.com/JayLeung362573/SeatLock/actions/workflows/ci.yml/badge.svg)](https://github.com/JayLeung362573/SeatLock/actions/workflows/ci.yml)

A seat reservation API that never sells the same seat twice, even when many customers request it at once. Customers hold a seat for 10 minutes, then confirm it or lose it.

**Stack:** Java 21, Spring Boot 4, Spring Data JPA, PostgreSQL 17, Flyway, JUnit 5, Testcontainers, Docker, GitHub Actions, AWS (EC2, RDS)

## The hard parts

| Problem | Solution |
|---|---|
| Two customers request the last seat at the same moment | Optimistic locking (`@Version`), backed by a partial unique index in PostgreSQL. One request gets 201, the others get 409. |
| A client times out and retries the same request | An `Idempotency-Key` header. Retries return the original hold, even when they arrive at the same time. |
| A customer never confirms | A background job releases expired holds every 30 seconds. Confirming also checks the deadline, so a late job can't cause a wrong booking. |

Integration tests send 50 simultaneous HTTP requests to a real PostgreSQL database to check the first two.

## Architecture

```mermaid
flowchart LR
    client[Client] -->|HTTP| app
    subgraph AWS
        subgraph EC2
            app[SeatLock container]
        end
        app -->|port 5432| db[(RDS PostgreSQL)]
    end
    repo[GitHub] -->|push to main| ci[GitHub Actions: test and build]
    ci -->|publish image| ghcr[GitHub Container Registry]
    ghcr -->|docker pull| app
```

Inside the app: controller → service → repository → PostgreSQL. The database has no public access and accepts connections only from the app server's security group. See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for details.

## API

| Method and path | Purpose |
|---|---|
| `POST /api/events` | Create an event with 1-500 seats |
| `GET /api/events/{id}/seats` | List seats and their status |
| `POST /api/holds` | Hold a seat (requires an `Idempotency-Key` header) |
| `POST /api/holds/{id}/confirm` | Confirm a hold |

Hold a seat:

```bash
curl -X POST localhost:8080/api/holds \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: request-1" \
  -d '{"seatId": 1, "customerId": "alice"}'
```

If someone else already holds it, the response is `409 Conflict`:

```json
{"title": "Conflict", "status": 409, "detail": "Seat 1 is HELD"}
```

## Run locally

Requires Docker.

```bash
docker compose up --build -d
curl localhost:8080/actuator/health
```

Run the tests (requires Java 21 and Docker):

```bash
./mvnw test
```

## Limitations

- There is no login. Requests carry a `customerId`, so the AWS deployment is not open to the public.
- CI publishes the image, but updating the server is a manual step.