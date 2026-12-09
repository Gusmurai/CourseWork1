package ru.kafpin.eventplanner.dto.task;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class CreateTaskRequestDto {
    @NotBlank(message = "Название задачи обязательно")
    @Size(max = 100, message = "Название задачи должно содержать до 100 символов")
    private String title;

    private String description;

    @NotNull(message = "Укажите категорию задачи")
    private Integer categoryId;

    @NotNull(message = "Укажите единицу измерения")
    private Integer unitId;

    @NotNull(message = "Укажите требуемое количество")
    @DecimalMin(value = "0.01", message = "Количество должно быть больше 0")
    @Digits(integer = 8, fraction = 2, message = "Укажите количество с точностью до двух знаков после запятой")
    private BigDecimal requiredQuantity;

    @DecimalMin(value = "0", message = "Плановая стоимость не может быть отрицательной")
    @Digits(integer = 8, fraction = 2, message = "Укажите плановую стоимость с точностью до копеек")
    private BigDecimal estimatedCost;

    private LocalDateTime deadline;
}
