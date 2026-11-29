package com.nexo.subscription.domain.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record UpdateDeliverySettingsRequest(
        @NotBlank @Size(max = 64) String timezone,
        @NotNull @Min(0) @Max(23) Integer deliveryHour,
        @NotNull Boolean paused) {
}
