package com.nexo.delivery.domain.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record DayResponse(LocalDate date, LocalDate today, List<TopicCount> topics, List<FeedItemResponse> items) {

    public record TopicCount(UUID topicId, String topicName, long count) {
    }
}
