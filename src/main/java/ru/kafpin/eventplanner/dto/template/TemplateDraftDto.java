package ru.kafpin.eventplanner.dto.template;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.List;

public record TemplateDraftDto(
        @NotNull Integer typeId,
        @NotBlank @Size(max = 100) String title,
        @Size(max = 2000) String description,
        TemplateVisibility visibility,
        @NotNull @Size(max = 100) List<@NotNull @Valid Item> items) {

    public record Item(
            @NotBlank @Size(max = 100) String title,
            @NotNull Integer categoryId,
            @NotNull Integer unitId,
            @NotNull @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal quantity,
            @DecimalMin("0") @Digits(integer = 8, fraction = 2) BigDecimal estimatedCost) {}
}
