package ru.kafpin.eventplanner.dto.template;

import lombok.Builder;
import lombok.Data;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class TemplateResponseDto {
    private Long templateId;
    private String title;
    private String description;
    private String eventTypeName;
    private Boolean isSystem;
    private TemplateVisibility visibility;
    private Integer typeId;
    private boolean owned;
    private boolean saved;
    private String author;
    private List<Item> items;
    private LocalDateTime createdAt;

    public record Item(String title, BigDecimal quantity, String unit, Integer categoryId, Integer unitId,
                       BigDecimal estimatedCost) {}
}
