package ru.kafpin.eventplanner.service;

import org.springframework.cache.annotation.CacheEvict;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.kafpin.eventplanner.dto.task.BookTaskRequestDto;
import ru.kafpin.eventplanner.dto.task.CompleteTaskRequestDto;
import ru.kafpin.eventplanner.dto.task.CreateTaskRequestDto;
import ru.kafpin.eventplanner.dto.task.TaskAssignmentResponseDto;
import ru.kafpin.eventplanner.dto.task.TaskResponseDto;
import ru.kafpin.eventplanner.entity.Event;
import ru.kafpin.eventplanner.entity.EventMember;
import ru.kafpin.eventplanner.entity.Task;
import ru.kafpin.eventplanner.entity.TaskAssignment;
import ru.kafpin.eventplanner.entity.TaskCategory;
import ru.kafpin.eventplanner.entity.UnitOfMeasure;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.entity.enums.AssignmentStatus;
import ru.kafpin.eventplanner.entity.enums.EventMemberRole;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.entity.enums.TaskStatus;
import ru.kafpin.eventplanner.entity.key.EventMemberId;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.repository.EventMemberRepository;
import ru.kafpin.eventplanner.repository.EventRepository;
import ru.kafpin.eventplanner.repository.TaskAssignmentRepository;
import ru.kafpin.eventplanner.repository.TaskCategoryRepository;
import ru.kafpin.eventplanner.repository.TaskRepository;
import ru.kafpin.eventplanner.repository.UnitOfMeasureRepository;
import ru.kafpin.eventplanner.repository.UserRepository;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TaskService {

    private final TaskRepository taskRepository;
    private final TaskAssignmentRepository assignmentRepository;
    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final TaskCategoryRepository categoryRepository;
    private final UnitOfMeasureRepository unitRepository;
    private final EventMemberRepository eventMemberRepository;
    private final NotificationService notificationService;

    @Transactional
    public TaskResponseDto createTask(Long eventId, Long userId, CreateTaskRequestDto request) {
        Event event = lockOpenEvent(eventId);
        EventMember member = requireAcceptedMember(eventId, userId);
        TaskCategory category = categoryRepository.findById(request.getCategoryId())
                .orElseThrow(() -> new AppException("Категория не найдена", HttpStatus.BAD_REQUEST));
        UnitOfMeasure unit = unitRepository.findById(request.getUnitId())
                .orElseThrow(() -> new AppException("Единица измерения не найдена", HttpStatus.BAD_REQUEST));

        TaskStatus status = isStaff(member) ? TaskStatus.APPROVED : TaskStatus.PENDING;
        Task task = taskRepository.save(Task.builder()
                .event(event)
                .author(member.getUser())
                .category(category)
                .unit(unit)
                .title(request.getTitle().trim())
                .description(request.getDescription())
                .requiredQuantity(request.getRequiredQuantity())
                .estimatedCost(orZero(request.getEstimatedCost()))
                .deadline(request.getDeadline() != null ? request.getDeadline() : event.getFinalDate())
                .status(status)
                .build());

        if (status == TaskStatus.PENDING) {
            notificationService.notifyTaskProposed(task);
        } else {
            notificationService.notifyNewTaskAdded(task);
        }
        return mapToDto(task, List.of(), userId, isStaff(member));
    }

    @Transactional(readOnly = true)
    public List<TaskResponseDto> getEventTasks(Long eventId, Long userId) {
        boolean staff = isStaff(requireAcceptedMember(eventId, userId));
        Map<Long, List<TaskAssignment>> byTask = assignmentsByTask(eventId);
        return taskRepository.findByEventEventId(eventId).stream()
                .filter(task -> task.getStatus() == TaskStatus.APPROVED || staff || task.getAuthor().getUserId().equals(userId))
                .sorted(Comparator.comparing(Task::getTaskId))
                .map(task -> mapToDto(task, byTask.getOrDefault(task.getTaskId(), List.of()), userId, staff))
                .toList();
    }

    @Transactional
    public void moderateTask(Long taskId, Long userId, boolean approve) {
        Task task = lockTask(taskId);
        requireStaff(task.getEvent().getEventId(), userId);
        TaskStatus decision = approve ? TaskStatus.APPROVED : TaskStatus.REJECTED;
        if (task.getStatus() == decision) {
            return;
        }
        if (task.getStatus() != TaskStatus.PENDING) {
            throw new AppException("Эта задача не находится на модерации", HttpStatus.CONFLICT);
        }
        task.setStatus(decision);
        taskRepository.save(task);
        notificationService.notifyTaskModerated(task, approve);
    }

    @Transactional
    public void bookTask(Long taskId, Long userId, BookTaskRequestDto request) {
        // Все изменения чек-листа берут одну блокировку до чтения остатка или состояния брони.
        Task task = lockTask(taskId);
        Long eventId = task.getEvent().getEventId();
        requireAcceptedMember(eventId, userId);
        if (task.getStatus() != TaskStatus.APPROVED) {
            throw new AppException("Нельзя забронировать задачу, которая не утверждена", HttpStatus.BAD_REQUEST);
        }
        BigDecimal remaining = remainingQuantity(task, bookedQuantity(activeAssignments(taskId)));
        if (request.getAllocatedQuantity().compareTo(remaining) > 0) {
            throw new AppException("Превышен доступный объем для бронирования. Доступно для брони: " + remaining,
                    HttpStatus.BAD_REQUEST);
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException("Пользователь не найден", HttpStatus.NOT_FOUND));
        assignmentRepository.save(TaskAssignment.builder()
                .task(task)
                .user(user)
                .allocatedQuantity(request.getAllocatedQuantity())
                .status(AssignmentStatus.BOOKED)
                .actualExpense(BigDecimal.ZERO)
                .build());

        if (checkIfAllTasksFullyBooked(eventId)) {
            notificationService.notifyAllTasksBooked(task.getEvent());
        }
    }

    @Transactional
    @CacheEvict(value = "users", key = "#userId")
    public void cancelAssignment(Long assignmentId, Long userId) {
        TaskAssignment assignment = lockAssignment(assignmentId);
        requireAssignmentOwner(assignment, userId);
        if (assignment.getStatus() == AssignmentStatus.CANCELLED) {
            return;
        }
        requireStatus(assignment, AssignmentStatus.BOOKED, "Отменить можно только активную бронь");
        assignment.setStatus(AssignmentStatus.CANCELLED);
        assignmentRepository.save(assignment);
        notificationService.notifyAssignmentCancelled(assignment);
    }

    @Transactional
    @CacheEvict(value = "users", key = "#userId")
    public void completeAssignment(Long assignmentId, Long userId, CompleteTaskRequestDto request) {
        TaskAssignment assignment = lockAssignment(assignmentId);
        requireAssignmentOwner(assignment, userId);
        BigDecimal expense = orZero(request.getActualExpense());
        if (assignment.getStatus() == AssignmentStatus.COMPLETED
                && expense.compareTo(assignment.getActualExpense()) == 0) {
            return;
        }
        requireStatus(assignment, AssignmentStatus.BOOKED, "Выполнить можно только активную бронь");
        assignment.setStatus(AssignmentStatus.COMPLETED);
        assignment.setActualExpense(expense);
        assignment.setCompletedAt(LocalDateTime.now());
        assignmentRepository.save(assignment);
        notificationService.notifyTaskCompleted(assignment);
    }

    @Transactional
    public void verifyOnSite(Long assignmentId, Long userId) {
        TaskAssignment assignment = lockAssignment(assignmentId);
        requireStaff(assignment.getTask().getEvent().getEventId(), userId);
        if (assignment.getStatus() == AssignmentStatus.CONFIRMED_ON_SITE) {
            return;
        }
        requireStatus(assignment, AssignmentStatus.COMPLETED, "Подтвердить можно только выполненную задачу");
        assignment.setStatus(AssignmentStatus.CONFIRMED_ON_SITE);
        assignmentRepository.save(assignment);
        notificationService.notifyTaskConfirmedOnSite(assignment);
    }

    private Task lockTask(Long taskId) {
        Long eventId = taskRepository.findEventId(taskId)
                .orElseThrow(() -> new AppException("Задача не найдена", HttpStatus.NOT_FOUND));
        lockOpenEvent(eventId);
        return taskRepository.findById(taskId)
                .orElseThrow(() -> new AppException("Задача не найдена", HttpStatus.NOT_FOUND));
    }

    private TaskAssignment lockAssignment(Long assignmentId) {
        Long eventId = assignmentRepository.findEventId(assignmentId)
                .orElseThrow(() -> new AppException("Бронь не найдена", HttpStatus.NOT_FOUND));
        lockOpenEvent(eventId);
        return assignmentRepository.findById(assignmentId)
                .orElseThrow(() -> new AppException("Бронь не найдена", HttpStatus.NOT_FOUND));
    }

    private Event lockOpenEvent(Long eventId) {
        Event event = eventRepository.findForUpdate(eventId)
                .orElseThrow(() -> new AppException("Мероприятие не найдено", HttpStatus.NOT_FOUND));
        if (event.getStatus().isClosed()) {
            throw new AppException("Чек-лист закрытого мероприятия доступен только для просмотра", HttpStatus.CONFLICT);
        }
        return event;
    }

    private EventMember requireAcceptedMember(Long eventId, Long userId) {
        return eventMemberRepository.findById(new EventMemberId(eventId, userId))
                .filter(member -> member.getInvitationStatus() == InvitationStatus.ACCEPTED)
                .orElseThrow(() -> new AppException("Подтвердите участие в мероприятии", HttpStatus.FORBIDDEN));
    }

    private void requireStaff(Long eventId, Long userId) {
        if (!isStaff(requireAcceptedMember(eventId, userId))) {
            throw new AppException("Недостаточно прав", HttpStatus.FORBIDDEN);
        }
    }

    private boolean isStaff(EventMember member) {
        return member.getRole() == EventMemberRole.ORGANIZER || member.getRole() == EventMemberRole.HELPER;
    }

    private void requireAssignmentOwner(TaskAssignment assignment, Long userId) {
        if (!assignment.getUser().getUserId().equals(userId)) {
            throw new AppException("Изменить можно только свою бронь", HttpStatus.FORBIDDEN);
        }
        requireAcceptedMember(assignment.getTask().getEvent().getEventId(), userId);
    }

    private void requireStatus(TaskAssignment assignment, AssignmentStatus status, String message) {
        if (assignment.getStatus() != status) {
            throw new AppException(message, HttpStatus.CONFLICT);
        }
    }

    private boolean checkIfAllTasksFullyBooked(Long eventId) {
        List<Task> approved = taskRepository.findByEventEventIdAndStatus(eventId, TaskStatus.APPROVED);
        if (approved.isEmpty()) {
            return false;
        }
        Map<Long, List<TaskAssignment>> byTask = assignmentsByTask(eventId);
        return approved.stream().allMatch(task -> {
            BigDecimal booked = bookedQuantity(byTask.getOrDefault(task.getTaskId(), List.of()));
            return remainingQuantity(task, booked).signum() == 0;
        });
    }

    private Map<Long, List<TaskAssignment>> assignmentsByTask(Long eventId) {
        return assignmentRepository.findByTaskEventEventId(eventId).stream()
                .collect(Collectors.groupingBy(assignment -> assignment.getTask().getTaskId()));
    }

    private List<TaskAssignment> activeAssignments(Long taskId) {
        return assignmentRepository.findByTaskTaskIdAndStatusNot(taskId, AssignmentStatus.CANCELLED);
    }

    private BigDecimal bookedQuantity(List<TaskAssignment> assignments) {
        return assignments.stream()
                .filter(assignment -> assignment.getStatus() != AssignmentStatus.CANCELLED)
                .map(TaskAssignment::getAllocatedQuantity)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal remainingQuantity(Task task, BigDecimal booked) {
        return task.getRequiredQuantity().subtract(booked).max(BigDecimal.ZERO);
    }

    private TaskResponseDto mapToDto(Task task, List<TaskAssignment> assignments, Long userId, boolean staff) {
        BigDecimal booked = bookedQuantity(assignments);
        List<TaskAssignmentResponseDto> visibleAssignments = assignments.stream()
                .filter(assignment -> staff || assignment.getUser().getUserId().equals(userId))
                .sorted(Comparator.comparing(TaskAssignment::getAssignmentId))
                .map(assignment -> new TaskAssignmentResponseDto(
                        assignment.getAssignmentId(), fullName(assignment.getUser()), assignment.getAllocatedQuantity(),
                        assignment.getActualExpense(), assignment.getStatus(), assignment.getUser().getUserId().equals(userId)))
                .toList();

        return TaskResponseDto.builder()
                .taskId(task.getTaskId())
                .title(task.getTitle())
                .description(task.getDescription())
                .categoryName(task.getCategory().getName())
                .unitShortName(task.getUnit().getShortName())
                .requiredQuantity(task.getRequiredQuantity())
                .bookedQuantity(booked)
                .remainingQuantity(remainingQuantity(task, booked))
                .estimatedCost(task.getEstimatedCost())
                .deadline(task.getDeadline())
                .status(task.getStatus())
                .authorName(fullName(task.getAuthor()))
                .assignments(visibleAssignments)
                .build();
    }

    private String fullName(User user) {
        return user.getFirstName() + " " + user.getLastName();
    }

    private BigDecimal orZero(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }
}
