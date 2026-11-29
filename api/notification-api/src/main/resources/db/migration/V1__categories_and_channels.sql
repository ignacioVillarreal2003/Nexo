CREATE TABLE notification_categories (
    code         VARCHAR(80) NOT NULL,
    name         VARCHAR(100) NOT NULL,
    description  VARCHAR(255),
    is_mandatory BOOLEAN DEFAULT false NOT NULL,
    created_at   TIMESTAMPTZ DEFAULT now() NOT NULL,
    CONSTRAINT notification_categories_pkey PRIMARY KEY (code)
);

CREATE TABLE notification_channels (
    code       VARCHAR(20) NOT NULL,
    name       VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ DEFAULT now() NOT NULL,
    CONSTRAINT notification_channels_pkey PRIMARY KEY (code)
);

INSERT INTO notification_categories (code, name, description, is_mandatory) VALUES
    ('AUTHENTICATION_SECURITY', 'Authentication - Security', 'Account security notifications (email verification, password reset/changed). Always delivered.', true),
    ('DELIVERY_DAILY_DIGEST', 'Daily digest', 'Your daily selection of new content is ready (in-app notice and email summary).', false),
    ('DELIVERY_ON_DEMAND', 'Requested digest', 'The news of your day, sent when you ask for it with "Email it to me".', true),
    ('SYSTEM', 'System', 'Platform/system notifications.', false);

INSERT INTO notification_channels (code, name) VALUES
    ('EMAIL', 'Email'),
    ('IN_APP', 'In-app');
