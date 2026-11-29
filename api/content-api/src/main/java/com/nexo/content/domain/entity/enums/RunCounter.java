package com.nexo.content.domain.entity.enums;

public enum RunCounter {
    PROCESSED("items_processed"),
    PUBLISHED("items_published"),
    DUPLICATE("items_duplicate"),
    REJECTED("items_rejected"),
    FAILED("items_failed");

    private final String column;

    RunCounter(String column) {
        this.column = column;
    }

    public String column() {
        return column;
    }
}
