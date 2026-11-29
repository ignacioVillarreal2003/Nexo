package com.nexo.content.domain.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

public record ContentBriefsRequest(@NotNull @Size(min = 1, max = 200) List<@NotNull UUID> ids) {
}
