package com.mg.nmlonline.api.dto;

import jakarta.validation.constraints.NotBlank;

public record AdminPlayerKindRequestDto(@NotBlank String kind) {
}
