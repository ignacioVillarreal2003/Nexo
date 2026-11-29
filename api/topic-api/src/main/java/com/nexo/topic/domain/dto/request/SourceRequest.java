package com.nexo.topic.domain.dto.request;

import com.nexo.topic.domain.entity.enums.SourceType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record SourceRequest(
        @NotBlank @Size(max = 120) String name,
        @NotNull SourceType type,
        @NotBlank @Size(max = 1000) String url,
        @NotNull @Min(1) @Max(100) Integer maxItems,
        @Pattern(regexp = "^[a-z]{2}$") String language,
        @Min(0) Integer minPoints) {
}
