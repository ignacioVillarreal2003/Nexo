package com.nexo.authentication.infrastructure.service;

import com.nexo.authentication.domain.config.ApplicationProperties;
import com.nexo.authentication.support.TestFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Access token revocation")
class TokenBlacklistServiceTest {

    private static final UUID SESSION = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();

    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> values = mock(ValueOperations.class);
    private final StringRedisTemplate redis = mock(StringRedisTemplate.class);

    @BeforeEach
    void setUp() {
        when(redis.opsForValue()).thenReturn(values);
    }

    private TokenBlacklistService service(boolean failClosed) {
        ApplicationProperties base = TestFixtures.appProperties();
        ApplicationProperties.Security s = base.security();
        ApplicationProperties properties = new ApplicationProperties(new ApplicationProperties.Security(s.jwt(),
                s.cors(), s.password(), s.lockout(), s.requireEmailVerification(), s.passwordResetTokenTtl(),
                s.emailVerificationTokenTtl(), s.rateLimit(), failClosed), base.notifications(), base.monitoring(),
                base.admin(), base.events(), base.serviceClients());
        return new TokenBlacklistService(redis, properties);
    }

    private void stored(String token, String session, String cutoff) {
        when(values.multiGet(anyList())).thenReturn(Arrays.asList(token, session, cutoff));
    }

    @Test
    @DisplayName("a token is valid when nothing revokes it")
    void notRevoked() {
        stored(null, null, null);
        assertThat(service(true).isRevoked("jti", SESSION, USER, Instant.now())).isFalse();
    }

    @Test
    @DisplayName("a revoked session invalidates every token of that session")
    void revokedSession() {
        stored(null, "1", null);
        assertThat(service(true).isRevoked("jti", SESSION, USER, Instant.now())).isTrue();
    }

    @Test
    @DisplayName("tokens issued before the user's cutoff are revoked, later ones are not")
    void userCutoff() {
        Instant cutoff = Instant.parse("2026-11-28T12:00:00Z");
        stored(null, null, String.valueOf(cutoff.getEpochSecond()));
        assertThat(service(true).isRevoked("jti", SESSION, USER, cutoff.minusSeconds(5))).isTrue();
        assertThat(service(true).isRevoked("jti", SESSION, USER, cutoff.plusSeconds(5))).isFalse();
    }

    @Test
    @DisplayName("when Redis is down it fails closed by default, or open when configured so")
    void redisDown() {
        when(values.multiGet(anyList())).thenThrow(new RedisConnectionFailureException("down"));

        assertThatThrownBy(() -> service(true).isRevoked("jti", SESSION, USER, Instant.now()))
                .isInstanceOf(TokenBlacklistService.RevocationCheckUnavailableException.class);
        assertThat(service(false).isRevoked("jti", SESSION, USER, Instant.now())).isFalse();
    }
}
