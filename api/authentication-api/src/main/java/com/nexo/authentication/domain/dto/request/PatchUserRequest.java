package com.nexo.authentication.domain.dto.request;

import com.nexo.authentication.domain.entity.enums.Theme;
import com.nexo.authentication.domain.entity.enums.ThemeMode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@Schema(description = "Partial user update (PATCH) — only non-null fields are applied")
public record PatchUserRequest(
        @Size(max = 100)
        String firstName,

        @Size(max = 100)
        String lastName,

        @Email(message = "Email must be a valid address")
        @Size(max = 255)
        String email,

        Boolean active,

        Theme theme,

        ThemeMode themeMode,

        @Size(max = 10)
        String locale,


        @Schema(description = "Color of the initials avatar, from the app palette")
        @Pattern(regexp = "^(blue|violet|green|orange|pink|teal|red|slate)$", message = "Unknown avatar color")
        String avatarColor) {
}
