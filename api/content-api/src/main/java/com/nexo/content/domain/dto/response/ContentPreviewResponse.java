package com.nexo.content.domain.dto.response;

import java.time.Instant;
import java.util.UUID;

public record ContentPreviewResponse(UUID id, String title, String summary, String sourceName, String originalUrl,
                                     String imageUrl, Instant publishedAt) {
}
