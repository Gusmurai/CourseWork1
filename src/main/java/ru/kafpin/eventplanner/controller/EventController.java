package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.kafpin.eventplanner.config.security.SecurityUtils;
import ru.kafpin.eventplanner.dto.event.CreateEventRequestDto;
import ru.kafpin.eventplanner.dto.event.EventMemberResponseDto;
import ru.kafpin.eventplanner.dto.event.EventResponseDto;
import ru.kafpin.eventplanner.dto.event.InviteRequestDto;
import ru.kafpin.eventplanner.dto.event.InviteResponseDto;
import ru.kafpin.eventplanner.dto.event.RescheduleEventRequestDto;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.entity.enums.EventMemberRole;
import ru.kafpin.eventplanner.entity.enums.EventStatus;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.service.EventService;

import java.util.List;

@RestController
@RequestMapping("/api/events")
@RequiredArgsConstructor
@Tag(name = "5. Мероприятия", description = "Управление событиями, шаблонами и участниками")
public class EventController {

    private final EventService eventService;

    @PostMapping
    @Operation(summary = "Создать мероприятие (с возможностью развернуть шаблон)")
    @ApiResponse(responseCode = "201", description = "Мероприятие создано", useReturnTypeSchema = true)
    public ResponseEntity<EventResponseDto> createEvent(@Valid @RequestBody CreateEventRequestDto request) {
        User currentUser = SecurityUtils.getCurrentUser();
        return new ResponseEntity<>(eventService.createEvent(currentUser.getUserId(), request), HttpStatus.CREATED);
    }

    @GetMapping
    @Operation(summary = "Получить мои мероприятия (с опциональным фильтром по статусу)")
    public ResponseEntity<List<EventResponseDto>> getMyEvents(
            @RequestParam(required = false) EventStatus status) {
        User currentUser = SecurityUtils.getCurrentUser();
        return ResponseEntity.ok(eventService.getUserEvents(currentUser.getUserId(), status));
    }

    @GetMapping("/invitations")
    @Operation(summary = "Получить входящие приглашения на открытые мероприятия")
    public List<EventResponseDto> getMyInvitations() {
        return eventService.getPendingInvitations(SecurityUtils.getCurrentUser().getUserId());
    }

    @GetMapping("/{eventId}")
    @Operation(summary = "Получить детали мероприятия для участника")
    public EventResponseDto getEvent(@PathVariable Long eventId) {
        return eventService.getEvent(eventId, SecurityUtils.getCurrentUser().getUserId());
    }

    @PostMapping("/{eventId}/invitations")
    @Operation(summary = "Пригласить пользователей на мероприятие")
    @ApiResponse(responseCode = "201", description = "Запрос обработан, ответ содержит число новых приглашений",
            useReturnTypeSchema = true)
    public ResponseEntity<InviteResponseDto> inviteUsers(@PathVariable Long eventId, @Valid @RequestBody InviteRequestDto request) {
        User currentUser = SecurityUtils.getCurrentUser();
        int invitedCount = eventService.inviteUsers(eventId, currentUser.getUserId(), request.getUserIds());
        return ResponseEntity.status(HttpStatus.CREATED).body(new InviteResponseDto(invitedCount));
    }

    @PutMapping("/{eventId}/invitation/respond")
    @Operation(summary = "Принять или отклонить приглашение на мероприятие (status = ACCEPTED или DECLINED)")
    public ResponseEntity<Void> respondToInvitation(
            @PathVariable Long eventId,
            @RequestParam InvitationStatus status) {
        User currentUser = SecurityUtils.getCurrentUser();
        eventService.respondToInvitation(eventId, currentUser.getUserId(), status);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/{eventId}/cancel")
    @Operation(summary = "Отменить мероприятие (перевод в статус CANCELLED + email-оповещение участников)")
    public ResponseEntity<EventResponseDto> cancelEvent(@PathVariable Long eventId) {
        User currentUser = SecurityUtils.getCurrentUser();
        return ResponseEntity.ok(eventService.cancelEvent(eventId, currentUser.getUserId()));
    }



    @GetMapping("/{eventId}/members")
    @Operation(summary = "Получить список подтвердивших участие")
    public List<EventMemberResponseDto> getMembers(@PathVariable Long eventId) {
        return eventService.getMembers(eventId, SecurityUtils.getCurrentUser().getUserId());
    }

    @DeleteMapping("/{eventId}/members/{targetUserId}")
    @Operation(summary = "Исключить участника из мероприятия",
            description = "Доступно организатору открытого мероприятия. "
                    + "Участника с действующими или выполненными бронями по текущим задачам исключить нельзя.")
    @ApiResponse(responseCode = "204", description = "Участник исключен или уже отсутствует", content = @Content)
    public ResponseEntity<Void> removeMember(@PathVariable Long eventId, @PathVariable Long targetUserId) {
        eventService.removeMember(eventId, SecurityUtils.getCurrentUser().getUserId(), targetUserId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{eventId}/members/{targetUserId}/role")
    @Operation(summary = "Назначить помощника (HELPER) или вернуть статус гостя (GUEST)")
    public ResponseEntity<Void> changeMemberRole(
            @PathVariable Long eventId,
            @PathVariable Long targetUserId,
            @RequestParam EventMemberRole role) {
        User currentUser = SecurityUtils.getCurrentUser();
        eventService.changeMemberRole(eventId, currentUser.getUserId(), targetUserId, role);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/{eventId}/complete")
    @Operation(summary = "Завершить мероприятие организатором (перевод в статус COMPLETED)")
    public ResponseEntity<EventResponseDto> completeEvent(@PathVariable Long eventId) {
        User currentUser = SecurityUtils.getCurrentUser();
        return ResponseEntity.ok(eventService.completeEvent(eventId, currentUser.getUserId()));
    }

    @PutMapping("/{eventId}/reschedule")
    @Operation(summary = "Изменить дату или место подтверждённого мероприятия")
    public EventResponseDto rescheduleEvent(
            @PathVariable Long eventId, @Valid @RequestBody RescheduleEventRequestDto request) {
        return eventService.rescheduleEvent(eventId, SecurityUtils.getCurrentUser().getUserId(),
                request.newDate(), request.newLocation());
    }
}
