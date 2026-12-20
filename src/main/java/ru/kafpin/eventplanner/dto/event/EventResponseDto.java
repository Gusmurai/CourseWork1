package ru.kafpin.eventplanner.dto.event;

import lombok.Builder;
import lombok.Data;
import ru.kafpin.eventplanner.entity.enums.EventMemberRole;
import ru.kafpin.eventplanner.entity.enums.EventStatus;

import java.time.LocalDateTime;

@Data
@Builder
public class EventResponseDto {
    private Long eventId;
    private String title;
    private String description;
    private EventStatus status;
    private EventMemberRole memberRole;
    private String eventTypeName;
    private String creatorName;
    private LocalDateTime finalDate;
    private String finalLocation;
    private LocalDateTime votingClosesAt;
    private boolean votingClosed;
    private LocalDateTime createdAt;
}
