package ru.kafpin.eventplanner.dto.vote;

import lombok.Builder;
import lombok.Data;
import ru.kafpin.eventplanner.entity.enums.OptionType;

@Data
@Builder
public class EventOptionResponseDto {
    private Long optionId;
    private OptionType optionType;
    private String optionValue;
    private long votesCount; // Количество голосов за этот вариант
    private boolean votedByMe;
}
