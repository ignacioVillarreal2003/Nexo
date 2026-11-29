package com.nexo.content.domain.dto.request;

import com.nexo.content.domain.entity.enums.PipelineStage;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record RecordErrorRequest(UUID runId, @NotNull PipelineStage stage, @Size(max = 300) String source,
                                 UUID topicId, @NotBlank @Size(max = 4000) String message) {
}
