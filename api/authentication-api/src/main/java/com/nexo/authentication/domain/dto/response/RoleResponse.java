package com.nexo.authentication.domain.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Role that can be assigned to users")
public record RoleResponse(
        UUID id,
        String name,
        String description) {
}
