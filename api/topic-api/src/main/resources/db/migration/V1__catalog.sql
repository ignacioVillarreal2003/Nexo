CREATE TABLE categories (
    id          UUID DEFAULT gen_random_uuid() NOT NULL,
    slug        VARCHAR(80) NOT NULL,
    name        VARCHAR(120) NOT NULL,
    description TEXT,
    icon        VARCHAR(40),
    image_url   VARCHAR(500),
    sort_order  INT DEFAULT 0 NOT NULL,
    status      VARCHAR(20) DEFAULT 'ACTIVE' NOT NULL,
    created_at  TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at  TIMESTAMPTZ,
    created_by  VARCHAR(100),
    updated_by  VARCHAR(100),
    version     BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT categories_pkey PRIMARY KEY (id),
    CONSTRAINT ux_categories_slug UNIQUE (slug),
    CONSTRAINT chk_categories_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);

CREATE TABLE topics (
    id                    UUID DEFAULT gen_random_uuid() NOT NULL,
    category_id           UUID NOT NULL,
    slug                  VARCHAR(80) NOT NULL,
    name                  VARCHAR(120) NOT NULL,
    description           TEXT,
    icon                  VARCHAR(40),
    image_url             VARCHAR(500),
    keywords              JSONB DEFAULT '[]'::jsonb NOT NULL,
    status                VARCHAR(20) DEFAULT 'ACTIVE' NOT NULL,
    search_query          VARCHAR(500),
    minimum_relevance     numeric(3,2) DEFAULT 0.55 NOT NULL,
    maximum_items_per_run INT DEFAULT 100 NOT NULL,
    arxiv_categories      VARCHAR(200),
    created_at            TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at            TIMESTAMPTZ,
    created_by            VARCHAR(100),
    updated_by            VARCHAR(100),
    version               BIGINT DEFAULT 0 NOT NULL,
    kind                  VARCHAR(20) DEFAULT 'TOPIC' NOT NULL,
    country_code          VARCHAR(2),
    CONSTRAINT topics_pkey PRIMARY KEY (id),
    CONSTRAINT ux_topics_slug UNIQUE (slug),
    CONSTRAINT chk_topics_kind CHECK (kind IN ('TOPIC', 'COUNTRY', 'OUTLET')),
    CONSTRAINT chk_topics_minimum_relevance CHECK (((minimum_relevance >= (0)::numeric) AND (minimum_relevance <= (1)::numeric))),
    CONSTRAINT chk_topics_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT topics_category_id_fkey FOREIGN KEY (category_id) REFERENCES categories(id)
);
CREATE INDEX ix_topics_category ON topics (category_id);
CREATE INDEX ix_topics_kind ON topics (kind);

CREATE TABLE sources (
    id            UUID DEFAULT gen_random_uuid() NOT NULL,
    name          VARCHAR(120) NOT NULL,
    type          VARCHAR(30) NOT NULL,
    url           VARCHAR(1000) NOT NULL,
    max_items     INTEGER DEFAULT 15 NOT NULL,
    language      VARCHAR(5),
    min_points    INTEGER,
    status        VARCHAR(20) DEFAULT 'ACTIVE' NOT NULL,
    created_at    TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at    TIMESTAMPTZ,
    created_by    VARCHAR(100),
    updated_by    VARCHAR(100),
    version       BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT sources_pkey PRIMARY KEY (id),
    CONSTRAINT chk_sources_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT chk_sources_type CHECK (type IN ('RSS', 'RSS_SEARCH', 'ARXIV', 'HACKERNEWS', 'NEWSAPI')),
    CONSTRAINT chk_sources_max_items CHECK (max_items BETWEEN 1 AND 100)
);

CREATE TABLE topic_sources (
    topic_id  UUID NOT NULL,
    source_id UUID NOT NULL,
    CONSTRAINT topic_sources_pkey PRIMARY KEY (topic_id, source_id),
    CONSTRAINT topic_sources_source_id_fkey FOREIGN KEY (source_id) REFERENCES sources(id) ON DELETE CASCADE,
    CONSTRAINT topic_sources_topic_id_fkey FOREIGN KEY (topic_id) REFERENCES topics(id) ON DELETE CASCADE
);
CREATE INDEX ix_topic_sources_source ON topic_sources (source_id);
