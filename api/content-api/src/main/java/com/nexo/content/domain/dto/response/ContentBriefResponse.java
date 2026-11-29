package com.nexo.content.domain.dto.response;

import java.util.List;
import java.util.UUID;

public record ContentBriefResponse(
        UUID id,
        String title,
        String summary,
        String titleEn,
        String summaryEn,
        String detailedSummary,
        String detailedSummaryEn,
        List<String> keyPoints,
        List<String> keyPointsEn,
        String whyItMatters,
        String whyItMattersEn,
        Integer readingMinutes,
        String imageUrl,
        String originalUrl) {
}
