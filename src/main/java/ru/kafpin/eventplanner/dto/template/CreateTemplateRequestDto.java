package ru.kafpin.eventplanner.dto.template;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateTemplateRequestDto(
        @NotNull Long eventId, @NotBlank @Size(max = 100) String title,
        @NotNull TemplateVisibility visibility
) {}
