package ru.kafpin.eventplanner.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.kafpin.eventplanner.dto.event.CreateEventRequestDto;
import ru.kafpin.eventplanner.dto.event.EventMemberResponseDto;
import ru.kafpin.eventplanner.dto.event.EventResponseDto;
import ru.kafpin.eventplanner.entity.*;
import ru.kafpin.eventplanner.entity.enums.EventMemberRole;
import ru.kafpin.eventplanner.entity.enums.AssignmentStatus;
import ru.kafpin.eventplanner.entity.enums.EventStatus;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.entity.enums.Role;
import ru.kafpin.eventplanner.entity.enums.TaskStatus;
import ru.kafpin.eventplanner.entity.key.EventMemberId;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.repository.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;

@Service
@RequiredArgsConstructor
public class EventService {

    private final EventRepository eventRepository;
    private final EventTemplateRepository templateRepository;
    private final TemplateItemRepository templateItemRepository;
    private final EventTypeRepository eventTypeRepository;
    private final UserRepository userRepository;
    private final EventMemberRepository eventMemberRepository;
    private final TaskRepository taskRepository;
    private final TaskAssignmentRepository assignmentRepository;
    private final NotificationService notificationService;
    @Transactional
    public EventResponseDto createEvent(Long creatorId, CreateEventRequestDto request) {
        User creator = userRepository.findById(creatorId)
                .orElseThrow(() -> new AppException("Пользователь не найден", HttpStatus.NOT_FOUND));

        EventType eventType = eventTypeRepository.findById(request.getTypeId())
                .orElseThrow(() -> new AppException("Тип мероприятия не найден", HttpStatus.BAD_REQUEST));

        EventTemplate template = null;
        if (request.getTemplateId() != null) {
            template = templateRepository.findById(request.getTemplateId())
                    .filter(item -> item.isAvailableTo(creatorId))
                    .orElseThrow(() -> new AppException("Шаблон не найден", HttpStatus.BAD_REQUEST));
        }

        String location = request.getFinalLocation() == null ? null : request.getFinalLocation().strip();
        if (location != null && location.isEmpty()) location = null;
        // 1. Создаем мероприятие
        Event event = Event.builder()
                .creator(creator)
                .template(template)
                .type(eventType)
                .title(request.getTitle().trim())
                .description(request.getDescription())
                .finalDate(request.getFinalDate())
                .finalLocation(location)
                .status(request.getFinalDate() != null && location != null ? EventStatus.CONFIRMED : EventStatus.PLANNING)
                .build();

        event = eventRepository.save(event);

        // 2. Автоматически добавляем создателя как Организатора в event_members
        EventMember ownerMember = EventMember.builder()
                .id(new EventMemberId(event.getEventId(), creatorId))
                .event(event)
                .user(creator)
                .role(EventMemberRole.ORGANIZER)
                .invitationStatus(InvitationStatus.ACCEPTED)
                .build();
        eventMemberRepository.save(ownerMember);

        // 3. АЛГОРИТМ КЛОНИРОВАНИЯ: если выбран шаблон, разворачиваем его пункты в задачи
        if (template != null) {
            List<TemplateItem> items = templateItemRepository.findByTemplateTemplateId(template.getTemplateId());
            for (TemplateItem item : items) {
                Task task = Task.builder()
                        .event(event)
                        .author(creator)
                        .category(item.getCategory())
                        .unit(item.getUnit())
                        .title(item.getTitle())
                        .requiredQuantity(item.getRecommendedQuantity())
                        .estimatedCost(item.getEstimatedCost())
                        .status(TaskStatus.APPROVED)
                        .build();
                taskRepository.save(task);
            }
        }

        return mapToDto(event, EventMemberRole.ORGANIZER);
    }

    public List<EventResponseDto> getUserEvents(Long userId) {
        return getUserEvents(userId, null);
    }

    public List<EventResponseDto> getPendingInvitations(Long userId) {
        return eventMemberRepository.findByIdUserIdAndInvitationStatus(userId, InvitationStatus.INVITED).stream()
                .filter(member -> !member.getEvent().getStatus().isClosed())
                .map(member -> mapToDto(member.getEvent(), member.getRole()))
                .toList();
    }

    @Transactional
    public int inviteUsers(Long eventId, Long currentUserId, List<Long> userIds) {
        Event event = findEventForUpdate(eventId);
        requireOpenEvent(event);

        // Проверяем, что текущий пользователь — организатор или помощник
        EventMember requester = eventMemberRepository.findByIdEventIdAndIdUserId(eventId, currentUserId)
                .orElseThrow(() -> new AppException("Вы не являетесь участником этого мероприятия", HttpStatus.FORBIDDEN));

        if (requester.getInvitationStatus() != InvitationStatus.ACCEPTED
                || requester.getRole() == EventMemberRole.GUEST) {
            throw new AppException("У вас нет прав для приглашения участников", HttpStatus.FORBIDDEN);
        }

        List<User> recipients = new ArrayList<>();
        for (Long userId : new LinkedHashSet<>(userIds)) {
            User userToInvite = userRepository.findById(userId)
                    .orElseThrow(() -> new AppException("Пользователь с ID " + userId + " не найден", HttpStatus.NOT_FOUND));
            if (userToInvite.getRole() == Role.ROLE_ADMIN) {
                throw new AppException("Администратора нельзя пригласить на мероприятие", HttpStatus.FORBIDDEN);
            }

            EventMemberId memberId = new EventMemberId(eventId, userId);
            if (!eventMemberRepository.existsById(memberId)) {
                if (!userToInvite.getIsActive()) {
                    throw new AppException("Нельзя пригласить заблокированного пользователя", HttpStatus.CONFLICT);
                }
                EventMember newMember = EventMember.builder()
                        .id(memberId)
                        .event(event)
                        .user(userToInvite)
                        .role(EventMemberRole.GUEST)
                        .invitationStatus(InvitationStatus.INVITED)
                        .build();
                eventMemberRepository.save(newMember);
                recipients.add(userToInvite);
            }
        }
        recipients.forEach(user -> notificationService.notifyEventInvitation(event, user));
        return recipients.size();
    }
    // Назначение помощника организатором
    @Transactional
    public void changeMemberRole(Long eventId, Long organizerId, Long targetUserId, EventMemberRole newRole) {
        requireOpenEvent(findEventForUpdate(eventId));
        requireOrganizer(eventId, organizerId);

        EventMember targetMember = eventMemberRepository.findById(new EventMemberId(eventId, targetUserId))
                .orElseThrow(() -> new AppException("Участник не найден", HttpStatus.NOT_FOUND));

        if (targetMember.getRole() == EventMemberRole.ORGANIZER || newRole == EventMemberRole.ORGANIZER) {
            throw new AppException("Нельзя изменить роль главного организатора", HttpStatus.BAD_REQUEST);
        }
        if (targetMember.getInvitationStatus() != InvitationStatus.ACCEPTED) {
            throw new AppException("Участник ещё не подтвердил участие", HttpStatus.CONFLICT);
        }

        targetMember.setRole(newRole);
        eventMemberRepository.save(targetMember);
    }

    // Ручное завершение мероприятия организатором
    @Transactional
    public EventResponseDto completeEvent(Long eventId, Long userId) {
        Event event = findEventForUpdate(eventId);
        requireOrganizer(eventId, userId);
        if (event.getStatus() == EventStatus.COMPLETED) {
            return mapToDto(event, EventMemberRole.ORGANIZER);
        }
        requireOpenEvent(event);
        event.setStatus(EventStatus.COMPLETED);
        eventRepository.save(event);
        return mapToDto(event, EventMemberRole.ORGANIZER);
    }

    // Фильтрация списка событий (активные или архив/завершенные)
    public List<EventResponseDto> getUserEvents(Long userId, EventStatus statusFilter) {
        List<EventMember> memberships = eventMemberRepository.findByIdUserIdAndInvitationStatus(userId, InvitationStatus.ACCEPTED);

        return memberships.stream()
                .filter(member -> statusFilter == null || member.getEvent().getStatus() == statusFilter)
                .map(member -> mapToDto(member.getEvent(), member.getRole()))
                .toList();
    }

    @Transactional(readOnly = true)
    public EventResponseDto getEvent(Long eventId, Long userId) {
        EventMember member = eventMemberRepository.findById(new EventMemberId(eventId, userId))
                .filter(membership -> membership.getInvitationStatus() == InvitationStatus.ACCEPTED)
                .orElseThrow(() -> new AppException("Доступ запрещен", HttpStatus.FORBIDDEN));
        return mapToDto(member.getEvent(), member.getRole());
    }

    @Transactional
    public EventResponseDto cancelEvent(Long eventId, Long userId) {
        Event event = findEventForUpdate(eventId);
        requireOrganizer(eventId, userId);
        if (event.getStatus() == EventStatus.CANCELLED) {
            return mapToDto(event, EventMemberRole.ORGANIZER);
        }
        requireOpenEvent(event);
        event.setStatus(EventStatus.CANCELLED);
        eventRepository.save(event);

        // ТРИГГЕР №2: Рассылка email всем участникам об отмене
        List<User> recipients = eventRecipients(eventId);
        recipients.forEach(user -> notificationService.notifyEventCancelled(event, user));
        return mapToDto(event, EventMemberRole.ORGANIZER);
    }

    @Transactional(readOnly = true)
    public List<EventMemberResponseDto> getMembers(Long eventId, Long userId) {
        EventResponseDto event = getEvent(eventId, userId);
        boolean organizer = event.getMemberRole() == EventMemberRole.ORGANIZER;
        var usersWithAssignments = organizer && !event.getStatus().isClosed()
                ? assignmentRepository.findByTaskEventEventId(eventId).stream()
                .filter(assignment -> assignment.getStatus() != AssignmentStatus.CANCELLED
                        && assignment.getTask().getStatus() != TaskStatus.CANCELLED)
                .map(assignment -> assignment.getUser().getUserId()).collect(java.util.stream.Collectors.toSet())
                : java.util.Set.<Long>of();
        return eventMemberRepository.findByIdEventId(eventId).stream()
                .filter(member -> member.getInvitationStatus() == InvitationStatus.ACCEPTED)
                .map(member -> {
                    User user = member.getUser();
                    boolean removable = organizer && !event.getStatus().isClosed()
                            && member.getRole() != EventMemberRole.ORGANIZER
                            && !usersWithAssignments.contains(user.getUserId());
                    return new EventMemberResponseDto(user.getUserId(), user.getFirstName() + " " + user.getLastName(),
                            organizer ? user.getEmail() : null, member.getRole(), removable, user.getAvatarUrl());
                })
                .sorted(Comparator.comparing(EventMemberResponseDto::fullName).thenComparing(EventMemberResponseDto::userId))
                .toList();
    }

    @Transactional
    public void removeMember(Long eventId, Long organizerId, Long targetId) {
        Event event = findEventForUpdate(eventId);
        requireOrganizer(eventId, organizerId);
        requireOpenEvent(event);
        var target = eventMemberRepository.findById(new EventMemberId(eventId, targetId));
        if (target.isEmpty()) return;
        if (target.get().getRole() == EventMemberRole.ORGANIZER) {
            throw new AppException("Нельзя удалить организатора", HttpStatus.BAD_REQUEST);
        }
        if (assignmentRepository.existsByTaskEventEventIdAndUserUserIdAndStatusNotAndTaskStatusNot(
                eventId, targetId, AssignmentStatus.CANCELLED, TaskStatus.CANCELLED)) {
            throw new AppException("У участника есть активные или выполненные брони", HttpStatus.CONFLICT);
        }
        eventMemberRepository.delete(target.get());
    }

    /**
     * Меняет дату или место подтверждённого мероприятия и сохраняет уведомления.
     * @param eventId идентификатор мероприятия
     * @param userId идентификатор организатора
     * @param newDate новая дата или null для сохранения текущей
     * @param newLocation новое место или null для сохранения текущего
     * @return актуальная карточка мероприятия
     */
    @Transactional
    public EventResponseDto rescheduleEvent(Long eventId, Long userId, LocalDateTime newDate, String newLocation) {
        Event event = findEventForUpdate(eventId);
        requireOrganizer(eventId, userId);
        requireOpenEvent(event);
        if (newDate == null && (newLocation == null || newLocation.isBlank())) {
            throw new AppException("Укажите новую дату или место", HttpStatus.BAD_REQUEST);
        }
        LocalDateTime date = newDate == null ? event.getFinalDate() : newDate;
        String location = newLocation == null ? event.getFinalLocation() : newLocation.trim();
        if (location != null && location.isBlank()) {
            throw new AppException("Место не должно быть пустым", HttpStatus.BAD_REQUEST);
        }
        if (date != null && !date.isAfter(LocalDateTime.now())) {
            throw new AppException("Новая дата и время должны быть в будущем", HttpStatus.BAD_REQUEST);
        }
        if (java.util.Objects.equals(date, event.getFinalDate()) && java.util.Objects.equals(location, event.getFinalLocation())) {
            return mapToDto(event, EventMemberRole.ORGANIZER);
        }
        event.setFinalDate(date);
        event.setFinalLocation(location);
        if (event.getStatus() == EventStatus.PLANNING && date != null && location != null) {
            event.setStatus(EventStatus.CONFIRMED);
        }
        eventRepository.save(event);

        String title = event.getTitle();
        List<User> recipients = eventRecipients(eventId);
        if (date != null) recipients.forEach(user -> notificationService.notifyEventRescheduled(title, date, location, user));
        return mapToDto(event, EventMemberRole.ORGANIZER);
    }

    private List<User> eventRecipients(Long eventId) {
        return eventMemberRepository.findByIdEventId(eventId).stream()
                .filter(member -> member.getInvitationStatus() != InvitationStatus.DECLINED)
                .map(EventMember::getUser)
                .toList();
    }

    private void requireOrganizer(Long eventId, Long userId) {
        eventMemberRepository.findById(new EventMemberId(eventId, userId))
                .filter(member -> member.getInvitationStatus() == InvitationStatus.ACCEPTED
                        && member.getRole() == EventMemberRole.ORGANIZER)
                .orElseThrow(() -> new AppException("Действие доступно только организатору", HttpStatus.FORBIDDEN));
    }

    private EventResponseDto mapToDto(Event event, EventMemberRole role) {
        return EventResponseDto.builder()
                .eventId(event.getEventId())
                .title(event.getTitle())
                .description(event.getDescription())
                .status(event.getStatus())
                .memberRole(role)
                .eventTypeName(event.getType().getName())
                .creatorName(event.getCreator().getFirstName() + " " + event.getCreator().getLastName())
                .finalDate(event.getFinalDate())
                .finalLocation(event.getFinalLocation())
                .votingClosesAt(event.getVotingClosesAt())
                .votingClosed(event.isVotingClosed())
                .createdAt(event.getCreatedAt())
                .build();
    }
    @Transactional
    public void respondToInvitation(Long eventId, Long userId, InvitationStatus status) {
        if (status != InvitationStatus.ACCEPTED && status != InvitationStatus.DECLINED) {
            throw new AppException("Приглашение можно принять или отклонить", HttpStatus.BAD_REQUEST);
        }
        Event event = findEventForUpdate(eventId);
        EventMember member = eventMemberRepository.findById(new EventMemberId(eventId, userId))
                .orElseThrow(() -> new AppException("Приглашение не найдено", HttpStatus.NOT_FOUND));
        if (member.getRole() == EventMemberRole.ORGANIZER) {
            throw new AppException("Организатор не может отвечать на приглашение", HttpStatus.CONFLICT);
        }
        if (member.getInvitationStatus() == status) {
            return;
        }
        requireOpenEvent(event);
        if (member.getInvitationStatus() != InvitationStatus.INVITED) {
            throw new AppException("На приглашение уже ответили", HttpStatus.CONFLICT);
        }

        member.setInvitationStatus(status);
        eventMemberRepository.save(member);

        // ТРИГГЕР №12: Уведомление организатору о принятии/отклонении
        User responder = userRepository.findById(userId)
                .orElseThrow(() -> new AppException("Пользователь не найден", HttpStatus.NOT_FOUND));
        notificationService.notifyInvitationResponse(event, responder, status == InvitationStatus.ACCEPTED);
    }

    private Event findEventForUpdate(Long eventId) {
        return eventRepository.findForUpdate(eventId)
                .orElseThrow(() -> new AppException("Мероприятие не найдено", HttpStatus.NOT_FOUND));
    }

    private void requireOpenEvent(Event event) {
        if (event.getStatus().isClosed()) {
            throw new AppException("Мероприятие уже закрыто", HttpStatus.CONFLICT);
        }
    }
}
