package com.nexo.delivery.application.service;

import com.nexo.delivery.domain.config.ApplicationProperties;
import com.nexo.delivery.infrastructure.client.CollectorServiceClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class OnDemandCollectionService {

    /** The collector refuses longer requests; the remaining topics go in the next one. */
    private static final int MAXIMUM_TOPICS_PER_REQUEST = 20;

    private final CollectorServiceClient collectorClient;
    private final ApplicationProperties properties;
    private final Clock clock;
    private final Map<UUID, Instant> lastRequested = new ConcurrentHashMap<>();

    @Autowired
    public OnDemandCollectionService(CollectorServiceClient collectorClient, ApplicationProperties properties) {
        this(collectorClient, properties, Clock.systemUTC());
    }

    OnDemandCollectionService(CollectorServiceClient collectorClient, ApplicationProperties properties, Clock clock) {
        this.collectorClient = collectorClient;
        this.properties = properties;
        this.clock = clock;
    }

    public boolean requestFor(Collection<UUID> topicIds) {
        if (!properties.collectorService().onDemand() || topicIds.isEmpty()) {
            return false;
        }
        Instant now = clock.instant();
        Instant threshold = now.minus(properties.collectorService().requestCooldown());
        List<UUID> due = topicIds.stream()
                .filter(id -> lastRequested.getOrDefault(id, Instant.MIN).isBefore(threshold))
                .limit(MAXIMUM_TOPICS_PER_REQUEST)
                .toList();
        if (due.isEmpty()) {
            return true;
        }
        boolean accepted = collectorClient.requestCollection(due);
        if (accepted) {
            due.forEach(id -> lastRequested.put(id, now));
        }
        return accepted;
    }
}
