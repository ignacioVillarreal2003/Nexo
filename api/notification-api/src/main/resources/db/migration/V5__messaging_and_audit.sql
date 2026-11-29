CREATE TABLE processed_messages (
    message_id   UUID NOT NULL,
    processed_at TIMESTAMPTZ DEFAULT now() NOT NULL,
    CONSTRAINT processed_messages_pkey PRIMARY KEY (message_id)
);
CREATE INDEX ix_processed_messages_processed_at ON processed_messages (processed_at);

CREATE TABLE audit_logs (
    id            UUID DEFAULT gen_random_uuid() NOT NULL,
    user_id       UUID NOT NULL,
    action        VARCHAR(128) NOT NULL,
    request_id    VARCHAR(64),
    created_at    TIMESTAMPTZ DEFAULT now() NOT NULL,
    result        VARCHAR(16) NOT NULL,
    details       JSONB,
    resource_type VARCHAR(64),
    resource_id   VARCHAR(255),
    ip_address    VARCHAR(45),
    user_email    VARCHAR(255),
    user_agent    VARCHAR(512),
    CONSTRAINT audit_logs_pkey PRIMARY KEY (id),
    CONSTRAINT chk_audit_logs_result CHECK (result IN ('SUCCESS', 'FAILURE'))
);
CREATE INDEX ix_audit_logs_created_at ON audit_logs (created_at);
CREATE INDEX ix_audit_logs_resource ON audit_logs (resource_id) WHERE (resource_id IS NOT NULL);
CREATE INDEX ix_audit_logs_result ON audit_logs (result);
CREATE INDEX ix_audit_logs_user ON audit_logs (user_id, created_at DESC);

CREATE TABLE shedlock (
    name       VARCHAR(64) NOT NULL,
    lock_until TIMESTAMP NOT NULL,
    locked_at  TIMESTAMP NOT NULL,
    locked_by  VARCHAR(255) NOT NULL,
    CONSTRAINT shedlock_pkey PRIMARY KEY (name)
);
