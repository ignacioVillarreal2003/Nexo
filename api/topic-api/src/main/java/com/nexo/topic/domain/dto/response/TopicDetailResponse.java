package com.nexo.topic.domain.dto.response;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record TopicDetailResponse(
        TopicResponse topic,
        String searchQuery,
        BigDecimal minimumRelevance,
        int maximumItemsPerRun,
        String arxivCategories,
        List<UUID> sourceIds) {
}
