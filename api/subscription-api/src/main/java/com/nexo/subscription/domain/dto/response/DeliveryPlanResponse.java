package com.nexo.subscription.domain.dto.response;

import java.util.List;
import java.util.UUID;

public record DeliveryPlanResponse(
        UUID userId,
        String timezone,
        int deliveryHour,
        boolean paused,
        List<PlannedTopic> topics) {

    public record PlannedTopic(UUID topicId) {
    }
}
