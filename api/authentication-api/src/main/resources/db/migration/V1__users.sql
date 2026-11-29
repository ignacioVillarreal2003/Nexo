CREATE TABLE users (
    id                    UUID DEFAULT gen_random_uuid() NOT NULL,
    first_name            VARCHAR(100) NOT NULL,
    last_name             VARCHAR(100) NOT NULL,
    email                 VARCHAR(255) NOT NULL,
    password_hash         VARCHAR(100),
    active                BOOLEAN DEFAULT true NOT NULL,
    email_verified        BOOLEAN DEFAULT false NOT NULL,
    auth_provider         VARCHAR(20) NOT NULL,
    last_login_at         TIMESTAMPTZ,
    failed_login_attempts INT DEFAULT 0 NOT NULL,
    locked_until          TIMESTAMPTZ,
    created_at            TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at            TIMESTAMPTZ,
    created_by            VARCHAR(100),
    updated_by            VARCHAR(100),
    version               BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT users_pkey PRIMARY KEY (id),
    CONSTRAINT chk_users_auth_provider CHECK (auth_provider IN ('LOCAL', 'GOOGLE'))
);
CREATE INDEX ix_users_active ON users (active);
CREATE INDEX ix_users_created_at ON users (created_at);
CREATE UNIQUE INDEX ux_users_email ON users (lower((email)::text));

CREATE TABLE user_preferences (
    user_id      UUID NOT NULL,
    theme        VARCHAR(20) DEFAULT 'CLAUDE' NOT NULL,
    locale       VARCHAR(10) DEFAULT 'en-US' NOT NULL,
    created_at   TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at   TIMESTAMPTZ,
    version      BIGINT DEFAULT 0 NOT NULL,
    theme_mode   VARCHAR(10) DEFAULT 'LIGHT' NOT NULL,
    avatar_color VARCHAR(20),
    CONSTRAINT user_preferences_pkey PRIMARY KEY (user_id),
    CONSTRAINT chk_user_preferences_theme CHECK (theme IN ('CLAUDE', 'VIOLET_BLOOM', 'VERCEL', 'TWITTER', 'TANGERINE', 'SAGE_GARDEN', 'PASTEL_DREAMS', 'NOTEBOOK', 'NATURE', 'MODERN_MINIMAL', 'DARKMATTER', 'COSMIC_NIGHT', 'CLAYMORPHISM', 'CAFFEINE')),
    CONSTRAINT chk_user_preferences_theme_mode CHECK (theme_mode IN ('LIGHT', 'DARK')),
    CONSTRAINT user_preferences_user_id_fkey FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);

CREATE TABLE password_history (
    id            UUID DEFAULT gen_random_uuid() NOT NULL,
    user_id       UUID NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    created_at    TIMESTAMPTZ DEFAULT now() NOT NULL,
    CONSTRAINT password_history_pkey PRIMARY KEY (id),
    CONSTRAINT password_history_user_id_fkey FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX ix_password_history_user_created ON password_history (user_id, created_at DESC);

CREATE TABLE oauth_accounts (
    id               UUID DEFAULT gen_random_uuid() NOT NULL,
    user_id          UUID NOT NULL,
    provider         VARCHAR(20) NOT NULL,
    provider_user_id VARCHAR(255) NOT NULL,
    email            VARCHAR(255),
    name             VARCHAR(255),
    created_at       TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at       TIMESTAMPTZ,
    created_by       VARCHAR(100),
    updated_by       VARCHAR(100),
    version          BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT oauth_accounts_pkey PRIMARY KEY (id),
    CONSTRAINT ux_oauth_accounts_provider_user UNIQUE (provider, provider_user_id),
    CONSTRAINT ux_oauth_accounts_user_provider UNIQUE (user_id, provider),
    CONSTRAINT chk_oauth_accounts_provider CHECK (((provider)::text = 'GOOGLE'::text)),
    CONSTRAINT oauth_accounts_user_id_fkey FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
