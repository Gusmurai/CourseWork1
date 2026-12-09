package ru.kafpin.eventplanner.dto.task;

import ru.kafpin.eventplanner.entity.enums.AssignmentStatus;

import java.math.BigDecimal;

public record TaskAssignmentResponseDto(
        Long assignmentId, String participantName, BigDecimal quantity, BigDecimal actualExpense,
        AssignmentStatus status, boolean mine
) {
}
