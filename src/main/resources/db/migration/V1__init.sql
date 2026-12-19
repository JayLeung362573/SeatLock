CREATE TABLE events (
    id          BIGSERIAL PRIMARY KEY,
    name        VARCHAR(200) NOT NULL,
    starts_at   TIMESTAMPTZ  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE TABLE seats (
    id           BIGSERIAL PRIMARY KEY,
    event_id     BIGINT      NOT NULL REFERENCES events(id),
    seat_number  INTEGER     NOT NULL CHECK (seat_number > 0),
    status       VARCHAR(20) NOT NULL CHECK (status IN ('AVAILABLE', 'HELD', 'BOOKED')),
    version      BIGINT      NOT NULL DEFAULT 0,
    UNIQUE (event_id, seat_number)
);

CREATE TABLE holds (
    id               BIGSERIAL PRIMARY KEY,
    seat_id          BIGINT       NOT NULL REFERENCES seats(id),
    customer_id      VARCHAR(100) NOT NULL,
    idempotency_key  VARCHAR(100) NOT NULL UNIQUE,
    status           VARCHAR(20)  NOT NULL CHECK (status IN ('ACTIVE', 'CONFIRMED', 'EXPIRED', 'RELEASED')),
    expires_at       TIMESTAMPTZ  NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CHECK (expires_at > created_at)
);

-- Safety net: a seat can have at most one live hold, even if app logic has a bug
CREATE UNIQUE INDEX uq_holds_one_live_per_seat
    ON holds (seat_id) WHERE status IN ('ACTIVE', 'CONFIRMED');

-- Makes the expiry job's query fast: WHERE status = 'ACTIVE' AND expires_at < now()
CREATE INDEX idx_holds_active_expires_at
    ON holds (expires_at) WHERE status = 'ACTIVE';