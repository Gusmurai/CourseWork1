package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.kafpin.eventplanner.config.security.SecurityUtils;
import ru.kafpin.eventplanner.dto.chat.ChatMessageResponseDto;
import ru.kafpin.eventplanner.dto.chat.SendChatMessageRequestDto;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.service.ChatService;

import java.util.List;

@RestController
@RequestMapping("/api/events/{eventId}/chat")
@RequiredArgsConstructor
@Tag(name = "8. Чат", description = "Общий чат обсуждения мероприятия")
public class ChatController {

    private final ChatService chatService;

    @PostMapping
    @Operation(summary = "Отправить сообщение в чат мероприятия")
    @ApiResponse(responseCode = "201", description = "Сообщение отправлено", useReturnTypeSchema = true)
    public ResponseEntity<ChatMessageResponseDto> sendMessage(
            @PathVariable Long eventId,
            @Valid @RequestBody SendChatMessageRequestDto request) {
        User currentUser = SecurityUtils.getCurrentUser();
        return new ResponseEntity<>(chatService.sendMessage(eventId, currentUser.getUserId(), request), HttpStatus.CREATED);
    }

    @GetMapping
    @Operation(summary = "Получить историю сообщений чата мероприятия")
    public ResponseEntity<List<ChatMessageResponseDto>> getMessages(@PathVariable Long eventId) {
        User currentUser = SecurityUtils.getCurrentUser();
        return ResponseEntity.ok(chatService.getEventMessages(eventId, currentUser.getUserId()));
    }
}
