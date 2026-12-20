package ru.kafpin.eventplanner.service;

import org.springframework.cache.annotation.CacheEvict;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.kafpin.eventplanner.dto.task.AssignTaskRequestDto;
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
import ru.kafpin.eventplanner.entity.enums.EventStatus;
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
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TaskService {

    private static final int MAX_ACTIVE_PROPOSALS = 5;
    private static final List<EventStatus> CLOSED_EVENT_STATUSES = Arrays.stream(EventStatus.values())
            .filter(EventStatus::isClosed)
            .toList();

    private final TaskRepository taskRepository;
    private final TaskAssignmentRepository assignmentRepository;
    private final EventRepository eventRepository;
    private final TaskCategoryRepository categoryRepository;
    private final UnitOfMeasureRepository unitRepository;
    private final EventMemberRepository eventMemberRepository;
    private final NotificationService notificationService;
    private final UserRepository userRepository;

    @Transactional
    public TaskResponseDto createTask(Long eventId, Long userId, CreateTaskRequestDto request) {
        Event event = lockOpenEvent(eventId);
        EventMember member = requireAcceptedMember(eventId, userId);
        TaskCategory category = categoryRepository.findById(request.getCategoryId())
                .orElseThrow(() -> new AppException("Категория не найдена", HttpStatus.BAD_REQUEST));
        UnitOfMeasure unit = unitRepository.findById(request.getUnitId())
                .orElseThrow(() -> new AppException("Единица измерения не найдена", HttpStatus.BAD_REQUEST));
        requireWholePieces(unit, request.getRequiredQuantity());

        boolean staff = isStaff(member);
        TaskStatus status = staff ? TaskStatus.APPROVED : TaskStatus.PENDING;
        if (status == TaskStatus.PENDING) {
            checkProposalLimit(userId);
        }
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
        return mapToDto(task, List.of(), userId, staff);
    }

    private void checkProposalLimit(Long userId) {
        // Блокировка автора защищает общий лимит при отправке предложений в разные мероприятия.
        userRepository.lockForTaskProposals(userId)
                .orElseThrow(() -> new AppException("Пользователь не найден", HttpStatus.NOT_FOUND));
        long activeProposals = taskRepository.countByAuthorUserIdAndStatusAndEventStatusNotIn(
                userId, TaskStatus.PENDING, CLOSED_EVENT_STATUSES);
        if (activeProposals >= MAX_ACTIVE_PROPOSALS) {
            throw new AppException("Можно иметь не более " + MAX_ACTIVE_PROPOSALS
                    + " активных предложений задач. Дождитесь модерации или удалите одно из предложений.",
                    HttpStatus.CONFLICT);
        }
    }

    @Transactional(readOnly = true)
    public List<TaskResponseDto> getEventTasks(Long eventId, Long userId) {
        boolean staff = isStaff(requireAcceptedMember(eventId, userId));
        Map<Long, List<TaskAssignment>> byTask = assignmentsByTask(eventId);
        return taskRepository.findByEventEventId(eventId).stream()
                .filter(task -> task.getStatus() == TaskStatus.APPROVED || staff || task.getAuthor().getUserId().equals(userId))
                .filter(task -> task.getStatus() != TaskStatus.CANCELLED)
                .sorted(Comparator.comparing(Task::getTaskId))
                .map(task -> mapToDto(task, byTask.getOrDefault(task.getTaskId(), List.of()), userId, staff))
                .toList();
    }

    @Transactional
    public TaskResponseDto updateTask(Long taskId, Long userId, CreateTaskRequestDto request) {
        Task task = lockTask(taskId);
        requireAvailable(task);
        boolean staff = isStaff(requireAcceptedMember(task.getEvent().getEventId(), userId));
        requireTaskEditor(task, userId, staff);
        var assignments = assignmentRepository.findByTaskTaskId(taskId);
        boolean hasActiveAssignments = assignments.stream().anyMatch(a -> a.getStatus() != AssignmentStatus.CANCELLED);
        if (hasActiveAssignments && !Objects.equals(task.getUnit().getUnitId(), request.getUnitId())) {
            throw new AppException("Нельзя менять единицу измерения задачи с бронями", HttpStatus.CONFLICT);
        }
        if (request.getRequiredQuantity().compareTo(bookedQuantity(assignments)) < 0) {
            throw new AppException("Количество не может быть меньше уже забронированного", HttpStatus.CONFLICT);
        }
        TaskCategory category = categoryRepository.findById(request.getCategoryId())
                .orElseThrow(() -> new AppException("Категория не найдена", HttpStatus.BAD_REQUEST));
        UnitOfMeasure unit = unitRepository.findById(request.getUnitId())
                .orElseThrow(() -> new AppException("Единица измерения не найдена", HttpStatus.BAD_REQUEST));
        requireWholePieces(unit, request.getRequiredQuantity());

        task.setTitle(request.getTitle().trim());
        task.setDescription(request.getDescription());
        task.setCategory(category);
        task.setUnit(unit);
        task.setRequiredQuantity(request.getRequiredQuantity());
        task.setEstimatedCost(orZero(request.getEstimatedCost()));
        if (request.getDeadline() != null) {
            task.setDeadline(request.getDeadline());
        }
        return mapToDto(task, assignments, userId, staff);
    }

    @Transactional
    public void deleteTask(Long taskId, Long userId) {
        Task task = lockTask(taskId);
        boolean staff = isStaff(requireAcceptedMember(task.getEvent().getEventId(), userId));
        requireTaskEditor(task, userId, staff);
        if (isDeletionBlocked(assignmentRepository.findByTaskTaskId(taskId))) {
            throw new AppException("Нельзя удалить задачу с выполнением или внесёнными расходами", HttpStatus.CONFLICT);
        }
        // Сохраняем историю броней, включая отмены, сделанные самими участниками.
        task.setStatus(TaskStatus.CANCELLED);
    }

    private boolean canManageTask(Task task, Long userId, boolean staff) {
        return staff || (task.getStatus() == TaskStatus.PENDING && Objects.equals(task.getAuthor().getUserId(), userId));
    }

    private void requireTaskEditor(Task task, Long userId, boolean staff) {
        if (!canManageTask(task, userId, staff)) {
            throw new AppException("Недостаточно прав для изменения задачи", HttpStatus.FORBIDDEN);
        }
    }

    private boolean isDeletionBlocked(List<TaskAssignment> assignments) {
        return assignments.stream().anyMatch(a -> a.getStatus() == AssignmentStatus.COMPLETED
                || a.getStatus() == AssignmentStatus.CONFIRMED_ON_SITE
                || orZero(a.getActualExpense()).signum() != 0);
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
        EventMember member = requireAcceptedMember(task.getEvent().getEventId(), userId);
        createAssignment(task, member.getUser(), request.getAllocatedQuantity());
    }

    @Transactional
    public void assignTask(Long taskId, Long userId, AssignTaskRequestDto request) {
        Task task = lockTask(taskId);
        Long eventId = task.getEvent().getEventId();
        requireStaff(eventId, userId);
        EventMember assignee = eventMemberRepository.findById(new EventMemberId(eventId, request.getAssigneeId()))
                .filter(member -> member.getInvitationStatus() == InvitationStatus.ACCEPTED)
                .orElseThrow(() -> new AppException("Исполнитель должен подтвердить участие в этом мероприятии",
                        HttpStatus.BAD_REQUEST));
        createAssignment(task, assignee.getUser(), request.getAllocatedQuantity());
    }

    private void createAssignment(Task task, User assignee, BigDecimal quantity) {
        if (task.getStatus() != TaskStatus.APPROVED) {
            throw new AppException("Нельзя забронировать задачу, которая не утверждена", HttpStatus.BAD_REQUEST);
        }
        requireWholePieces(task.getUnit(), quantity);
        BigDecimal remaining = remainingQuantity(task, bookedQuantity(activeAssignments(task.getTaskId())));
        if (quantity.compareTo(remaining) > 0) {
            throw new AppException("Превышен доступный объем для бронирования. Доступно для брони: " + remaining,
                    HttpStatus.BAD_REQUEST);
        }
        assignmentRepository.save(TaskAssignment.builder()
                .task(task)
                .user(assignee)
                .allocatedQuantity(quantity)
                .status(AssignmentStatus.BOOKED)
                .actualExpense(BigDecimal.ZERO)
                .build());

        if (checkIfAllTasksFullyBooked(task.getEvent().getEventId())) {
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
        recordCompletion(assignment);
        assignmentRepository.save(assignment);
        notificationService.notifyTaskCompleted(assignment);
    }

    @Transactional
    @CacheEvict(value = "users", key = "#result")
    public Long verifyOnSite(Long assignmentId, Long userId) {
        TaskAssignment assignment = lockAssignment(assignmentId);
        requireStaff(assignment.getTask().getEvent().getEventId(), userId);
        Long participantId = assignment.getUser().getUserId();
        if (assignment.getStatus() == AssignmentStatus.CONFIRMED_ON_SITE) {
            return participantId;
        }
        if (assignment.getStatus() == AssignmentStatus.BOOKED && !participantId.equals(userId)) {
            recordCompletion(assignment);
        } else {
            requireStatus(assignment, AssignmentStatus.COMPLETED,
                    "Подтвердить можно выполненную бронь или активную бронь другого участника");
        }
        assignment.setStatus(AssignmentStatus.CONFIRMED_ON_SITE);
        assignmentRepository.save(assignment);
        notificationService.notifyTaskConfirmedOnSite(assignment);
        return participantId;
    }

    private void recordCompletion(TaskAssignment assignment) {
        LocalDateTime completedAt = LocalDateTime.now();
        assignment.setCompletedAt(completedAt);
        assignment.setCompletedOnTime(AssignmentDiscipline.isOnTime(assignment, completedAt));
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
        TaskAssignment assignment = assignmentRepository.findById(assignmentId)
                .orElseThrow(() -> new AppException("Бронь не найдена", HttpStatus.NOT_FOUND));
        requireAvailable(assignment.getTask());
        return assignment;
    }

    private void requireAvailable(Task task) {
        if (task.getStatus() == TaskStatus.CANCELLED) {
            throw new AppException("Задача удалена", HttpStatus.CONFLICT);
        }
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

    private void requireWholePieces(UnitOfMeasure unit, BigDecimal quantity) {
        if (unit == null || unit.getShortName() == null) return;
        String name = unit.getShortName().trim().replace(".", "");
        if ("шт".equalsIgnoreCase(name) && quantity.stripTrailingZeros().scale() > 0) {
            throw new AppException("Для штук укажите целое количество", HttpStatus.BAD_REQUEST);
        }
    }

    private TaskResponseDto mapToDto(Task task, List<TaskAssignment> assignments, Long userId, boolean staff) {
        BigDecimal booked = bookedQuantity(assignments);
        List<TaskAssignmentResponseDto> visibleAssignments = assignments.stream()
                .filter(assignment -> staff || assignment.getUser().getUserId().equals(userId)
                        || assignment.getStatus() != AssignmentStatus.CANCELLED)
                .sorted(Comparator.comparing(TaskAssignment::getAssignmentId))
                .map(assignment -> new TaskAssignmentResponseDto(
                        assignment.getAssignmentId(), fullName(assignment.getUser()), assignment.getAllocatedQuantity(),
                        staff || assignment.getUser().getUserId().equals(userId) ? assignment.getActualExpense() : null,
                        assignment.getStatus(), assignment.getUser().getUserId().equals(userId)))
                .toList();

        boolean editable = canManageTask(task, userId, staff);
        return TaskResponseDto.builder()
                .taskId(task.getTaskId())
                .title(task.getTitle())
                .description(task.getDescription())
                .categoryId(task.getCategory().getCategoryId())
                .unitId(task.getUnit().getUnitId())
                .editable(editable)
                .deletable(editable && !isDeletionBlocked(assignments))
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
