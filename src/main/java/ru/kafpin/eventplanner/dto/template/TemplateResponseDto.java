package ru.kafpin.eventplanner.dto.template;

import lombok.Builder;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Builder
public class TemplateResponseDto {
    private Long templateId;
    private String title;
    private String description;
    private String eventTypeName;
    private Boolean isSystem;
    private LocalDateTime createdAt;
}