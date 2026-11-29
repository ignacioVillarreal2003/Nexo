package com.nexo.authentication.application.service;

import com.nexo.authentication.domain.config.ApplicationProperties;
import com.nexo.authentication.infrastructure.messaging.UserEventPublisher;
import com.nexo.authentication.infrastructure.repository.RoleRepository;
import com.nexo.authentication.infrastructure.repository.UserRepository;
import com.nexo.authentication.support.TestFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("First administrator bootstrap")
class DefaultAdminInitializerTest {

    private final UserRepository users = mock(UserRepository.class);
    private final UserProvisioner provisioner = mock(UserProvisioner.class);

    private DefaultAdminInitializer initializer(String password) {
        ApplicationProperties base = TestFixtures.appProperties();
        ApplicationProperties properties = new ApplicationProperties(base.security(), base.notifications(),
                base.monitoring(), new ApplicationProperties.Admin(true, "admin@nexo.test", password, "Nexo", "Admin"),
                base.events(), base.serviceClients());
        return new DefaultAdminInitializer(users, mock(RoleRepository.class), mock(UserEventPublisher.class),
                properties, provisioner);
    }

    @Test
    @DisplayName("refuses to create the administrator with a missing or weak password")
    void rejectsWeakPasswords() {
        when(users.findByEmailIgnoreCase("admin@nexo.test")).thenReturn(Optional.empty());

        for (String weak : new String[]{null, "", "admin", "password123"}) {
            assertThatThrownBy(() -> initializer(weak).run(null))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("ADMIN_PASSWORD");
        }
        verify(provisioner, never()).provision(any());
    }
}
