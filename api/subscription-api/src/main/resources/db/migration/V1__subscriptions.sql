CREATE TABLE subscriptions (
    id                  UUID DEFAULT gen_random_uuid() NOT NULL,
    user_id             UUID NOT NULL,
    topic_id            UUID NOT NULL,
    status              VARCHAR(20) DEFAULT 'ACTIVE' NOT NULL,
    subscribed_at       TIMESTAMPTZ DEFAULT now() NOT NULL,
    created_at          TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at          TIMESTAMPTZ,
    created_by          VARCHAR(100),
    updated_by          VARCHAR(100),
    version             BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT subscriptions_pkey PRIMARY KEY (id),
    CONSTRAINT ux_subscriptions_user_topic UNIQUE (user_id, topic_id),
    CONSTRAINT chk_subscriptions_status CHECK (status IN ('ACTIVE', 'CANCELLED'))
);
CREATE INDEX ix_subscriptions_topic_active ON subscriptions (topic_id) WHERE ((status)::text = 'ACTIVE');
CREATE INDEX ix_subscriptions_user ON subscriptions (user_id);

CREATE TABLE delivery_settings (
    user_id             UUID NOT NULL,
    timezone            VARCHAR(64) NOT NULL,
    delivery_hour       INT NOT NULL,
    paused              BOOLEAN DEFAULT false NOT NULL,
    created_at          TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at          TIMESTAMPTZ,
    version             BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT delivery_settings_pkey PRIMARY KEY (user_id),
    CONSTRAINT chk_delivery_settings_hour CHECK (((delivery_hour >= 0) AND (delivery_hour <= 23)))
);
