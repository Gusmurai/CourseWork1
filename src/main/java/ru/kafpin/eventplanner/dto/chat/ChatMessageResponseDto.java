package ru.kafpin.eventplanner.dto.chat;

import lombok.Builder;
import lombok.Data;
import java.time.LocalDateTime;

@Data
@Builder
public class ChatMessageResponseDto {
    private Long messageId;
    private Long senderId;
    private String senderName;
    private String messageText;
    private LocalDateTime sentAt;
}
