package com.nexo.delivery.application.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nexo.delivery.domain.config.ApplicationProperties;
import com.nexo.delivery.domain.entity.Delivery;
import com.nexo.delivery.domain.entity.EmailRequest;
import com.nexo.delivery.domain.entity.enums.DeliveryRelation;
import com.nexo.delivery.infrastructure.messaging.NotificationCommandPayload;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
class DigestComposer {

    record Item(UUID id, String topic, String url, String source, String imageUrl, Integer readingMinutes,
                boolean update, Texts es, Texts en) {
    }

    record Listed(UUID id, String topic, String url, String source, String title, String titleEn) {
    }

    record Texts(String title, String summary, String detailed, List<String> keyPoints, String why) {
    }

    private final ObjectMapper objectMapper;
    private final ApplicationProperties properties;

    NotificationCommandPayload compose(EmailRequest request, List<Delivery> items, List<Delivery> listed) {
        LocalDate date = request.getDeliveryDate();
        boolean onDemand = request.isOnDemand();
        int count = items.size() + listed.size();
        return new NotificationCommandPayload(1, UUID.randomUUID(), Instant.now(),
                onDemand ? NotificationCommandPayload.CATEGORY_ON_DEMAND : NotificationCommandPayload.CATEGORY_DAILY_DIGEST,
                null,
                new NotificationCommandPayload.Attributes(null, null, "daily-digest:" + date, "DAY", null, null),
                new NotificationCommandPayload.Recipient(request.getUserId(), null, null),
                onDemand ? null : inApp(date, items, count),
                new NotificationCommandPayload.EmailMessage(NotificationCommandPayload.TEMPLATE_DAILY_DIGEST,
                        Map.of("count", String.valueOf(count), "date", date.toString(), "items", itemsJson(items),
                                "more", json(listed.stream().map(d -> new Listed(d.getId(), d.getTopicName(),
                                        d.getOriginalUrl(), outlet(d.getSourceName()), d.getTitle(), d.getTitleEn()))
                                        .toList())),
                        null, null));
    }

    private static NotificationCommandPayload.InAppMessage inApp(LocalDate date, List<Delivery> items, int count) {
        String title = count == 1 ? "Tenés 1 noticia nueva en tu día" : "Tenés " + count + " noticias nuevas en tu día";
        String body = items.stream().limit(3).map(Delivery::getTitle).collect(Collectors.joining(" · "));
        return new NotificationCommandPayload.InAppMessage("DAILY_DIGEST", title, body,
                Map.of("date", date.toString(), "link", "/my-day?date=" + date));
    }

    private String itemsJson(List<Delivery> items) {
        return json(items.stream().map(d -> new Item(d.getId(), d.getTopicName(), d.getOriginalUrl(),
                outlet(d.getSourceName()),
                d.getImageUrl(), d.getReadingMinutes(), d.getRelation() == DeliveryRelation.UPDATE,
                texts(d.getTitle(), d.getSummary(), d.getDetailedSummary(), d.getKeyPoints(), d.getWhyItMatters()),
                texts(d.getTitleEn(), d.getSummaryEn(), d.getDetailedSummaryEn(), d.getKeyPointsEn(),
                        d.getWhyItMattersEn()))).toList());
    }

    private String json(Object rows) {
        try {
            return objectMapper.writeValueAsString(rows);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialize the digest items", e);
        }
    }

    private Texts texts(String title, String summary, String detailed, List<String> points, String why) {
        return new Texts(title, summary, shorten(detailed, properties.digest().detailedSummaryChars()),
                points == null ? List.of() : points, why);
    }

    static String outlet(String sourceName) {
        return sourceName == null ? null : sourceName.split(" · vía ")[0].trim();
    }

    static String shorten(String text, int max) {
        if (text == null || text.length() <= max) {
            return text;
        }
        StringBuilder kept = new StringBuilder();
        for (String block : text.split("\\n\\s*\\n")) {
            if (kept.length() + block.length() + 2 > max) {
                break;
            }
            kept.append(kept.isEmpty() ? "" : "\n\n").append(block.strip());
        }
        String whole = kept.toString().replaceAll("(\\n\\n## [^\\n]*)+$", "");
        if (!whole.isBlank() && !whole.startsWith("## ")) {
            return whole;
        }
        int cut = text.lastIndexOf(' ', max);
        return text.substring(0, cut > 0 ? cut : max) + "…";
    }
}
