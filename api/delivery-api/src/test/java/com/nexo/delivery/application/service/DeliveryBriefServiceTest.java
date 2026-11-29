package com.nexo.delivery.application.service;

import com.nexo.delivery.domain.config.ApplicationProperties;
import com.nexo.delivery.infrastructure.client.ContentServiceClient;
import com.nexo.delivery.infrastructure.repository.DeliveryRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Copying the full briefs into the deliveries")
class DeliveryBriefServiceTest {

    private final ContentServiceClient contents = mock(ContentServiceClient.class);
    private final DeliveryBriefService service = new DeliveryBriefService(mock(DeliveryRepository.class), contents,
            mock(TransactionTemplate.class), mock(ApplicationProperties.class));

    @Test
    @DisplayName("a large delivery is requested in blocks the content service accepts")
    @SuppressWarnings("unchecked")
    void largeRequestsAreSplit() {
        when(contents.briefs(any())).thenReturn(List.of());
        List<UUID> ids = Stream.generate(UUID::randomUUID).limit(450).toList();

        service.request(ids);

        ArgumentCaptor<List<UUID>> blocks = ArgumentCaptor.forClass(List.class);
        verify(contents, times(3)).briefs(blocks.capture());
        assertThat(blocks.getAllValues()).extracting(Collection::size).containsExactly(200, 200, 50);
    }
}
