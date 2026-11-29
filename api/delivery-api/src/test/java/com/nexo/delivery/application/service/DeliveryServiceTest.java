package com.nexo.delivery.application.service;

import com.nexo.delivery.domain.config.ApplicationProperties;
import com.nexo.delivery.domain.exception.ApiException;
import com.nexo.delivery.domain.selection.SelectionPolicy;
import com.nexo.delivery.infrastructure.client.ContentServiceClient;
import com.nexo.delivery.infrastructure.client.SubscriptionServiceClient;
import com.nexo.delivery.infrastructure.client.SubscriptionServiceClient.DeliveryPlan;
import com.nexo.delivery.infrastructure.client.SubscriptionServiceClient.PlannedTopic;
import com.nexo.delivery.infrastructure.client.TopicServiceClient;
import com.nexo.delivery.infrastructure.repository.DeliveryRepository;
import com.nexo.delivery.infrastructure.repository.DeliveryRunRepository;
import com.nexo.delivery.infrastructure.repository.EmailRequestRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Continuous delivery")
class DeliveryServiceTest {

    private static final UUID ANA = UUID.randomUUID();
    private static final UUID LEO = UUID.randomUUID();
    private static final UUID SPACE = UUID.randomUUID();
    private static final UUID ENERGY = UUID.randomUUID();

    private final SubscriptionServiceClient subscriptions = mock(SubscriptionServiceClient.class);
    private final TopicServiceClient topics = mock(TopicServiceClient.class);
    private final ContentServiceClient contents = mock(ContentServiceClient.class);
    private final DeliveryRepository deliveries = mock(DeliveryRepository.class);
    private final EmailRequestRepository emailRequests = mock(EmailRequestRepository.class);
    private final DigestDispatchService digests = mock(DigestDispatchService.class);
    private final ExecutorService workers = Executors.newFixedThreadPool(2);
    private DeliveryService service;

    @BeforeEach
    void setUp() {
        PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
        when(transactions.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        ApplicationProperties properties = mock(ApplicationProperties.class);
        when(properties.selection()).thenReturn(new ApplicationProperties.Selection(0.88, Duration.ofDays(60), 2,
                "0 15/30 * * * *"));
        when(properties.digest()).thenReturn(new ApplicationProperties.Digest("0 5 * * * *", 12, 60,
                Duration.ofMinutes(6), 2500, 20, Duration.ofMinutes(10), Duration.ofSeconds(30)));
        when(topics.references(any())).thenReturn(Map.of());
        service = new DeliveryService(subscriptions, topics, contents, deliveries, mock(DeliveryRunRepository.class),
                emailRequests, mock(DeliveryBriefService.class), digests, new TransactionTemplate(transactions),
                properties, new SelectionPolicy(0.88), workers);
    }

    @AfterEach
    void tearDown() {
        workers.shutdownNow();
    }

    private static DeliveryPlan plan(UUID user, UUID... topicIds) {
        return new DeliveryPlan(user, "UTC", 7, false, java.util.Arrays.stream(topicIds).map(PlannedTopic::new).toList());
    }

    @Test
    @DisplayName("a failing topic does not cost the user the rest of the topics nor the daily email")
    void aFailingTopicStillQueuesTheDigest() {
        when(subscriptions.usersDueAt(any())).thenReturn(List.of(ANA));
        when(subscriptions.plan(ANA)).thenReturn(plan(ANA, SPACE, ENERGY));
        when(contents.candidates(eq(SPACE), anyInt())).thenThrow(new IllegalStateException("content service down"));
        when(contents.candidates(eq(ENERGY), anyInt())).thenReturn(List.of());

        service.dailyDigests();

        verify(contents).candidates(eq(ENERGY), anyInt());
        verify(digests).queue(eq(ANA), any(LocalDate.class), eq(false));
    }

    @Test
    @DisplayName("the candidates of a topic are fetched once per run, however many users follow it")
    void candidatesAreSharedWithinARun() {
        when(subscriptions.subscribers()).thenReturn(List.of(ANA, LEO));
        when(subscriptions.plan(ANA)).thenReturn(plan(ANA, SPACE));
        when(subscriptions.plan(LEO)).thenReturn(plan(LEO, SPACE));
        when(contents.candidates(eq(SPACE), anyInt())).thenReturn(List.of());

        service.continuousRun();

        verify(contents, times(1)).candidates(eq(SPACE), anyInt());
    }

    @Test
    @DisplayName("refreshing again right away does not recompute the delivery")
    void refreshHasACooldown() {
        when(subscriptions.plan(ANA)).thenReturn(plan(ANA, SPACE));
        when(contents.candidates(eq(SPACE), anyInt())).thenReturn(List.of());

        service.refreshFor(ANA);
        DeliveryService.UserResult again = service.refreshFor(ANA);

        verify(contents, times(1)).candidates(eq(SPACE), anyInt());
        assertThat(again.topicsWithoutContent()).containsExactly(SPACE);
    }

    @Test
    @DisplayName("the day cannot be emailed again within the cooldown")
    void emailOnDemandHasACooldown() {
        when(emailRequests.existsByUserIdAndOnDemandTrueAndRequestedAtAfter(eq(ANA), any())).thenReturn(true);

        assertThatThrownBy(() -> service.emailDay(ANA))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));
        verify(digests, never()).queue(any(), any(), eq(true));
    }
}
