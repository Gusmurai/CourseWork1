package ru.kafpin.eventplanner.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class CreateNamedReferenceDto {
    @NotBlank(message = "Наименование обязательно")
    @Size(max = 50, message = "Наименование должно содержать до 50 символов")
    private String name;
}
