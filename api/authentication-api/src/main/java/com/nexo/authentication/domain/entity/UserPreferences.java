package com.nexo.authentication.domain.entity;

import com.nexo.authentication.domain.entity.enums.Theme;
import com.nexo.authentication.domain.entity.enums.ThemeMode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "user_preferences")
@EntityListeners(AuditingEntityListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserPreferences {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @OneToOne(fetch = FetchType.LAZY)
    @MapsId
    @JoinColumn(name = "user_id")
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "theme", nullable = false, length = 20)
    private Theme theme;

    @Enumerated(EnumType.STRING)
    @Column(name = "theme_mode", nullable = false, length = 10)
    private ThemeMode themeMode;

    @Column(name = "avatar_color", length = 20)
    private String avatarColor;

    @Column(name = "locale", nullable = false, length = 10)
    private String locale;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at")
    private Instant updatedAt;

    @Version
    @Column(name = "version", nullable = false)
    private long version;

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        UserPreferences that = (UserPreferences) o;
        return userId != null && Objects.equals(userId, that.userId);
    }

    @Override
    public int hashCode() {
        return getClass().hashCode();
    }

    public static UserPreferences create(User user) {
        UserPreferences preferences = new UserPreferences();
        preferences.user = user;
        preferences.theme = Theme.CLAUDE;
        preferences.themeMode = ThemeMode.LIGHT;
        preferences.locale = "en-US";
        return preferences;
    }

    public void updateAvatarColor(String avatarColor) {
        this.avatarColor = avatarColor;
    }

    public void updateSettings(Theme theme, ThemeMode themeMode, String locale) {
        if (theme != null) {
            this.theme = theme;
        }
        if (themeMode != null) {
            this.themeMode = themeMode;
        }
        if (locale != null) {
            this.locale = locale;
        }
    }
}
