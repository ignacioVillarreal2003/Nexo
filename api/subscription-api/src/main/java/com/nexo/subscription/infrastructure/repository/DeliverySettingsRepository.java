package com.nexo.subscription.infrastructure.repository;

import com.nexo.subscription.domain.entity.DeliverySettings;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface DeliverySettingsRepository extends JpaRepository<DeliverySettings, UUID> {

    /** Schedule of a user who follows something; timezone and hour are null when the user never set them. */
    interface DeliverySchedule {
        UUID getUserId();

        String getTimezone();

        Integer getDeliveryHour();
    }

    @Query(value = """
            select distinct s.user_id as userId, d.timezone as timezone, d.delivery_hour as deliveryHour
            from subscriptions s
            left join delivery_settings d on d.user_id = s.user_id
            where s.status = 'ACTIVE' and coalesce(d.paused, false) = false
            """, nativeQuery = true)
    List<DeliverySchedule> findActiveSchedules();
}
