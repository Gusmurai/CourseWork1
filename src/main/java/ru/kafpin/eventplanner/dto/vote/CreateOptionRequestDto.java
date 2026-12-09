package ru.kafpin.eventplanner.dto.vote;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import ru.kafpin.eventplanner.entity.enums.OptionType;

@Data
public class CreateOptionRequestDto {
    @NotNull(message = "Укажите тип опции (DATE_TIME или LOCATION)")
    private OptionType optionType;

    @NotBlank(message = "Значение варианта не может быть пустым")
    @Size(max = 255, message = "Вариант должен содержать не более 255 символов")
    private String optionValue;
}
