CREATE TABLE permissions (
    id          UUID DEFAULT gen_random_uuid() NOT NULL,
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(255),
    category    VARCHAR(50),
    created_at  TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at  TIMESTAMPTZ,
    created_by  VARCHAR(100),
    updated_by  VARCHAR(100),
    version     BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT permissions_pkey PRIMARY KEY (id),
    CONSTRAINT ux_permissions_name UNIQUE (name)
);

CREATE TABLE roles (
    id          UUID DEFAULT gen_random_uuid() NOT NULL,
    name        VARCHAR(50) NOT NULL,
    description VARCHAR(255),
    created_at  TIMESTAMPTZ DEFAULT now() NOT NULL,
    updated_at  TIMESTAMPTZ,
    created_by  VARCHAR(100),
    updated_by  VARCHAR(100),
    version     BIGINT DEFAULT 0 NOT NULL,
    CONSTRAINT roles_pkey PRIMARY KEY (id),
    CONSTRAINT ux_roles_name UNIQUE (name)
);

CREATE TABLE role_permissions (
    role_id       UUID NOT NULL,
    permission_id UUID NOT NULL,
    CONSTRAINT role_permissions_pkey PRIMARY KEY (role_id, permission_id),
    CONSTRAINT role_permissions_permission_id_fkey FOREIGN KEY (permission_id) REFERENCES permissions(id) ON DELETE CASCADE,
    CONSTRAINT role_permissions_role_id_fkey FOREIGN KEY (role_id) REFERENCES roles(id) ON DELETE CASCADE
);
CREATE INDEX ix_role_permissions_permission_id ON role_permissions (permission_id);

CREATE TABLE user_roles (
    user_id UUID NOT NULL,
    role_id UUID NOT NULL,
    CONSTRAINT user_roles_pkey PRIMARY KEY (user_id, role_id),
    CONSTRAINT user_roles_role_id_fkey FOREIGN KEY (role_id) REFERENCES roles(id) ON DELETE CASCADE,
    CONSTRAINT user_roles_user_id_fkey FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
);
CREATE INDEX ix_user_roles_role_id ON user_roles (role_id);

INSERT INTO permissions (id, name, description, category, updated_at, created_by, updated_by, version) VALUES
    ('b7146df6-e55b-4262-8a47-1f2122c83080', 'AI_ANALYZE', 'Call the AI analysis service (service scope)', 'AI', NULL, 'system', NULL, 0),
    ('caadb1a1-058a-4394-a9f1-3845f330815e', 'AUDIT_READ', 'Query audit logs', 'AUDIT', NULL, 'system', NULL, 0),
    ('5a2abff1-2f78-4fdf-b9c5-77fb1c28195c', 'TOPIC_MANAGE', 'Create, update and deactivate categories, topics and sources', 'CATALOG', NULL, 'system', NULL, 0),
    ('05dba2ad-cea9-4d6a-b73c-362ff5ce37ef', 'TOPIC_PLAN_READ', 'Read the collection plan and topic references (service scope)', 'CATALOG', NULL, 'system', NULL, 0),
    ('6a44a125-1539-4280-a01c-2e1caa0a2d7c', 'CONTENT_CANDIDATE_READ', 'Read published content candidates for delivery (service scope)', 'CONTENT', NULL, 'system', NULL, 0),
    ('33b24ed9-3498-492c-91e9-1f00d51125e6', 'CONTENT_INGEST', 'Register collection runs, errors and known URLs (service scope)', 'CONTENT', NULL, 'system', NULL, 0),
    ('053eda5e-0a0d-4679-bde9-e74aa25b3edd', 'CONTENT_REVIEW', 'Review and correct collected content', 'CONTENT', NULL, 'system', NULL, 0),
    ('0232ca31-6e59-4061-8c1d-85913bad26c1', 'DELIVERY_MANAGE', 'Trigger daily deliveries and view their runs', 'DELIVERY', NULL, 'system', NULL, 0),
    ('eb471be7-d8a1-4d34-9c42-2602f2c1f824', 'NOTIFICATION_AUDIT_READ', 'Read the notification audit trail', 'NOTIFICATIONS', NULL, 'system', NULL, 0),
    ('a9851021-37a7-4e81-821a-a56f8354e1d8', 'NOTIFICATION_DELETE', 'Delete your own notifications', 'NOTIFICATIONS', NULL, 'system', NULL, 0),
    ('206dbf44-2106-4dbe-9faa-e15788573b2e', 'NOTIFICATION_PREFERENCE_READ', 'View your own notification preferences', 'NOTIFICATIONS', NULL, 'system', NULL, 0),
    ('534ad3ae-1ed7-4324-a02f-6a99eba075d6', 'NOTIFICATION_PREFERENCE_READ_UNRESTRICTED', 'View any user''s notification preferences', 'NOTIFICATIONS', NULL, 'system', NULL, 0),
    ('938a11e1-0781-438c-b186-30a8c9ee9ae2', 'NOTIFICATION_PREFERENCE_UPDATE', 'Update your own notification preferences', 'NOTIFICATIONS', NULL, 'system', NULL, 0),
    ('8a4d06cc-cc28-4cc1-94e9-9a17995a9cd3', 'NOTIFICATION_PREFERENCE_UPDATE_UNRESTRICTED', 'Change any user''s notification preferences on their behalf', 'NOTIFICATIONS', NULL, 'system', NULL, 0),
    ('512cf707-229e-45c8-b5ad-274ab3b36a7d', 'NOTIFICATION_READ', 'View your own notification inbox', 'NOTIFICATIONS', NULL, 'system', NULL, 0),
    ('dd475e65-f390-4b5e-b29e-10c816c0f0c7', 'NOTIFICATION_READ_UNRESTRICTED', 'View any user''s notification inbox', 'NOTIFICATIONS', NULL, 'system', NULL, 0),
    ('feee0ba6-a5d2-464a-8096-9988082ac83f', 'NOTIFICATION_UPDATE', 'Mark your own notifications as read', 'NOTIFICATIONS', NULL, 'system', NULL, 0),
    ('221df1bd-f33a-42f2-b760-c001bade7c2a', 'COLLECTION_REQUEST', 'Request an on-demand collection for specific topics (service scope)', 'PIPELINE', NULL, 'system', NULL, 0),
    ('58f915c2-2178-44f0-afbb-ede8b367b12e', 'PIPELINE_MANAGE', 'Trigger collection runs manually', 'PIPELINE', NULL, 'system', NULL, 0),
    ('4f9fdcd7-d5fd-4db5-85bc-53f2a87fe600', 'PIPELINE_READ', 'View collection runs and pipeline errors', 'PIPELINE', NULL, 'system', NULL, 0),
    ('707987ab-e7ea-4874-b8b8-67fe467129e2', 'ROLE_ASSIGN', 'Assign roles to users', 'ROLES', NULL, 'system', NULL, 0),
    ('4876d312-4b7f-4470-85c3-7391099a1e76', 'ROLE_READ', 'View roles', 'ROLES', NULL, 'system', NULL, 0),
    ('d0dc251e-3b29-4602-ba77-6c9b52417fac', 'SESSION_MANAGE', 'Revoke sessions of any user', 'SESSIONS', NULL, 'system', NULL, 0),
    ('d51a1150-a008-4cdd-b309-eff35305d023', 'SESSION_READ', 'View sessions of any user', 'SESSIONS', NULL, 'system', NULL, 0),
    ('ebd1d99a-0eb4-4c9c-978b-6c81ecce7931', 'STATISTICS_READ', 'View platform usage statistics', 'STATISTICS', NULL, 'system', NULL, 0),
    ('4ed195c5-dcbc-469a-bef3-3d175496c0b2', 'SUBSCRIPTION_READ_UNRESTRICTED', 'Read any user''s subscriptions and delivery settings (service scope)', 'SUBSCRIPTIONS', NULL, 'system', NULL, 0),
    ('4e459dd8-85a7-4301-9d10-57ee6dbba18f', 'USER_CREATE', 'Create users', 'USERS', NULL, 'system', NULL, 0),
    ('ccbf00ff-c8f6-45e7-8faa-fbf615a65d25', 'USER_DELETE', 'Delete users', 'USERS', NULL, 'system', NULL, 0),
    ('0aa022f2-6bf7-43be-9705-2dfd76063a27', 'USER_EMAIL_VERIFY', 'Resend verification email or mark a user''s email as verified', 'USERS', NULL, 'system', NULL, 0),
    ('817bad55-036f-4f7f-92a8-23df2ea3bee9', 'USER_GOOGLE_UNLINK', 'Force-unlink a user''s Google account', 'USERS', NULL, 'system', NULL, 0),
    ('b73cb758-9712-4f6f-802e-11f2fb8924fc', 'USER_PASSWORD_RESET', 'Set another user''s password directly', 'USERS', NULL, 'system', NULL, 0),
    ('57f15bb8-8181-47f9-9802-040b75c71036', 'USER_READ', 'View users', 'USERS', NULL, 'system', NULL, 0),
    ('fb8b8753-6eaf-423a-ab1b-b15454c0872e', 'USER_UPDATE', 'Update users', 'USERS', NULL, 'system', NULL, 0);

INSERT INTO roles (id, name, description, updated_at, created_by, updated_by, version) VALUES
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', 'ADMIN', 'Full unrestricted access', NULL, 'system', NULL, 0),
    ('fe6ecf28-fde8-464d-b793-f3175e8309aa', 'USER', 'Standard authenticated user', NULL, 'system', NULL, 0);

INSERT INTO role_permissions (role_id, permission_id) VALUES
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '0232ca31-6e59-4061-8c1d-85913bad26c1'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '053eda5e-0a0d-4679-bde9-e74aa25b3edd'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '0aa022f2-6bf7-43be-9705-2dfd76063a27'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '206dbf44-2106-4dbe-9faa-e15788573b2e'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '4876d312-4b7f-4470-85c3-7391099a1e76'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '4e459dd8-85a7-4301-9d10-57ee6dbba18f'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '4f9fdcd7-d5fd-4db5-85bc-53f2a87fe600'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '512cf707-229e-45c8-b5ad-274ab3b36a7d'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '534ad3ae-1ed7-4324-a02f-6a99eba075d6'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '57f15bb8-8181-47f9-9802-040b75c71036'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '58f915c2-2178-44f0-afbb-ede8b367b12e'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '5a2abff1-2f78-4fdf-b9c5-77fb1c28195c'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '707987ab-e7ea-4874-b8b8-67fe467129e2'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '817bad55-036f-4f7f-92a8-23df2ea3bee9'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '8a4d06cc-cc28-4cc1-94e9-9a17995a9cd3'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', '938a11e1-0781-438c-b186-30a8c9ee9ae2'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', 'a9851021-37a7-4e81-821a-a56f8354e1d8'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', 'b73cb758-9712-4f6f-802e-11f2fb8924fc'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', 'caadb1a1-058a-4394-a9f1-3845f330815e'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', 'ccbf00ff-c8f6-45e7-8faa-fbf615a65d25'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', 'd0dc251e-3b29-4602-ba77-6c9b52417fac'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', 'd51a1150-a008-4cdd-b309-eff35305d023'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', 'dd475e65-f390-4b5e-b29e-10c816c0f0c7'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', 'eb471be7-d8a1-4d34-9c42-2602f2c1f824'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', 'ebd1d99a-0eb4-4c9c-978b-6c81ecce7931'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', 'fb8b8753-6eaf-423a-ab1b-b15454c0872e'),
    ('7a234505-749a-48e4-90df-9f6059c5c3a0', 'feee0ba6-a5d2-464a-8096-9988082ac83f'),
    ('fe6ecf28-fde8-464d-b793-f3175e8309aa', '206dbf44-2106-4dbe-9faa-e15788573b2e'),
    ('fe6ecf28-fde8-464d-b793-f3175e8309aa', '512cf707-229e-45c8-b5ad-274ab3b36a7d'),
    ('fe6ecf28-fde8-464d-b793-f3175e8309aa', '938a11e1-0781-438c-b186-30a8c9ee9ae2'),
    ('fe6ecf28-fde8-464d-b793-f3175e8309aa', 'a9851021-37a7-4e81-821a-a56f8354e1d8'),
    ('fe6ecf28-fde8-464d-b793-f3175e8309aa', 'feee0ba6-a5d2-464a-8096-9988082ac83f');
