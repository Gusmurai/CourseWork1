package ru.kafpin.eventplanner.dto.task;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class AssignTaskRequestDto extends BookTaskRequestDto {
    @NotNull(message = "Выберите исполнителя")
    @Positive(message = "Некорректный идентификатор исполнителя")
    private Long assigneeId;
}
