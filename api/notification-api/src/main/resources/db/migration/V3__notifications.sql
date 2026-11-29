CREATE TABLE notifications (
    id           UUID DEFAULT gen_random_uuid() NOT NULL,
    recipient_id UUID NOT NULL,
    created_by   UUID,
    category     VARCHAR(80) NOT NULL,
    type         VARCHAR(40) NOT NULL,
    severity     VARCHAR(20) DEFAULT 'INFO' NOT NULL,
    priority     SMALLINT DEFAULT 0 NOT NULL,
    group_key    VARCHAR(200),
    target_type  VARCHAR(40),
    target_id    UUID,
    title        VARCHAR(255) NOT NULL,
    body         VARCHAR(2000),
    data         JSONB,
    scheduled_at TIMESTAMPTZ,
    expires_at   TIMESTAMPTZ,
    read_at      TIMESTAMPTZ,
    deleted_at   TIMESTAMPTZ,
    created_at   TIMESTAMPTZ DEFAULT now() NOT NULL,
    CONSTRAINT notifications_pkey PRIMARY KEY (id),
    CONSTRAINT chk_notifications_severity CHECK (severity IN ('INFO', 'SUCCESS', 'WARNING', 'ERROR')),
    CONSTRAINT notifications_category_fkey FOREIGN KEY (category) REFERENCES notification_categories(code)
);
CREATE INDEX ix_notifications_category ON notifications (recipient_id, category) WHERE (deleted_at IS NULL);
CREATE INDEX ix_notifications_created_at ON notifications (created_at);
CREATE INDEX ix_notifications_expires_at ON notifications (expires_at) WHERE ((expires_at IS NOT NULL) AND (deleted_at IS NULL));
CREATE INDEX ix_notifications_group ON notifications (recipient_id, group_key) WHERE ((group_key IS NOT NULL) AND (deleted_at IS NULL));
CREATE INDEX ix_notifications_recipient ON notifications (recipient_id, created_at DESC) WHERE (deleted_at IS NULL);
CREATE INDEX ix_notifications_scheduled_at ON notifications (scheduled_at) WHERE ((scheduled_at IS NOT NULL) AND (deleted_at IS NULL));
CREATE INDEX ix_notifications_unread ON notifications (recipient_id) WHERE ((read_at IS NULL) AND (deleted_at IS NULL));

CREATE TABLE notification_dispatches (
    id              UUID DEFAULT gen_random_uuid() NOT NULL,
    notification_id UUID,
    message_id      UUID NOT NULL,
    correlation_id  VARCHAR(64),
    recipient_id    UUID,
    channel         VARCHAR(20) NOT NULL,
    status          VARCHAR(20) DEFAULT 'PENDING' NOT NULL,
    attempts        INT DEFAULT 0 NOT NULL,
    last_error      VARCHAR(500),
    sent_at         TIMESTAMPTZ,
    failed_at       TIMESTAMPTZ,
    created_at      TIMESTAMPTZ DEFAULT now() NOT NULL,
    CONSTRAINT notification_dispatches_pkey PRIMARY KEY (id),
    CONSTRAINT chk_notification_dispatches_status CHECK (status IN ('PENDING', 'SENT', 'FAILED', 'DELIVERED')),
    CONSTRAINT notification_dispatches_channel_fkey FOREIGN KEY (channel) REFERENCES notification_channels(code),
    CONSTRAINT notification_dispatches_notification_id_fkey FOREIGN KEY (notification_id) REFERENCES notifications(id) ON DELETE CASCADE
);
CREATE INDEX ix_notification_dispatches_correlation ON notification_dispatches (correlation_id) WHERE (correlation_id IS NOT NULL);
CREATE INDEX ix_notification_dispatches_notification ON notification_dispatches (notification_id) WHERE (notification_id IS NOT NULL);
CREATE INDEX ix_notification_dispatches_recipient ON notification_dispatches (recipient_id, created_at DESC);
