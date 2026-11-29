CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE deliveries (
    id                  UUID DEFAULT gen_random_uuid() NOT NULL,
    user_id             UUID NOT NULL,
    content_id          UUID NOT NULL,
    topic_id            UUID NOT NULL,
    topic_name          VARCHAR(120),
    delivery_date       DATE NOT NULL,
    delivered_at        TIMESTAMPTZ DEFAULT now() NOT NULL,
    read_at             TIMESTAMPTZ,
    title               VARCHAR(500) NOT NULL,
    summary             VARCHAR(5000) NOT NULL,
    original_url        VARCHAR(2000) NOT NULL,
    source_name         VARCHAR(200),
    image_url           VARCHAR(2000),
    publication_date    TIMESTAMPTZ,
    collected_at        TIMESTAMPTZ,
    relation            VARCHAR(20) DEFAULT 'NEW' NOT NULL,
    related_content_id  UUID,
    embedding           vector(384),
    created_at          TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at          TIMESTAMPTZ,
    created_by          VARCHAR(100),
    updated_by          VARCHAR(100),
    version             BIGINT DEFAULT 0 NOT NULL,
    emailed_at          TIMESTAMPTZ,
    title_en            VARCHAR(500),
    summary_en          VARCHAR(5000),
    detailed_summary    TEXT,
    detailed_summary_en TEXT,
    key_points          JSONB DEFAULT '[]'::jsonb NOT NULL,
    key_points_en       JSONB DEFAULT '[]'::jsonb NOT NULL,
    why_it_matters      VARCHAR(1500),
    why_it_matters_en   VARCHAR(1500),
    reading_minutes     INT,
    brief_ready         BOOLEAN DEFAULT false NOT NULL,
    CONSTRAINT deliveries_pkey PRIMARY KEY (id),
    CONSTRAINT ux_deliveries_user_content UNIQUE (user_id, content_id),
    CONSTRAINT chk_deliveries_relation CHECK (relation IN ('NEW', 'UPDATE'))
);
CREATE INDEX ix_deliveries_pending_email ON deliveries (user_id, delivered_at) WHERE (emailed_at IS NULL);
CREATE INDEX ix_deliveries_user_date ON deliveries (user_id, delivery_date DESC);
CREATE INDEX ix_deliveries_user_delivered ON deliveries (user_id, delivered_at DESC);
CREATE INDEX ix_deliveries_without_brief ON deliveries (delivered_at DESC) WHERE (brief_ready = false);

CREATE TABLE delivery_runs (
    id                 UUID NOT NULL,
    trigger_type       VARCHAR(20) NOT NULL,
    status             VARCHAR(20) NOT NULL,
    started_at         TIMESTAMPTZ DEFAULT now() NOT NULL,
    finished_at        TIMESTAMPTZ,
    users_processed    INT DEFAULT 0 NOT NULL,
    deliveries_created INT DEFAULT 0 NOT NULL,
    errors             INT DEFAULT 0 NOT NULL,
    notes              VARCHAR(2000),
    CONSTRAINT delivery_runs_pkey PRIMARY KEY (id)
);
CREATE INDEX ix_delivery_runs_started ON delivery_runs (started_at DESC);
