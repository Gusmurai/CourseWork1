package ru.kafpin.eventplanner.dto.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record UpdateAdminUserRequestDto(
        @NotBlank(message = "Введите имя") @Size(max = 50, message = "Имя должно содержать до 50 символов") String firstName,
        @NotBlank(message = "Введите фамилию") @Size(max = 50, message = "Фамилия должна содержать до 50 символов") String lastName,
        @Size(max = 20, message = "Телефон должен содержать до 20 символов") String phone
) {
}
