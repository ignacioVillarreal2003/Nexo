CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE pipeline_runs (
    id              UUID NOT NULL,
    trigger_type    VARCHAR(20) NOT NULL,
    status          VARCHAR(20) NOT NULL,
    started_at      TIMESTAMPTZ DEFAULT now() NOT NULL,
    finished_at     TIMESTAMPTZ,
    topics_planned  INT DEFAULT 0 NOT NULL,
    items_collected INT DEFAULT 0 NOT NULL,
    items_processed INT DEFAULT 0 NOT NULL,
    items_published INT DEFAULT 0 NOT NULL,
    items_duplicate INT DEFAULT 0 NOT NULL,
    items_rejected  INT DEFAULT 0 NOT NULL,
    items_failed    INT DEFAULT 0 NOT NULL,
    notes           VARCHAR(2000),
    CONSTRAINT pipeline_runs_pkey PRIMARY KEY (id),
    CONSTRAINT chk_pipeline_runs_status CHECK (status IN ('RUNNING', 'COMPLETED', 'PARTIAL', 'FAILED')),
    CONSTRAINT chk_pipeline_runs_trigger CHECK (trigger_type IN ('SCHEDULED', 'MANUAL'))
);
CREATE INDEX ix_pipeline_runs_started ON pipeline_runs (started_at DESC);

CREATE TABLE pipeline_errors (
    id         UUID NOT NULL,
    run_id     UUID,
    stage      VARCHAR(30) NOT NULL,
    source     VARCHAR(300),
    topic_id   UUID,
    message    VARCHAR(4000) NOT NULL,
    created_at TIMESTAMPTZ DEFAULT now() NOT NULL,
    CONSTRAINT pipeline_errors_pkey PRIMARY KEY (id),
    CONSTRAINT pipeline_errors_run_id_fkey FOREIGN KEY (run_id) REFERENCES pipeline_runs(id) ON DELETE SET NULL
);
CREATE INDEX ix_pipeline_errors_created ON pipeline_errors (created_at DESC);
CREATE INDEX ix_pipeline_errors_run ON pipeline_errors (run_id);
