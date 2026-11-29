package com.nexo.authentication.domain.util;

public final class AuditActions {

    public static final String REGISTER = "REGISTER";
    public static final String LOGIN = "LOGIN";
    public static final String LOGIN_GOOGLE = "LOGIN_GOOGLE";
    public static final String LOGIN_FAILED = "LOGIN_FAILED";
    public static final String ACCOUNT_LOCKED = "ACCOUNT_LOCKED";
    public static final String TOKEN_REUSE_DETECTED = "TOKEN_REUSE_DETECTED";
    public static final String LOGOUT = "LOGOUT";
    public static final String LOGOUT_ALL = "LOGOUT_ALL";
    public static final String EMAIL_VERIFIED = "EMAIL_VERIFIED";
    public static final String VERIFICATION_RESENT = "VERIFICATION_RESENT";
    public static final String PASSWORD_RESET_REQUESTED = "PASSWORD_RESET_REQUESTED";
    public static final String PASSWORD_RESET = "PASSWORD_RESET";
    public static final String PASSWORD_CHANGED = "PASSWORD_CHANGED";
    public static final String ACCOUNT_DELETED = "ACCOUNT_DELETED";
    public static final String GOOGLE_LINKED = "GOOGLE_LINKED";
    public static final String REGISTER_EXISTING_EMAIL = "REGISTER_EXISTING_EMAIL";
    public static final String ACCOUNT_CLAIMED_WITH_GOOGLE = "ACCOUNT_CLAIMED_WITH_GOOGLE";
    public static final String GOOGLE_UNLINKED = "GOOGLE_UNLINKED";
    public static final String USER_CREATED = "USER_CREATED";
    public static final String USER_UPDATED = "USER_UPDATED";
    public static final String USER_DELETED = "USER_DELETED";
    public static final String USER_ROLES_UPDATED = "USER_ROLES_UPDATED";
    public static final String USER_STATUS_UPDATED = "USER_STATUS_UPDATED";
    public static final String USER_PASSWORD_RESET_BY_ADMIN = "USER_PASSWORD_RESET_BY_ADMIN";
    public static final String EMAIL_UNVERIFIED_BY_ADMIN = "EMAIL_UNVERIFIED_BY_ADMIN";
    public static final String SESSION_REVOKED = "SESSION_REVOKED";
    public static final String SESSIONS_REVOKED_ALL = "SESSIONS_REVOKED_ALL";
    public static final String SERVICE_TOKEN_ISSUED = "SERVICE_TOKEN_ISSUED";

    private AuditActions() {
    }
}
