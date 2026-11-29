package com.nexo.authentication.infrastructure.service;

import com.nexo.authentication.domain.config.ApplicationProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Revocation of access tokens before they expire: a single token (logout), every token of a session (session
 * revoked, refresh-token reuse) or every token of a user issued before a moment (logout everywhere, password
 * reset, account disabled or deleted, roles changed). Entries live only as long as an access token can.
 */
@Service
@Slf4j
public class TokenBlacklistService {

    /** Raised when the revocation state cannot be read and the service is configured to fail closed. */
    public static class RevocationCheckUnavailableException extends RuntimeException {
        RevocationCheckUnavailableException(Throwable cause) {
            super("Token revocation state is unavailable", cause);
        }
    }

    private static final String TOKEN_PREFIX = "authentication:blacklist:";
    private static final String SESSION_PREFIX = "authentication:revoked-session:";
    private static final String USER_PREFIX = "authentication:revoked-before:";

    private final StringRedisTemplate redisTemplate;
    private final Duration accessTokenTtl;
    private final boolean failClosed;

    public TokenBlacklistService(StringRedisTemplate redisTemplate, ApplicationProperties properties) {
        this.redisTemplate = redisTemplate;
        this.accessTokenTtl = properties.security().jwt().accessTokenTtl();
        this.failClosed = properties.security().revocationFailClosed();
    }

    public void blacklist(String jti, Instant tokenExpiration) {
        Duration ttl = Duration.between(Instant.now(), tokenExpiration);
        if (ttl.isNegative() || ttl.isZero()) {
            return;
        }
        write(TOKEN_PREFIX + jti, "1", ttl);
    }

    public void revokeSession(UUID sessionId) {
        write(SESSION_PREFIX + sessionId, "1", accessTokenTtl);
    }

    /** Every access token of the user issued before now stops working; new logins and refreshes are unaffected. */
    public void revokeIssuedBefore(UUID userId, Instant cutoff) {
        write(USER_PREFIX + userId, String.valueOf(cutoff.getEpochSecond()), accessTokenTtl);
    }

    public boolean isRevoked(String jti, UUID sessionId, UUID userId, Instant issuedAt) {
        try {
            List<String> values = redisTemplate.opsForValue().multiGet(Arrays.asList(
                    TOKEN_PREFIX + jti,
                    sessionId == null ? SESSION_PREFIX + "-" : SESSION_PREFIX + sessionId,
                    userId == null ? USER_PREFIX + "-" : USER_PREFIX + userId));
            if (values == null) {
                return false;
            }
            if (values.get(0) != null || (sessionId != null && values.get(1) != null)) {
                return true;
            }
            String cutoff = values.get(2);
            return userId != null && cutoff != null && issuedAt != null
                    && issuedAt.getEpochSecond() < Long.parseLong(cutoff);
        } catch (DataAccessException | NumberFormatException e) {
            if (failClosed) {
                log.error("Revocation lookup failed for jti={}; rejecting the token", jti, e);
                throw new RevocationCheckUnavailableException(e);
            }
            log.error("Revocation lookup failed for jti={}; failing open", jti, e);
            return false;
        }
    }

    private void write(String key, String value, Duration ttl) {
        try {
            redisTemplate.opsForValue().set(key, value, ttl);
        } catch (DataAccessException e) {
            log.error("Failed to record a token revocation key={}", key, e);
        }
    }
}
