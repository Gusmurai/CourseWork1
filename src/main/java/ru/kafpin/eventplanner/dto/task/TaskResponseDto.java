package ru.kafpin.eventplanner.dto.task;

import lombok.Builder;
import lombok.Data;
import ru.kafpin.eventplanner.entity.enums.TaskStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class TaskResponseDto {
    private Long taskId;
    private String title;
    private String description;
    private Integer categoryId;
    private Integer unitId;
    private boolean editable;
    private boolean deletable;
    private String categoryName;
    private String unitShortName;
    private BigDecimal requiredQuantity;
    private BigDecimal bookedQuantity;   // Сумма уже забронированного объема
    private BigDecimal remainingQuantity; // Остаток: required - booked
    private BigDecimal estimatedCost;
    private LocalDateTime deadline;
    private TaskStatus status;
    private String authorName;
    private List<TaskAssignmentResponseDto> assignments;
}
