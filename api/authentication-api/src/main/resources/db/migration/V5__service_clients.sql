CREATE TABLE service_clients (
    id           UUID DEFAULT gen_random_uuid() NOT NULL,
    name         VARCHAR(100) NOT NULL,
    description  VARCHAR(255),
    secret_hash  VARCHAR(100) NOT NULL,
    scopes       JSONB DEFAULT '[]'::jsonb NOT NULL,
    active       BOOLEAN DEFAULT true NOT NULL,
    last_used_at TIMESTAMPTZ,
    created_at   TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at   TIMESTAMPTZ,
    created_by   VARCHAR(100),
    updated_by   VARCHAR(100),
    version      BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT service_clients_pkey PRIMARY KEY (id),
    CONSTRAINT ux_service_clients_name UNIQUE (name)
);
