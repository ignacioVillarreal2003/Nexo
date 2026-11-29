package com.nexo.authentication.domain.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import static org.assertj.core.api.Assertions.assertThat;

class ApplicationPropertiesBindingTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(PropertiesConfiguration.class);

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ApplicationProperties.class)
    static class PropertiesConfiguration {
    }

    private static final String[] PRODUCTION_SECRETS = {
            "nexo.monitoring.password=monitoring-secret",
            "nexo.service-clients.collector.secret=collector-secret",
            "nexo.service-clients.content.secret=content-secret",
            "nexo.service-clients.delivery.secret=delivery-secret",
    };

    @Test
    void withoutAProfileTheMissingSecretsStopTheApplication() {
        runner.run(context -> assertThat(context).hasFailed());
    }

    @Test
    void theShippedConfigurationBindsOnceTheSecretsAreProvided() {
        runner.withPropertyValues(PRODUCTION_SECRETS).run(context -> {
            assertThat(context).hasNotFailed();
            ApplicationProperties properties = context.getBean(ApplicationProperties.class);

            assertThat(properties.security().jwt().issuer()).isEqualTo("nexo-authentication");
            assertThat(properties.security().jwt().allowEphemeralKey()).isFalse();
            assertThat(properties.security().revocationFailClosed()).isTrue();
            assertThat(properties.admin().seedEnabled()).isFalse();
            assertThat(properties.serviceClients()).containsOnlyKeys("collector", "content", "delivery");
            assertThat(properties.serviceClients().get("collector").scopes()).contains("CONTENT_INGEST");
            assertThat(properties.events().userTopic()).isEqualTo("nexo.authentication.user-events");
        });
    }

    @Test
    void theDevelopmentProfileRunsWithItsOwnDefaults() {
        runner.withPropertyValues("spring.profiles.active=dev").run(context -> {
            assertThat(context).hasNotFailed();
            ApplicationProperties properties = context.getBean(ApplicationProperties.class);
            assertThat(properties.security().jwt().allowEphemeralKey()).isTrue();
            assertThat(properties.admin().seedEnabled()).isTrue();
            assertThat(properties.serviceClients().get("delivery").secret()).isEqualTo("nexo-delivery-dev-secret");
        });
    }

    @Test
    void aBlankNestedFieldStopsTheApplicationInsteadOfBindingSilently() {
        runner.withPropertyValues(PRODUCTION_SECRETS).withPropertyValues("nexo.security.jwt.issuer=")
                .run(context -> assertThat(context).hasFailed());
    }
}
