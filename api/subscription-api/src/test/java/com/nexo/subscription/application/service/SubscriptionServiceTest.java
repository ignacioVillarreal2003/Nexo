package com.nexo.subscription.application.service;

import com.nexo.subscription.application.security.AuthenticatedUser;
import com.nexo.subscription.domain.config.ApplicationProperties;
import com.nexo.subscription.domain.dto.request.UpdateDeliverySettingsRequest;
import com.nexo.subscription.domain.dto.response.DeliveryPlanResponse;
import com.nexo.subscription.domain.dto.response.SubscriptionResponse;
import com.nexo.subscription.domain.entity.Subscription;
import com.nexo.subscription.domain.exception.BadRequestException;
import com.nexo.subscription.domain.exception.ResourceNotFoundException;
import com.nexo.subscription.infrastructure.client.TopicCatalogClient;
import com.nexo.subscription.infrastructure.client.TopicCatalogClient.TopicSummary;
import com.nexo.subscription.infrastructure.repository.DeliverySettingsRepository;
import com.nexo.subscription.infrastructure.repository.SubscriptionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SubscriptionServiceTest {

    private static final UUID TOPIC = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final AuthenticatedUser USER = new AuthenticatedUser(
            UUID.fromString("00000000-0000-0000-0000-0000000000aa"), "ana@nexo.local", Set.of(), Set.of(), false);

    private final SubscriptionRepository subscriptions = mock(SubscriptionRepository.class);
    private final DeliverySettingsRepository settings = mock(DeliverySettingsRepository.class);
    private final TopicCatalogClient catalog = mock(TopicCatalogClient.class);
    private final AuditService audit = mock(AuditService.class);
    private final ApplicationProperties properties = mock(ApplicationProperties.class);
    private SubscriptionService service;

    @BeforeEach
    void setUp() {
        when(properties.defaults()).thenReturn(new ApplicationProperties.Defaults(7, "America/Montevideo"));
        when(catalog.publishedTopics()).thenReturn(Map.of(TOPIC,
                new TopicSummary(TOPIC, "ciberseguridad", "Ciberseguridad", "security", "Tecnología")));
        when(subscriptions.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        service = new SubscriptionService(subscriptions, settings, catalog, audit, properties);
    }

    @Test
    void aNewSubscriptionCarriesTheTopicNames() {
        when(subscriptions.findByUserIdAndTopicId(USER.id(), TOPIC))
                .thenReturn(Optional.of(Subscription.create(USER.id(), TOPIC)));

        SubscriptionResponse response = service.subscribe(USER, TOPIC);

        verify(subscriptions).activate(USER.id(), TOPIC);
        assertThat(response.topicName()).isEqualTo("Ciberseguridad");
        assertThat(response.topicSlug()).isEqualTo("ciberseguridad");
    }

    @Test
    void statisticsAreServedWhileTheCatalogIsDown() {
        when(catalog.publishedTopics()).thenThrow(new IllegalStateException("topic service down"));
        when(subscriptions.countByTopic(any())).thenReturn(List.<Object[]>of(new Object[]{TOPIC, 3L}));

        assertThat(service.statistics().topTopics()).singleElement()
                .satisfies(top -> assertThat(top.topicName()).isNull());
    }

    @Test
    void anUnpublishedTopicCannotBeFollowed() {
        UUID unknown = UUID.randomUUID();

        assertThatThrownBy(() -> service.subscribe(USER, unknown)).isInstanceOf(ResourceNotFoundException.class);
        verify(subscriptions, never()).activate(any(), any());
    }

    @Test
    void anUnknownTimeZoneIsRejected() {
        assertThatThrownBy(() -> service.updateSettings(USER.id(),
                new UpdateDeliverySettingsRequest("Mars/Olympus", 7, false)))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void theDeliveryPlanFallsBackToTheDefaultsAndListsActiveTopics() {
        when(settings.findById(USER.id())).thenReturn(Optional.empty());
        when(subscriptions.findByUserIdAndStatusOrderBySubscribedAtAsc(any(), any()))
                .thenReturn(List.of(Subscription.create(USER.id(), TOPIC)));

        DeliveryPlanResponse plan = service.deliveryPlan(USER.id());

        assertThat(plan.timezone()).isEqualTo("America/Montevideo");
        assertThat(plan.deliveryHour()).isEqualTo(7);
        assertThat(plan.topics()).singleElement().satisfies(t -> assertThat(t.topicId()).isEqualTo(TOPIC));
    }
}
