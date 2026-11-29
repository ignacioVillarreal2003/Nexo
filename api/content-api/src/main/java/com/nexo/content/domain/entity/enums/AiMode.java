package com.nexo.content.domain.entity.enums;

public enum AiMode {
    GEMINI,
    HEURISTIC,
    HEURISTIC_FALLBACK;

    public static AiMode from(String value) {
        if (value == null) {
            return HEURISTIC;
        }
        try {
            return valueOf(value);
        } catch (IllegalArgumentException unknown) {
            return HEURISTIC;
        }
    }
}
