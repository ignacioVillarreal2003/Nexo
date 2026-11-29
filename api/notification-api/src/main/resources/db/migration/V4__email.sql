CREATE TABLE email_outbox (
    id              UUID DEFAULT gen_random_uuid() NOT NULL,
    dispatch_id     UUID,
    category        VARCHAR(80),
    recipient       VARCHAR(255) NOT NULL,
    subject         VARCHAR(255) NOT NULL,
    body            TEXT NOT NULL,
    attempts        INT DEFAULT 0 NOT NULL,
    next_attempt_at TIMESTAMPTZ DEFAULT now() NOT NULL,
    created_at      TIMESTAMPTZ DEFAULT now() NOT NULL,
    published_at    TIMESTAMPTZ,
    last_error      VARCHAR(2000),
    correlation_id  VARCHAR(64),
    CONSTRAINT email_outbox_pkey PRIMARY KEY (id),
    CONSTRAINT email_outbox_category_fkey FOREIGN KEY (category) REFERENCES notification_categories(code),
    CONSTRAINT email_outbox_dispatch_id_fkey FOREIGN KEY (dispatch_id) REFERENCES notification_dispatches(id) ON DELETE CASCADE
);
CREATE INDEX ix_email_outbox_pending ON email_outbox (next_attempt_at) WHERE (published_at IS NULL);
CREATE INDEX ix_email_outbox_published ON email_outbox (published_at) WHERE (published_at IS NOT NULL);
