package com.nexo.subscription.infrastructure.repository;

import com.nexo.subscription.domain.entity.Subscription;
import com.nexo.subscription.domain.entity.enums.SubscriptionStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubscriptionRepository extends JpaRepository<Subscription, UUID> {

    List<Subscription> findByUserIdAndStatusOrderBySubscribedAtAsc(UUID userId, SubscriptionStatus status);

    Optional<Subscription> findByUserIdAndTopicId(UUID userId, UUID topicId);

    long countByStatus(SubscriptionStatus status);

    @Query("select count(distinct s.userId) from Subscription s where s.status = :status")
    long countDistinctUsersByStatus(SubscriptionStatus status);

    @Query("select distinct s.userId from Subscription s where s.status = :status")
    List<UUID> findDistinctUserIdsByStatus(SubscriptionStatus status);

    @Query("""
            select s.topicId, count(s) from Subscription s where s.status = :status
            group by s.topicId order by count(s) desc""")
    List<Object[]> countByTopic(SubscriptionStatus status);

    /** Creates the subscription or reactivates a cancelled one, safely when two requests arrive at once. */
    @Modifying
    @Query(value = """
            insert into subscriptions (user_id, topic_id, status, subscribed_at)
            values (:userId, :topicId, 'ACTIVE', now())
            on conflict (user_id, topic_id) do update
            set status = 'ACTIVE',
                subscribed_at = case when subscriptions.status = 'ACTIVE' then subscriptions.subscribed_at else now() end,
                version = subscriptions.version + 1,
                updated_at = now()
            """, nativeQuery = true)
    int activate(UUID userId, UUID topicId);

    @Modifying
    @Query("delete from Subscription s where s.userId = :userId")
    int deleteByUserId(UUID userId);
}
