CREATE TABLE user_contacts (
    user_id    UUID NOT NULL,
    email      VARCHAR(255) NOT NULL,
    first_name VARCHAR(100),
    last_name  VARCHAR(100),
    locale     VARCHAR(10),
    created_at TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at TIMESTAMPTZ DEFAULT now() NOT NULL,
    CONSTRAINT user_contacts_pkey PRIMARY KEY (user_id)
);

CREATE TABLE notification_channel_preferences (
    user_id    UUID NOT NULL,
    channel    VARCHAR(20) NOT NULL,
    enabled    BOOLEAN DEFAULT true NOT NULL,
    updated_by UUID,
    created_at TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at TIMESTAMPTZ DEFAULT now() NOT NULL,
    version    BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT notification_channel_preferences_pkey PRIMARY KEY (user_id, channel),
    CONSTRAINT notification_channel_preferences_channel_fkey FOREIGN KEY (channel) REFERENCES notification_channels(code)
);

CREATE TABLE notification_category_channel_preferences (
    user_id    UUID NOT NULL,
    category   VARCHAR(80) NOT NULL,
    channel    VARCHAR(20) NOT NULL,
    enabled    BOOLEAN NOT NULL,
    updated_by UUID,
    created_at TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at TIMESTAMPTZ DEFAULT now() NOT NULL,
    version    BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT notification_category_channel_preferences_pkey PRIMARY KEY (user_id, category, channel),
    CONSTRAINT notification_category_channel_preferences_category_fkey FOREIGN KEY (category) REFERENCES notification_categories(code),
    CONSTRAINT notification_category_channel_preferences_channel_fkey FOREIGN KEY (channel) REFERENCES notification_channels(code)
);
