-- Fase 5B: per-attempt webhook delivery history.
-- webhook_deliveries keeps aggregate retry state (attempt_count/next_retry_at);
-- webhook_attempts records every attempt (ke-n, time, status, response code)
-- so replay and retry behaviour are auditable after the fact.

CREATE TABLE webhook_attempts (
    id             BIGSERIAL PRIMARY KEY,
    delivery_id    BIGINT NOT NULL REFERENCES webhook_deliveries(id) ON DELETE CASCADE,
    attempt_number INTEGER NOT NULL,
    status         VARCHAR(32) NOT NULL,
    response_code  INTEGER,
    error_message  VARCHAR(1024),
    attempted_at   TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at     TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

