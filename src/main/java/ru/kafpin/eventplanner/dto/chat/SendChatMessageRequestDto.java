package ru.kafpin.eventplanner.dto.chat;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class SendChatMessageRequestDto {
    @NotBlank(message = "Текст сообщения не может быть пустым")
    private String messageText;
}
