package com.nexo.authentication.integration;

import com.nexo.authentication.infrastructure.config.JpaAuditingConfiguration;
import com.nexo.authentication.domain.entity.RefreshToken;
import com.nexo.authentication.domain.entity.User;
import com.nexo.authentication.domain.entity.UserEventOutbox;
import com.nexo.authentication.domain.entity.UserSession;
import com.nexo.authentication.domain.entity.enums.AuthenticationProvider;
import com.nexo.authentication.infrastructure.repository.RefreshTokenRepository;
import com.nexo.authentication.infrastructure.repository.RoleRepository;
import com.nexo.authentication.infrastructure.repository.UserEventOutboxRepository;
import com.nexo.authentication.infrastructure.repository.UserRepository;
import com.nexo.authentication.infrastructure.repository.UserSessionRepository;
import com.nexo.authentication.domain.util.TokenHasher;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(JpaAuditingConfiguration.class)
@Testcontainers
@DisplayName("Repositories on PostgreSQL")
class RepositoryIT {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private UserSessionRepository userSessionRepository;
    @Autowired private TestEntityManager entityManager;
    @Autowired private UserEventOutboxRepository userEventOutboxRepository;

    private User persistUser(String email) {
        User user = User.create(
                "Jane", "Doe", email, "hash", AuthenticationProvider.LOCAL, true, false,
                new HashSet<>(Set.of(roleRepository.findByName("USER").orElseThrow())));
        return userRepository.saveAndFlush(user);
    }

    @Test
    @DisplayName("a later event of an account waits for the earlier one that is backing off")
    void userEventsKeepTheirOrder() {
        UUID user = UUID.randomUUID();
        Instant start = Instant.now().minusSeconds(60);
        UserEventOutbox first = UserEventOutbox.create("USER_UPDATED", user, "a@test.local", "A", "B", "es", null, start);
        first.markFailed("broker down");
        entityManager.persist(first);
        entityManager.persist(UserEventOutbox.create("USER_DELETED", user, "a@test.local", "A", "B", "es", null,
                start.plusSeconds(1)));
        UserEventOutbox other = UserEventOutbox.create("USER_CREATED", UUID.randomUUID(), "c@test.local", "C", "D",
                "es", null, start.plusSeconds(2));
        entityManager.persist(other);
        entityManager.flush();

        assertThat(userEventOutboxRepository.findNextBatch(10, PageRequest.of(0, 10))).containsExactly(other);
    }

    @Test
    @DisplayName("migrations seed the two default roles and the permission catalog")
    void seededRoles() {
        assertThat(roleRepository.findAll()).extracting("name")
                .contains("ADMIN", "USER");
        assertThat(roleRepository.findByName("ADMIN").orElseThrow().getPermissions())
                .extracting("name").contains("USER_READ", "ROLE_ASSIGN", "AUDIT_READ")
                .doesNotContain("AI_ANALYZE", "CONTENT_INGEST");
    }

    @Test
    @DisplayName("email uniqueness is enforced case-insensitively")
    void emailUniqueness() {
        persistUser("unique@test.local");

        assertThatThrownBy(() -> persistUser("UNIQUE@test.local"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("deleting a user removes it and frees the email for a new account")
    void deleteFreesEmail() {
        User user = persistUser("deleted@test.local");
        userRepository.deleteUserById(user.getId());

        assertThat(userRepository.findByEmailIgnoreCase("deleted@test.local")).isEmpty();
        assertThat(userRepository.existsByEmailIgnoreCase("deleted@test.local")).isFalse();

        persistUser("deleted@test.local");
    }

    @Test
    @DisplayName("findByEmailWithAuthorities loads roles and permissions eagerly")
    void authoritiesEagerlyLoaded() {
        persistUser("authorities@test.local");

        User loaded = userRepository.findByEmailWithAuthorities("authorities@test.local").orElseThrow();

        assertThat(loaded.getRoles()).hasSize(1);
        assertThat(loaded.getEffectivePermissions()).containsExactlyInAnyOrder(
                "NOTIFICATION_READ", "NOTIFICATION_UPDATE", "NOTIFICATION_DELETE",
                "NOTIFICATION_PREFERENCE_READ", "NOTIFICATION_PREFERENCE_UPDATE");
    }

    @Test
    @DisplayName("bulk revocation touches only the targeted user's tokens")
    void bulkRevocationScoped() {
        User alice = persistUser("alice@test.local");
        User bob = persistUser("bob@test.local");
        UserSession aliceSession = userSessionRepository.saveAndFlush(
                UserSession.create(alice, null, null, null, false, null, Instant.now().plusSeconds(3600)));
        UserSession bobSession = userSessionRepository.saveAndFlush(
                UserSession.create(bob, null, null, null, false, null, Instant.now().plusSeconds(3600)));
        refreshTokenRepository.saveAndFlush(RefreshToken.create(
                TokenHasher.sha256Hex("alice-token"), alice, aliceSession, Instant.now().plusSeconds(3600),
                null));
        refreshTokenRepository.saveAndFlush(RefreshToken.create(
                TokenHasher.sha256Hex("bob-token"), bob, bobSession, Instant.now().plusSeconds(3600), null));

        int revoked = refreshTokenRepository.revokeAllByUserId(alice.getId(), Instant.now());
        entityManager.clear();

        assertThat(revoked).isEqualTo(1);
        assertThat(refreshTokenRepository.findByTokenHash(TokenHasher.sha256Hex("alice-token"))
                .orElseThrow().isRevoked()).isTrue();
        assertThat(refreshTokenRepository.findByTokenHash(TokenHasher.sha256Hex("bob-token"))
                .orElseThrow().isRevoked()).isFalse();
    }

    @Test
    @DisplayName("optimistic locking bumps the version on every update")
    void optimisticLocking() {
        User user = persistUser("version@test.local");
        long initialVersion = user.getVersion();

        user.updateProfile("Janet", null);
        userRepository.saveAndFlush(user);

        assertThat(user.getVersion()).isGreaterThan(initialVersion);
    }
}
