package ru.kafpin.eventplanner.dto.task;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class CompleteTaskRequestDto {
    @DecimalMin(value = "0", message = "Фактические расходы не могут быть отрицательными")
    @Digits(integer = 8, fraction = 2, message = "Укажите сумму с точностью до копеек")
    private BigDecimal actualExpense;
}
