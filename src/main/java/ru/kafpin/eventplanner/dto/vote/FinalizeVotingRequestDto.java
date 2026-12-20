package ru.kafpin.eventplanner.dto.vote;

import lombok.Data;

@Data
public class FinalizeVotingRequestDto {
    private Long dateOptionId;

    private Long locationOptionId;
}
