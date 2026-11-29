package com.nexo.subscription.domain.dto.request;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record SubscribeRequest(@NotNull UUID topicId) {
}
