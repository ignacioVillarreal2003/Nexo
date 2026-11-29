package com.nexo.content.application.service;

import com.nexo.content.domain.config.ApplicationProperties;
import com.nexo.content.domain.entity.Content;
import com.nexo.content.domain.entity.enums.BriefStatus;
import com.nexo.content.domain.exception.AiRejectedException;
import com.nexo.content.domain.exception.ApiException;
import com.nexo.content.domain.exception.ErrorCode;
import com.nexo.content.infrastructure.client.AiServiceClient;
import com.nexo.content.infrastructure.repository.ContentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Writing the pending briefs")
class ContentBriefServiceTest {

    private final ContentRepository repository = mock(ContentRepository.class);
    private final AiServiceClient ai = mock(AiServiceClient.class);
    private final TransactionTemplate transactions = mock(TransactionTemplate.class);
    private final ApplicationProperties properties = mock(ApplicationProperties.class, RETURNS_DEEP_STUBS);
    private final ContentBriefService service = new ContentBriefService(repository, ai, transactions, properties);

    private final Content first = pending();
    private final Content second = pending();
    private final Content third = pending();

    @BeforeEach
    void setUp() {
        when(properties.briefs().perRun()).thenReturn(10);
        when(properties.briefs().maximumAttempts()).thenReturn(5);
        when(properties.briefs().fallbackAfter()).thenReturn(Duration.ofHours(6));
        doAnswer(call -> {
            Consumer<TransactionStatus> work = call.getArgument(0);
            work.accept(null);
            return null;
        }).when(transactions).executeWithoutResult(any());
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        UUID c = UUID.randomUUID();
        when(repository.findIdsByBriefStatus(eq(BriefStatus.PENDING), any(Pageable.class))).thenReturn(List.of(a, b, c));
        when(repository.findById(a)).thenReturn(Optional.of(first));
        when(repository.findById(b)).thenReturn(Optional.of(second));
        when(repository.findById(c)).thenReturn(Optional.of(third));
    }

    private static Content pending() {
        Content content = mock(Content.class);
        when(content.isBriefPending()).thenReturn(true);
        when(content.getOriginalTitle()).thenReturn("Title");
        return content;
    }

    @Test
    @DisplayName("one rejected document does not stop the others, and counts towards giving up on it")
    void aRejectedDocumentDoesNotBlockTheQueue() {
        AiServiceClient.BriefResult result = mock(AiServiceClient.BriefResult.class);
        when(result.detailedSummary()).thenReturn("Full brief");
        when(ai.brief(any())).thenThrow(new AiRejectedException(null)).thenReturn(result);

        service.writePending();

        verify(ai, times(3)).brief(any());
        verify(first).briefAttemptFailed(5);
        verify(second).applyBrief(any());
        verify(third).applyBrief(any());
    }

    @Test
    @DisplayName("an outage stops the run after two failures and never gives up on a brief")
    void anOutageNeverMarksBriefsAsFailed() {
        when(ai.brief(any())).thenThrow(
                new ApiException(ErrorCode.SERVICE_UNAVAILABLE, HttpStatus.SERVICE_UNAVAILABLE, "AI down"));

        service.writePending();

        verify(ai, times(2)).brief(any());
        verify(first).briefAttemptFailed(Integer.MAX_VALUE);
        verify(second).briefAttemptFailed(Integer.MAX_VALUE);
        verify(third, never()).briefAttemptFailed(any(Integer.class));
    }
}
