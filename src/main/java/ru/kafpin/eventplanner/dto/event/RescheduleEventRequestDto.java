package ru.kafpin.eventplanner.dto.event;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record RescheduleEventRequestDto(
        @Future(message = "Новая дата и время должны быть в будущем")
        LocalDateTime newDate,
        @Size(max = 255) String newLocation
) {}
