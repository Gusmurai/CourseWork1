package ru.kafpin.eventplanner.dto.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RegisterRequestDto {

    @NotBlank(message = "Email не может быть пустым")
    @Email(message = "Некорректный формат email")
    private String email;

    @NotBlank(message = "Пароль не может быть пустым")
    @Size(min = 6, message = "Пароль должен содержать минимум 6 символов")
    private String password;

    @NotBlank(message = "Имя обязательно для заполнения")
    private String firstName;

    @NotBlank(message = "Фамилия обязательна для заполнения")
    private String lastName;

    @Size(max = 20, message = "Номер телефона должен содержать не более 20 символов")
    @Pattern(
            regexp = "(?=(?:[^0-9]*[0-9]){7,15}[^0-9]*$)\\+?(?:[0-9]+[ -]?)?(?:\\([0-9]+\\)[ -]?)?[0-9](?:[ -]?[0-9])*",
            message = "Некорректный номер телефона. Пример: +7 (999) 123-45-67")
    private String phone;

    public void setPhone(String phone) {
        this.phone = phone == null || phone.isBlank() ? null : phone.strip();
    }
}