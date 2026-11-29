CREATE TABLE email_requests (
    id            UUID NOT NULL,
    user_id       UUID NOT NULL,
    delivery_date DATE NOT NULL,
    on_demand     BOOLEAN NOT NULL,
    status        VARCHAR(20) NOT NULL,
    requested_at  TIMESTAMPTZ NOT NULL,
    sent_at       TIMESTAMPTZ,
    item_count    INT DEFAULT 0 NOT NULL,
    created_at    TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at    TIMESTAMPTZ,
    created_by    VARCHAR(100),
    updated_by    VARCHAR(100),
    version       BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT email_requests_pkey PRIMARY KEY (id),
    CONSTRAINT chk_email_requests_status CHECK (status IN ('PENDING', 'SENT', 'EMPTY'))
);
CREATE INDEX ix_email_requests_pending ON email_requests (requested_at) WHERE ((status)::text = 'PENDING');
CREATE INDEX ix_email_requests_user ON email_requests (user_id, delivery_date);

CREATE TABLE outbox_events (
    id             UUID NOT NULL,
    aggregate_type VARCHAR(64) NOT NULL,
    aggregate_id   VARCHAR(255) NOT NULL,
    event_type     VARCHAR(128) NOT NULL,
    topic          VARCHAR(255) NOT NULL,
    correlation_id VARCHAR(64),
    payload        JSONB NOT NULL,
    created_at     TIMESTAMPTZ DEFAULT now() NOT NULL,
    published_at   TIMESTAMPTZ,
    attempts       INT DEFAULT 0 NOT NULL,
    last_error     VARCHAR(2000),
    next_attempt_at TIMESTAMPTZ,
    CONSTRAINT outbox_events_pkey PRIMARY KEY (id)
);
CREATE INDEX ix_outbox_events_pending ON outbox_events (created_at) WHERE (published_at IS NULL);
