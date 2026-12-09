package ru.kafpin.eventplanner.dto.task;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class BookTaskRequestDto {
    @NotNull(message = "Укажите забронируемый объем")
    @DecimalMin(value = "0.01", message = "Объем должен быть больше 0")
    @Digits(integer = 8, fraction = 2, message = "Укажите объём с точностью до двух знаков после запятой")
    private BigDecimal allocatedQuantity;
}
