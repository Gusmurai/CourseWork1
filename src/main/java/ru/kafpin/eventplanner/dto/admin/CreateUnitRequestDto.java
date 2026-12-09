package ru.kafpin.eventplanner.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateUnitRequestDto {
    @NotBlank(message = "Краткое наименование обязательно")
    @Size(max = 10, message = "Сокращение должно содержать до 10 символов")
    private String shortName;

    @NotBlank(message = "Полное наименование обязательно")
    @Size(max = 30, message = "Наименование должно содержать до 30 символов")
    private String fullName;
}
