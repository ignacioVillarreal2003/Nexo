package com.nexo.topic.domain.dto.response;

import com.nexo.topic.domain.entity.enums.SourceType;

public record TopicSourceResponse(String name, SourceType type) {
}
