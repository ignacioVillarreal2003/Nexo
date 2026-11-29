package com.nexo.authentication.support;

import com.nexo.authentication.domain.config.ApplicationProperties;
import com.nexo.authentication.domain.entity.Permission;
import com.nexo.authentication.domain.entity.Role;
import com.nexo.authentication.domain.entity.User;
import com.nexo.authentication.domain.entity.UserPreferences;
import com.nexo.authentication.domain.entity.enums.AuthenticationProvider;
import com.nexo.authentication.infrastructure.observability.AuthenticationMetrics;
import com.nexo.authentication.infrastructure.repository.NotificationCommandOutboxRepository;
import com.nexo.authentication.infrastructure.repository.UserEventOutboxRepository;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import static org.mockito.Mockito.mock;

public final class TestFixtures {

    private TestFixtures() {
    }

    public static ApplicationProperties appProperties() {
        return appProperties("");
    }

    public static ApplicationProperties appProperties(String jwtPrivateKey) {
        return appProperties(jwtPrivateKey, true, List.of());
    }

    public static ApplicationProperties appProperties(String jwtPrivateKey, boolean allowEphemeralKey,
                                                      List<String> previousPublicKeys) {
        return new ApplicationProperties(
                new ApplicationProperties.Security(
                        new ApplicationProperties.Security.JsonWebToken(jwtPrivateKey, "nexo-test",
                                Duration.ofMinutes(15), Duration.ofDays(7), Duration.ofDays(30),
                                Duration.ofMinutes(30), allowEphemeralKey, previousPublicKeys),
                        new ApplicationProperties.Security.Cors(
                                List.of("http://localhost:4200"), List.of("GET", "POST"),
                                List.of("*"), List.of("X-Request-Id"), true, 3600),
                        new ApplicationProperties.Security.Password(4, 5),
                        new ApplicationProperties.Security.Lockout(5, Duration.ofMinutes(15), Duration.ofMinutes(15)),
                        true,
                        Duration.ofMinutes(30),
                        Duration.ofHours(24),
                        new ApplicationProperties.Security.RateLimit(false, 10, Duration.ofMinutes(1), 100, Duration.ofMinutes(1)),
                        true),
                new ApplicationProperties.Notifications(true, "nexo.notifications.commands",
                        Duration.ofSeconds(5), 100, 10),
                new ApplicationProperties.Monitoring("prometheus", "prometheus"),
                new ApplicationProperties.Admin(false, "admin@nexo.local", "Admin123!", "Nexo", "Admin"),
                new ApplicationProperties.Events(false, "nexo.authentication.user-events",
                        Duration.ofSeconds(5), 100, 10, 3, 1),
                java.util.Map.of());
    }

    public static AuthenticationMetrics authenticationMetrics() {
        return new AuthenticationMetrics(new SimpleMeterRegistry(),
                mock(UserEventOutboxRepository.class), mock(NotificationCommandOutboxRepository.class));
    }

    public static Role role(String name, String... permissions) {
        Role role = TestIds.withRandomId(Role.create(name, null, new HashSet<>()));
        for (String permission : permissions) {
            Permission entity = TestIds.withRandomId(Permission.create(permission, null, null));
            role.getPermissions().add(entity);
        }
        return role;
    }

    public static User user(String email, String encodedPassword) {
        User user = TestIds.withRandomId(User.create(
                "Jane", "Doe", email, encodedPassword, AuthenticationProvider.LOCAL, true, true,
                Set.of(role("USER"))));
        user.assignPreferences(UserPreferences.create(user));
        return user;
    }
}
