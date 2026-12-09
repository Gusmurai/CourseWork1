package ru.kafpin.eventplanner.dto.vote;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class FinalizeVotingRequestDto {
    @NotNull(message = "Укажите ID выбранной даты")
    private Long dateOptionId;

    @NotNull(message = "Укажите ID выбранной локации")
    private Long locationOptionId;
}