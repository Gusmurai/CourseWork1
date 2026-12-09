package ru.kafpin.eventplanner.dto.event;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;
import java.util.List;

@Data
public class InviteRequestDto {
    @NotEmpty(message = "Список пользователей для приглашения не может быть пустым")
    @Size(max = 50, message = "За один раз можно пригласить до 50 пользователей")
    private List<@NotNull @Positive Long> userIds;
}
