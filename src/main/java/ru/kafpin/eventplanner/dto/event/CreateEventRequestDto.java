package ru.kafpin.eventplanner.dto.event;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class CreateEventRequestDto {
    @NotBlank(message = "Название мероприятия обязательно")
    private String title;

    private String description;

    @NotNull(message = "Укажите тип мероприятия")
    private Integer typeId;

    private Long templateId; // Необязательно (если создаем из шаблона)
}