package com.nexo.authentication.domain.dto.response;

import com.nexo.authentication.domain.entity.enums.AuthenticationProvider;
import com.nexo.authentication.domain.entity.enums.Theme;
import com.nexo.authentication.domain.entity.enums.ThemeMode;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

@Schema(description = "User profile")
public record UserResponse(
        UUID id,
        String firstName,
        String lastName,
        String fullName,
        String email,
        boolean active,
        boolean emailVerified,
        AuthenticationProvider authenticationProvider,
        @Schema(description = "Whether the account has a password set (false for Google-only accounts "
                + "that never went through the reset-password flow)")
        boolean hasPassword,
        @Schema(description = "Whether a Google account is currently linked — independent of "
                + "authenticationProvider, which reflects only how the account was first created")
        boolean googleLinked,
        @Schema(description = "The linked Google account's own email, independent of this "
                + "user's login email; null when no Google account is linked")
        String googleEmail,
        Instant lastLoginAt,
        Set<String> roles,
        @Schema(description = "Effective permissions (role-derived plus direct grants)")
        Set<String> permissions,
        Theme theme,
        ThemeMode themeMode,
        String locale,
        @Schema(description = "Color of the initials avatar (palette key); null means the default color")
        String avatarColor,
        Instant createdAt,
        Instant updatedAt) {
}
