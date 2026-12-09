package ru.kafpin.eventplanner.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.kafpin.eventplanner.dto.chat.ChatMessageResponseDto;
import ru.kafpin.eventplanner.dto.chat.SendChatMessageRequestDto;
import ru.kafpin.eventplanner.entity.ChatMessage;
import ru.kafpin.eventplanner.entity.Event;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.entity.key.EventMemberId;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.repository.ChatMessageRepository;
import ru.kafpin.eventplanner.repository.EventMemberRepository;
import ru.kafpin.eventplanner.repository.EventRepository;
import ru.kafpin.eventplanner.repository.UserRepository;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ChatService {

    private final ChatMessageRepository chatMessageRepository;
    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final EventMemberRepository eventMemberRepository;

    @Transactional
    public ChatMessageResponseDto sendMessage(Long eventId, Long userId, SendChatMessageRequestDto request) {
        requireParticipant(eventId, userId);
        Event event = eventRepository.findForUpdate(eventId)
                .orElseThrow(() -> new AppException("Мероприятие не найдено", HttpStatus.NOT_FOUND));
        if (event.getStatus().isClosed()) {
            throw new AppException("Чат закрытого мероприятия доступен для чтения", HttpStatus.CONFLICT);
        }

        User sender = userRepository.findById(userId)
                .orElseThrow(() -> new AppException("Пользователь не найден", HttpStatus.NOT_FOUND));

        ChatMessage message = ChatMessage.builder()
                .event(event)
                .sender(sender)
                .messageText(request.getMessageText().trim())
                .build();

        message = chatMessageRepository.save(message);

        return mapToDto(message);
    }

    @Transactional(readOnly = true)
    public List<ChatMessageResponseDto> getEventMessages(Long eventId, Long userId) {
        requireParticipant(eventId, userId);
        return chatMessageRepository.findByEventEventIdOrderBySentAtAsc(eventId).stream()
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    private void requireParticipant(Long eventId, Long userId) {
        eventMemberRepository.findById(new EventMemberId(eventId, userId))
                .filter(member -> member.getInvitationStatus() == InvitationStatus.ACCEPTED)
                .orElseThrow(() -> new AppException("Чат доступен участникам мероприятия", HttpStatus.FORBIDDEN));
    }

    private ChatMessageResponseDto mapToDto(ChatMessage msg) {
        return ChatMessageResponseDto.builder()
                .messageId(msg.getMessageId())
                .senderId(msg.getSender().getUserId())
                .senderName(msg.getSender().getFirstName() + " " + msg.getSender().getLastName())
                .messageText(msg.getMessageText())
                .sentAt(msg.getSentAt())
                .build();
    }
}
