package com.nexo.notification.domain.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;
import java.util.Objects;

@Entity
@Table(name = "notification_categories")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NotificationCategory {

    @Id
    @Column(name = "code", length = 80)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "is_mandatory", nullable = false)
    private boolean mandatory;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static NotificationCategory create(String code, String name, String description, boolean mandatory) {
        NotificationCategory category = new NotificationCategory();
        category.code = code;
        category.name = name;
        category.description = description;
        category.mandatory = mandatory;
        return category;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (other == null || getClass() != other.getClass()) {
            return false;
        }
        NotificationCategory that = (NotificationCategory) other;
        return code != null && Objects.equals(code, that.code);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }
}
