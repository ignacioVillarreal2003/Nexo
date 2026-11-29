package com.nexo.content.domain.dto.response;

import java.time.Instant;
import java.util.UUID;

public record CandidateResponse(
        UUID id,
        String title,
        String summary,
        String titleEn,
        String summaryEn,
        String originalUrl,
        String sourceName,
        String imageUrl,
        Instant publicationDate,
        Instant collectedAt,
        String relation,
        UUID relatedContentId,
        double score,
        float[] embedding) {
}
