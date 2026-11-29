package com.nexo.content.domain.entity.enums;

import org.springframework.data.domain.Sort;

public enum ContentSort {
    NEWEST(Sort.by(Sort.Direction.DESC, "collectedAt")),
    OLDEST(Sort.by(Sort.Direction.ASC, "collectedAt")),
    QUALITY(Sort.by(Sort.Order.desc("qualityScore").nullsLast(), Sort.Order.desc("collectedAt")));

    private final Sort sort;

    ContentSort(Sort sort) {
        this.sort = sort;
    }

    public Sort sort() {
        return sort;
    }
}
