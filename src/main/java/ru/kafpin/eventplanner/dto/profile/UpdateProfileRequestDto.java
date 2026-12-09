package ru.kafpin.eventplanner.dto.profile;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class UpdateProfileRequestDto {
    @NotBlank(message = "Имя обязательно для заполнения")
    @Size(max = 50, message = "Имя должно содержать не более 50 символов")
    private String firstName;

    @NotBlank(message = "Фамилия обязательна для заполнения")
    @Size(max = 50, message = "Фамилия должна содержать не более 50 символов")
    private String lastName;

    @Size(max = 20, message = "Телефон должен содержать не более 20 символов")
    private String phone;
    @Size(max = 255, message = "Ссылка на аватар должна содержать не более 255 символов")
    private String avatarUrl;
}
