package ru.kafpin.eventplanner.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import ru.kafpin.eventplanner.dto.task.AssignTaskRequestDto;
import ru.kafpin.eventplanner.dto.task.BookTaskRequestDto;
import ru.kafpin.eventplanner.dto.task.CreateTaskRequestDto;
import ru.kafpin.eventplanner.entity.*;
import ru.kafpin.eventplanner.entity.enums.AssignmentStatus;
import ru.kafpin.eventplanner.entity.enums.EventMemberRole;
import ru.kafpin.eventplanner.entity.enums.EventStatus;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.entity.enums.TaskStatus;
import ru.kafpin.eventplanner.entity.key.EventMemberId;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.repository.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

// MockitoExtension инициализирует тестовые двойники без запуска Spring.
@ExtendWith(MockitoExtension.class)
@DisplayName("Модульные тесты для бизнес-логики TaskService")
class TaskServiceTest {

    // @Mock заменяет репозитории и сервис уведомлений управляемыми двойниками.
    @Mock
    private TaskRepository taskRepository;
    @Mock
    private TaskAssignmentRepository assignmentRepository;
    @Mock
    private EventRepository eventRepository;
    @Mock
    private TaskCategoryRepository categoryRepository;
    @Mock
    private UnitOfMeasureRepository unitRepository;
    @Mock
    private EventMemberRepository eventMemberRepository;
    @Mock
    private NotificationService notificationService;
    @Mock
    private UserRepository userRepository;

    // @InjectMocks создаёт настоящий TaskService и передаёт ему двойники зависимостей.
    @InjectMocks
    private TaskService taskService;

    // ЛР 8. Метод 1 — createTask. Позитивный сценарий: гость подаёт пятое предложение.
    @Test
    void guestCanSubmitFifthActiveProposal() {
        // Arrange: у гостя уже четыре активных предложения.
        var request = stubTaskCreation(EventMemberRole.GUEST);
        stubActiveProposalCount(4);
        when(taskRepository.save(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));

        // Act: вызываем настоящий метод создания задачи.
        var result = taskService.createTask(10L, 2L, request);

        // Assert: проверяем статус в возвращённом DTO, затем порядок вызовов зависимостей.
        assertThat(result.getStatus()).isEqualTo(TaskStatus.PENDING);
        var calls = inOrder(userRepository, taskRepository, notificationService);
        calls.verify(userRepository).lockForTaskProposals(2L);
        calls.verify(taskRepository).countByAuthorUserIdAndStatusAndEventStatusNotIn(
                2L, TaskStatus.PENDING, List.of(EventStatus.COMPLETED, EventStatus.CANCELLED));
        calls.verify(taskRepository).save(any(Task.class));
        calls.verify(notificationService).notifyTaskProposed(any(Task.class));
    }

    // ЛР 8. Метод 1 — createTask. Негативный сценарий: лимит достигнут или превышен.
    @ParameterizedTest
    @ValueSource(longs = {5, 6})
    void guestAtOrAboveLimitCannotSubmitAnotherProposal(long activeProposals) {
        // Arrange: репозиторий сообщает о пяти или шести активных предложениях.
        var request = stubTaskCreation(EventMemberRole.GUEST);
        stubActiveProposalCount(activeProposals);

        // Act и Assert: вызов должен выбросить исключение со статусом CONFLICT.
        assertThatThrownBy(() -> taskService.createTask(10L, 2L, request))
                .isInstanceOfSatisfying(AppException.class, error -> {
                    assertThat(error.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error).hasMessageContaining("не более 5 активных предложений");
                });
        // При отказе сервис не вызывает сохранение и не обращается к сервису уведомлений.
        verify(taskRepository, never()).save(any(Task.class));
        verifyNoInteractions(notificationService);
    }

    @ParameterizedTest
    @EnumSource(value = EventMemberRole.class, names = {"ORGANIZER", "HELPER"})
    void staffCreatesApprovedTaskWithoutUsingProposalQuota(EventMemberRole role) {
        var request = stubTaskCreation(role);
        when(taskRepository.save(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = taskService.createTask(10L, 2L, request);

        assertThat(result.getStatus()).isEqualTo(TaskStatus.APPROVED);
        verifyNoInteractions(userRepository);
        verify(taskRepository, never()).countByAuthorUserIdAndStatusAndEventStatusNotIn(any(), any(), any());
        verify(notificationService).notifyNewTaskAdded(any(Task.class));
    }

    // ЛР 8. Метод 2 — bookTask. Позитивный сценарий: запрошенный объём доступен.
    @Test
    @DisplayName("Успешное долевое бронирование: часть объема задачи резервируется корректно")
    void bookTask_WhenValidQuantity_ShouldBookSuccessfully() {
        // Arrange (Подготовка данных)
        Long taskId = 1L;
        Long userId = 2L;
        Long eventId = 10L;

        Event event = Event.builder().eventId(eventId).title("Пикник").build();
        Task task = Task.builder()
                .taskId(taskId)
                .event(event)
                .requiredQuantity(new BigDecimal("10.00")) // Всего нужно 10 шт
                .status(TaskStatus.APPROVED)
                .build();

        // Уже забронировано 4 шт другим участником
        TaskAssignment existingAssignment = TaskAssignment.builder()
                .allocatedQuantity(new BigDecimal("4.00"))
                .status(AssignmentStatus.BOOKED)
                .build();

        stubTaskLock(task, eventId);
        stubAcceptedMember(eventId, userId);
        when(assignmentRepository.findByTaskTaskIdAndStatusNot(taskId, AssignmentStatus.CANCELLED))
                .thenReturn(List.of(existingAssignment));

        BookTaskRequestDto request = new BookTaskRequestDto();
        request.setAllocatedQuantity(new BigDecimal("3.00")); // Бронируем еще 3 шт (останется 3)

        // Act (Выполнение действия)
        taskService.bookTask(taskId, userId, request);

        // Assert: проверяем вызов save() и поля переданной в него брони.
        // ArgumentCaptor позволяет получить аргумент вызова save() для проверок.
        ArgumentCaptor<TaskAssignment> captor = ArgumentCaptor.forClass(TaskAssignment.class);
        verify(assignmentRepository).save(captor.capture());

        TaskAssignment saved = captor.getValue();
        assertThat(saved.getAllocatedQuantity()).isEqualByComparingTo("3.00");
        assertThat(saved.getStatus()).isEqualTo(AssignmentStatus.BOOKED);
        assertThat(saved.getUser().getUserId()).isEqualTo(userId);
    }

    @ParameterizedTest
    @EnumSource(value = EventMemberRole.class, names = {"ORGANIZER", "HELPER"})
    void staffCanAllocateAShareThatAppearsInTheAssigneesBookings(EventMemberRole role) {
        var task = assignableTask();
        stubTaskLock(task, 10L);
        stubMember(10L, 2L, role, InvitationStatus.ACCEPTED);
        stubAcceptedMember(10L, 3L);
        var existing = TaskAssignment.builder().task(task).assignmentId(101L)
                .user(User.builder().userId(4L).build()).status(AssignmentStatus.COMPLETED)
                .allocatedQuantity(new BigDecimal("7.50")).build();
        when(assignmentRepository.findByTaskTaskIdAndStatusNot(1L, AssignmentStatus.CANCELLED))
                .thenReturn(List.of(existing));

        assertThatThrownBy(() -> taskService.assignTask(1L, 2L, assignRequest("2.51")))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(assignmentRepository, never()).save(any());

        taskService.assignTask(1L, 2L, assignRequest("2.50"));

        var captor = ArgumentCaptor.forClass(TaskAssignment.class);
        verify(assignmentRepository).save(captor.capture());
        var assignment = captor.getValue();
        assertThat(assignment.getStatus()).isEqualTo(AssignmentStatus.BOOKED);
        assertThat(assignment.getUser().getUserId()).isEqualTo(3L);
        assignment.setAssignmentId(102L);
        when(taskRepository.findByEventEventId(10L)).thenReturn(List.of(task));
        when(assignmentRepository.findByTaskEventEventId(10L)).thenReturn(List.of(existing, assignment));

        var visibleTask = taskService.getEventTasks(10L, 3L).get(0);
        assertThat(visibleTask.getRemainingQuantity()).isEqualByComparingTo("0");
        assertThat(visibleTask.getAssignments()).filteredOn(a -> a.mine())
                .singleElement().satisfies(a -> assertThat(a.quantity()).isEqualByComparingTo("2.50"));
    }

    @Test
    void guestCannotAssignAShare() {
        stubTaskLock(assignableTask(), 10L);
        stubAcceptedMember(10L, 2L);

        assertThatThrownBy(() -> taskService.assignTask(1L, 2L, assignRequest("1")))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(assignmentRepository, never()).save(any());
    }

    @ParameterizedTest
    @EnumSource(value = InvitationStatus.class, names = "ACCEPTED", mode = EnumSource.Mode.EXCLUDE)
    void staffCanOnlyAssignToAcceptedMembers(InvitationStatus status) {
        stubTaskLock(assignableTask(), 10L);
        stubMember(10L, 2L, EventMemberRole.HELPER, InvitationStatus.ACCEPTED);
        stubMember(10L, 3L, EventMemberRole.GUEST, status);

        assertThatThrownBy(() -> taskService.assignTask(1L, 2L, assignRequest("1")))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getStatus()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(assignmentRepository, never()).save(any());
    }

    // ЛР 8. Метод 2 — bookTask. Негативный сценарий: запрос превышает доступный остаток.
    @Test
    @DisplayName("Защита от перебронирования: бронирование больше остатка выбрасывает ошибку 400 Bad Request")
    void bookTask_WhenExceedsRemainingQuantity_ShouldThrowAppException() {
        // Arrange: из 10 единиц свободны 2, участник запрашивает 5.
        Long taskId = 1L;
        Long userId = 2L;
        Long eventId = 10L;

        Event event = Event.builder().eventId(eventId).build();
        Task task = Task.builder()
                .taskId(taskId)
                .event(event)
                .requiredQuantity(new BigDecimal("10.00"))
                .status(TaskStatus.APPROVED)
                .build();

        TaskAssignment existing = TaskAssignment.builder()
                .allocatedQuantity(new BigDecimal("8.00")) // 8 уже занято, свободно только 2
                .status(AssignmentStatus.BOOKED)
                .build();

        stubTaskLock(task, eventId);
        stubAcceptedMember(eventId, userId);
        when(assignmentRepository.findByTaskTaskIdAndStatusNot(taskId, AssignmentStatus.CANCELLED))
                .thenReturn(List.of(existing));

        BookTaskRequestDto request = new BookTaskRequestDto();
        request.setAllocatedQuantity(new BigDecimal("5.00")); // Пытаемся взять 5 при доступных 2

        // Act и Assert: проверяем тип исключения, сообщение и статус BAD_REQUEST.
        assertThatThrownBy(() -> taskService.bookTask(taskId, userId, request))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Превышен доступный объем для бронирования")
                .extracting(e -> ((AppException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        // never() проверяет, что сервис ни разу не вызвал сохранение брони.
        verify(assignmentRepository, never()).save(any());
    }

    @Test
    @DisplayName("Запрет бронирования: нельзя забронировать задачу, находящуюся на модерации PENDING")
    void bookTask_WhenTaskNotApproved_ShouldThrowAppException() {
        // Arrange
        Long taskId = 1L;
        Long eventId = 10L;
        Task pendingTask = Task.builder()
                .taskId(taskId)
                .event(Event.builder().eventId(eventId).build())
                .status(TaskStatus.PENDING) // На модерации
                .build();

        stubTaskLock(pendingTask, eventId);
        stubAcceptedMember(eventId, 5L);

        BookTaskRequestDto request = new BookTaskRequestDto();
        request.setAllocatedQuantity(new BigDecimal("1.00"));

        // Act & Assert
        assertThatThrownBy(() -> taskService.bookTask(taskId, 5L, request))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Нельзя забронировать задачу, которая не утверждена")
                .extracting(e -> ((AppException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    // ЛР 8. Метод 3 — cancelAssignment. Позитивный сценарий: владелец отменяет активную бронь.
    @Test
    @DisplayName("Отмена бронирования: статус меняется на CANCELLED и срабатывает триггер оповещения")
    void cancelAssignment_WhenCalledByOwner_ShouldCancelAndTriggerNotification() {
        // Arrange: у участника есть активная бронь со статусом BOOKED.
        Long assignmentId = 100L;
        Long userId = 3L;
        Long eventId = 10L;

        User user = User.builder().userId(userId).firstName("Дима").build();
        Task task = Task.builder().taskId(1L).title("Угли").event(Event.builder().eventId(eventId).build()).build();
        TaskAssignment assignment = TaskAssignment.builder()
                .assignmentId(assignmentId)
                .user(user)
                .task(task)
                .status(AssignmentStatus.BOOKED)
                .build();

        stubAssignmentLock(assignment, eventId);
        stubAcceptedMember(eventId, userId);

        // Act: владелец брони вызывает её отмену.
        taskService.cancelAssignment(assignmentId, userId);

        // Assert: проверяем новый статус и вызовы репозитория и сервиса уведомлений.
        assertThat(assignment.getStatus()).isEqualTo(AssignmentStatus.CANCELLED);
        verify(assignmentRepository).save(assignment);
        verify(notificationService).notifyAssignmentCancelled(assignment);
    }

    // ЛР 8. Метод 3 — cancelAssignment. Негативный сценарий: бронь уже выполнена.
    @Test
    @DisplayName("Выполненная бронь сохраняет расходы и объём при попытке отмены")
    void completedAssignmentCannotBeCancelled() {
        // Arrange: у выполненной брони уже зафиксированы расходы.
        long eventId = 10L;
        long userId = 3L;
        TaskAssignment assignment = TaskAssignment.builder()
                .assignmentId(100L)
                .task(Task.builder().event(Event.builder().eventId(eventId).build()).build())
                .user(User.builder().userId(userId).build())
                .status(AssignmentStatus.COMPLETED)
                .actualExpense(new BigDecimal("95.00"))
                .build();
        stubAssignmentLock(assignment, eventId);
        stubAcceptedMember(eventId, userId);

        // Act и Assert: отмена выполненной брони должна завершиться исключением.
        assertThatThrownBy(() -> taskService.cancelAssignment(assignment.getAssignmentId(), userId))
                .isInstanceOf(AppException.class)
                .hasMessage("Отменить можно только активную бронь");

        // Проверяем отсутствие сохранения и сохранность суммы расходов в объекте брони.
        verify(assignmentRepository, never()).save(any());
        assertThat(assignment.getActualExpense()).isEqualByComparingTo("95.00");
    }

    // ЛР 8. Метод 4 — verifyOnSite. Позитивный сценарий: организатор или помощник подтверждает бронь.
    @ParameterizedTest
    @EnumSource(value = EventMemberRole.class, names = {"ORGANIZER", "HELPER"})
    void staffConfirmsOnlyTheSelectedBookedShare(EventMemberRole role) {
        // Arrange: у задачи две брони. Для подтверждения выбрана бронь Кати.
        long eventId = 10L;
        long staffId = 2L;
        var task = Task.builder().event(Event.builder().eventId(eventId).build())
                .status(TaskStatus.APPROVED).requiredQuantity(new BigDecimal("5"))
                .deadline(LocalDateTime.now().plusDays(1)).build();
        var katya = TaskAssignment.builder().assignmentId(100L).task(task)
                .user(User.builder().userId(3L).build()).status(AssignmentStatus.BOOKED)
                .allocatedQuantity(new BigDecimal("2")).actualExpense(BigDecimal.ZERO).build();
        var dima = TaskAssignment.builder().assignmentId(101L).task(task)
                .user(User.builder().userId(4L).build()).status(AssignmentStatus.BOOKED)
                .allocatedQuantity(new BigDecimal("3")).actualExpense(BigDecimal.ZERO).build();
        stubAssignmentLock(katya, eventId);
        when(eventMemberRepository.findById(new EventMemberId(eventId, staffId)))
                .thenReturn(Optional.of(EventMember.builder().role(role)
                        .invitationStatus(InvitationStatus.ACCEPTED).build()));

        // Act и Assert: подтверждаем выбранную бронь и проверяем возвращённый ID Кати.
        assertThat(taskService.verifyOnSite(katya.getAssignmentId(), staffId)).isEqualTo(3L);
        // Статус меняется только у выбранной брони.
        assertThat(katya.getStatus()).isEqualTo(AssignmentStatus.CONFIRMED_ON_SITE);
        assertThat(katya.getAllocatedQuantity()).isEqualByComparingTo("2");
        assertThat(katya.getCompletedAt()).isNotNull();
        assertThat(katya.getCompletedOnTime()).isTrue();
        assertThat(dima.getStatus()).isEqualTo(AssignmentStatus.BOOKED);
        assertThat(dima.getCompletedAt()).isNull();

        // Повторное подтверждение не приводит к повторному сохранению или уведомлению.
        taskService.verifyOnSite(katya.getAssignmentId(), staffId);
        verify(assignmentRepository).save(katya);
        verify(assignmentRepository, never()).save(dima);
        verify(notificationService).notifyTaskConfirmedOnSite(katya);
    }

    @Test
    void verificationOfCompletedSharePreservesCompletionAndExpense() {
        long eventId = 10L;
        long staffId = 2L;
        var completedAt = LocalDateTime.of(2026, 12, 1, 18, 0);
        var assignment = TaskAssignment.builder().assignmentId(100L)
                .task(Task.builder().event(Event.builder().eventId(eventId).build()).build())
                .user(User.builder().userId(3L).build()).status(AssignmentStatus.COMPLETED)
                .actualExpense(new BigDecimal("95.00")).completedAt(completedAt).completedOnTime(false).build();
        stubAssignmentLock(assignment, eventId);
        when(eventMemberRepository.findById(new EventMemberId(eventId, staffId)))
                .thenReturn(Optional.of(EventMember.builder().role(EventMemberRole.ORGANIZER)
                        .invitationStatus(InvitationStatus.ACCEPTED).build()));

        taskService.verifyOnSite(assignment.getAssignmentId(), staffId);

        assertThat(assignment.getStatus()).isEqualTo(AssignmentStatus.CONFIRMED_ON_SITE);
        assertThat(assignment.getCompletedAt()).isEqualTo(completedAt);
        assertThat(assignment.getCompletedOnTime()).isFalse();
        assertThat(assignment.getActualExpense()).isEqualByComparingTo("95.00");
    }

    // ЛР 8. Метод 4 — verifyOnSite. Негативный сценарий: гость пытается подтвердить чужую бронь.
    @Test
    void participantCannotConfirmAnotherParticipantsShare() {
        // Arrange: бронь принадлежит другому участнику, у вызывающего роль GUEST.
        long eventId = 10L;
        long participantId = 2L;
        var assignment = TaskAssignment.builder().assignmentId(100L)
                .task(Task.builder().event(Event.builder().eventId(eventId).build()).build())
                .user(User.builder().userId(3L).build()).status(AssignmentStatus.BOOKED).build();
        stubAssignmentLock(assignment, eventId);
        when(eventMemberRepository.findById(new EventMemberId(eventId, participantId)))
                .thenReturn(Optional.of(EventMember.builder().role(EventMemberRole.GUEST)
                        .invitationStatus(InvitationStatus.ACCEPTED).build()));

        // Act и Assert: проверяем отказ FORBIDDEN, исходный статус и отсутствие сохранения.
        assertThatThrownBy(() -> taskService.verifyOnSite(assignment.getAssignmentId(), participantId))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(assignment.getStatus()).isEqualTo(AssignmentStatus.BOOKED);
        verify(assignmentRepository, never()).save(any());
    }

    @Test
    void deleteTaskProtectsCompletedAssignmentsAndExpenses() {
        var task = Task.builder().taskId(1L).event(Event.builder().eventId(10L).build())
                .status(TaskStatus.APPROVED).build();
        stubTaskLock(task, 10L);
        when(eventMemberRepository.findById(new EventMemberId(10L, 2L)))
                .thenReturn(Optional.of(EventMember.builder().role(EventMemberRole.ORGANIZER)
                        .invitationStatus(InvitationStatus.ACCEPTED).build()));
        var booking = TaskAssignment.builder().status(AssignmentStatus.CONFIRMED_ON_SITE).build();
        when(assignmentRepository.findByTaskTaskId(1L)).thenReturn(List.of(booking));

        assertThatThrownBy(() -> taskService.deleteTask(1L, 2L)).isInstanceOf(AppException.class);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.APPROVED);

        booking.setStatus(AssignmentStatus.BOOKED);
        booking.setActualExpense(BigDecimal.TEN);
        assertThatThrownBy(() -> taskService.deleteTask(1L, 2L)).isInstanceOf(AppException.class);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.APPROVED);

        booking.setActualExpense(BigDecimal.ZERO);
        taskService.deleteTask(1L, 2L);
        assertThat(task.getStatus()).isEqualTo(TaskStatus.CANCELLED);
        assertThat(booking.getStatus()).isEqualTo(AssignmentStatus.BOOKED);
    }

    private CreateTaskRequestDto stubTaskCreation(EventMemberRole role) {
        stubOpenEvent(10L);
        stubMember(10L, 2L, role, InvitationStatus.ACCEPTED);
        when(categoryRepository.findById(1))
                .thenReturn(Optional.of(TaskCategory.builder().categoryId(1).build()));
        when(unitRepository.findById(1))
                .thenReturn(Optional.of(UnitOfMeasure.builder().unitId(1).shortName("кг").build()));
        var request = new CreateTaskRequestDto();
        request.setTitle("Продукты");
        request.setCategoryId(1);
        request.setUnitId(1);
        request.setRequiredQuantity(BigDecimal.ONE);
        return request;
    }

    private void stubActiveProposalCount(long count) {
        when(userRepository.lockForTaskProposals(2L)).thenReturn(Optional.of(2L));
        when(taskRepository.countByAuthorUserIdAndStatusAndEventStatusNotIn(
                2L, TaskStatus.PENDING, List.of(EventStatus.COMPLETED, EventStatus.CANCELLED))).thenReturn(count);
    }

    private void stubTaskLock(Task task, Long eventId) {
        when(taskRepository.findEventId(task.getTaskId())).thenReturn(Optional.of(eventId));
        when(taskRepository.findById(task.getTaskId())).thenReturn(Optional.of(task));
        stubOpenEvent(eventId);
    }

    private void stubAssignmentLock(TaskAssignment assignment, Long eventId) {
        when(assignmentRepository.findEventId(assignment.getAssignmentId())).thenReturn(Optional.of(eventId));
        when(assignmentRepository.findById(assignment.getAssignmentId())).thenReturn(Optional.of(assignment));
        stubOpenEvent(eventId);
    }

    private void stubOpenEvent(Long eventId) {
        when(eventRepository.findForUpdate(eventId))
                .thenReturn(Optional.of(Event.builder().eventId(eventId).status(EventStatus.PLANNING).build()));
    }

    private void stubAcceptedMember(Long eventId, Long userId) {
        stubMember(eventId, userId, EventMemberRole.GUEST, InvitationStatus.ACCEPTED);
    }

    private void stubMember(Long eventId, Long userId, EventMemberRole role, InvitationStatus status) {
        when(eventMemberRepository.findById(new EventMemberId(eventId, userId)))
                .thenReturn(Optional.of(EventMember.builder().role(role).invitationStatus(status)
                        .user(User.builder().userId(userId).build()).build()));
    }

    private Task assignableTask() {
        return Task.builder().taskId(1L).event(Event.builder().eventId(10L).build())
                .status(TaskStatus.APPROVED).requiredQuantity(BigDecimal.TEN)
                .author(User.builder().userId(2L).build())
                .category(TaskCategory.builder().categoryId(1).build())
                .unit(UnitOfMeasure.builder().unitId(1).shortName("кг").build()).build();
    }

    private AssignTaskRequestDto assignRequest(String quantity) {
        var request = new AssignTaskRequestDto();
        request.setAssigneeId(3L);
        request.setAllocatedQuantity(new BigDecimal(quantity));
        return request;
    }
}
