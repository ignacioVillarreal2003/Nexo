package com.nexo.content.infrastructure.messaging;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record ContentCollectedEvent(
        UUID runId,
        UUID topicId,
        String topicName,
        String topicDescription,
        List<String> topicKeywords,
        Double minimumRelevance,
        UUID sourceId,
        String sourceName,
        String url,
        String title,
        String text,
        String imageUrl,
        String author,
        OffsetDateTime publishedAt,
        String language) {

    /** Longest URL the content table can hold; a longer one is recorded as failed instead of dead-lettered. */
    public static final int MAXIMUM_URL_LENGTH = 2000;

    public boolean isComplete() {
        return url != null && !url.isBlank() && url.length() <= MAXIMUM_URL_LENGTH
                && title != null && !title.isBlank() && topicId != null;
    }
}
