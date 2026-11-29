CREATE TABLE user_event_outbox (
    id             UUID DEFAULT gen_random_uuid() NOT NULL,
    event_type     VARCHAR(50) NOT NULL,
    user_id        UUID NOT NULL,
    email          VARCHAR(255),
    occurred_at    TIMESTAMPTZ DEFAULT now() NOT NULL,
    published_at   TIMESTAMPTZ,
    attempts       INT DEFAULT 0 NOT NULL,
    created_at     TIMESTAMPTZ DEFAULT now() NOT NULL,
    first_name     VARCHAR(100),
    last_name      VARCHAR(100),
    locale         VARCHAR(10),
    correlation_id VARCHAR(64),
    last_error     VARCHAR(2000),
    next_attempt_at TIMESTAMPTZ,
    CONSTRAINT user_event_outbox_pkey PRIMARY KEY (id)
);
CREATE INDEX ix_user_event_outbox_pending ON user_event_outbox (occurred_at) WHERE (published_at IS NULL);
CREATE INDEX ix_user_event_outbox_published ON user_event_outbox (published_at) WHERE (published_at IS NOT NULL);

CREATE TABLE notification_command_outbox (
    id             UUID DEFAULT gen_random_uuid() NOT NULL,
    recipient_key  VARCHAR(255) NOT NULL,
    payload        TEXT NOT NULL,
    occurred_at    TIMESTAMPTZ DEFAULT now() NOT NULL,
    published_at   TIMESTAMPTZ,
    attempts       INT DEFAULT 0 NOT NULL,
    created_at     TIMESTAMPTZ DEFAULT now() NOT NULL,
    correlation_id VARCHAR(64),
    last_error     VARCHAR(2000),
    next_attempt_at TIMESTAMPTZ,
    CONSTRAINT notification_command_outbox_pkey PRIMARY KEY (id)
);
CREATE INDEX ix_notification_command_outbox_pending ON notification_command_outbox (occurred_at) WHERE (published_at IS NULL);
CREATE INDEX ix_notification_command_outbox_published ON notification_command_outbox (published_at) WHERE (published_at IS NOT NULL);

CREATE TABLE audit_logs (
    id            UUID DEFAULT gen_random_uuid() NOT NULL,
    user_id       UUID,
    user_email    VARCHAR(255),
    action        VARCHAR(128) NOT NULL,
    resource_type VARCHAR(64),
    resource_id   VARCHAR(255),
    details       JSONB,
    ip_address    VARCHAR(45),
    user_agent    VARCHAR(512),
    result        VARCHAR(20) NOT NULL,
    request_id    VARCHAR(64),
    created_at    TIMESTAMPTZ DEFAULT now() NOT NULL,
    CONSTRAINT audit_logs_pkey PRIMARY KEY (id),
    CONSTRAINT chk_audit_logs_result CHECK (result IN ('SUCCESS', 'FAILURE'))
);
CREATE INDEX ix_audit_logs_action_created ON audit_logs (action, created_at DESC);
CREATE INDEX ix_audit_logs_created_at ON audit_logs (created_at DESC);
CREATE INDEX ix_audit_logs_result_created ON audit_logs (result, created_at DESC);
CREATE INDEX ix_audit_logs_user_created ON audit_logs (user_id, created_at DESC);

CREATE TABLE shedlock (
    name       VARCHAR(64) NOT NULL,
    lock_until TIMESTAMP NOT NULL,
    locked_at  TIMESTAMP NOT NULL,
    locked_by  VARCHAR(255) NOT NULL,
    CONSTRAINT shedlock_pkey PRIMARY KEY (name)
);
