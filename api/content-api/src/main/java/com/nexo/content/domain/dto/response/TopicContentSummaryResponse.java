package com.nexo.content.domain.dto.response;

import java.util.List;

public record TopicContentSummaryResponse(long publishedLast7Days, List<ContentPreviewResponse> latest) {
}
