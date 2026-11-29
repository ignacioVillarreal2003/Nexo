CREATE TABLE user_sessions (
    id             UUID DEFAULT gen_random_uuid() NOT NULL,
    user_id        UUID NOT NULL,
    ip_address     VARCHAR(45),
    user_agent     VARCHAR(512),
    device_name    VARCHAR(255),
    remember_me    BOOLEAN DEFAULT false NOT NULL,
    last_active_at TIMESTAMPTZ,
    expires_at     TIMESTAMPTZ NOT NULL,
    revoked_at     TIMESTAMPTZ,
    created_at     TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at     TIMESTAMPTZ,
    created_by     VARCHAR(100),
    updated_by     VARCHAR(100),
    version        BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT user_sessions_pkey PRIMARY KEY (id),
    CONSTRAINT user_sessions_user_id_fkey FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX ix_user_sessions_expires_at ON user_sessions (expires_at);
CREATE INDEX ix_user_sessions_user_id ON user_sessions (user_id);

CREATE TABLE refresh_tokens (
    id         UUID DEFAULT gen_random_uuid() NOT NULL,
    token_hash VARCHAR(64) NOT NULL,
    user_id    UUID NOT NULL,
    session_id UUID NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    user_agent VARCHAR(512),
    created_at TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at TIMESTAMPTZ,
    created_by VARCHAR(100),
    updated_by VARCHAR(100),
    version    BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT refresh_tokens_pkey PRIMARY KEY (id),
    CONSTRAINT ux_refresh_tokens_token_hash UNIQUE (token_hash),
    CONSTRAINT refresh_tokens_session_id_fkey FOREIGN KEY (session_id) REFERENCES user_sessions(id) ON DELETE CASCADE,
    CONSTRAINT refresh_tokens_user_id_fkey FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX ix_refresh_tokens_expires_at ON refresh_tokens (expires_at);
CREATE INDEX ix_refresh_tokens_session_id ON refresh_tokens (session_id);
CREATE INDEX ix_refresh_tokens_user_id ON refresh_tokens (user_id);

CREATE TABLE login_attempts (
    id             UUID DEFAULT gen_random_uuid() NOT NULL,
    email          VARCHAR(255) NOT NULL,
    ip_address     VARCHAR(45),
    user_agent     VARCHAR(512),
    successful     BOOLEAN NOT NULL,
    failure_reason VARCHAR(100),
    created_at     TIMESTAMPTZ DEFAULT now() NOT NULL,
    CONSTRAINT login_attempts_pkey PRIMARY KEY (id)
);
CREATE INDEX ix_login_attempts_email_created ON login_attempts (email, created_at DESC);
CREATE INDEX ix_login_attempts_ip_created ON login_attempts (ip_address, created_at DESC);
