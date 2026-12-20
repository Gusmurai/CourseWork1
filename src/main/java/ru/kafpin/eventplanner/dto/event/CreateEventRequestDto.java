package ru.kafpin.eventplanner.dto.event;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.time.LocalDateTime;

@Data
public class CreateEventRequestDto {
    @NotBlank(message = "Название мероприятия обязательно")
    private String title;

    private String description;

    @NotNull(message = "Укажите тип мероприятия")
    private Integer typeId;

    private Long templateId; // Необязательно (если создаем из шаблона)

    @Future(message = "Дата мероприятия должна быть в будущем")
    private LocalDateTime finalDate;

    @Size(max = 255)
    private String finalLocation;
}
