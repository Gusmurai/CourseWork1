package ru.kafpin.eventplanner.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import ru.kafpin.eventplanner.dto.task.BookTaskRequestDto;
import ru.kafpin.eventplanner.entity.*;
import ru.kafpin.eventplanner.entity.enums.AssignmentStatus;
import ru.kafpin.eventplanner.entity.enums.EventStatus;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.entity.enums.TaskStatus;
import ru.kafpin.eventplanner.entity.key.EventMemberId;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.repository.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Модульные тесты для бизнес-логики TaskService")
class TaskServiceTest {

    @Mock
    private TaskRepository taskRepository;
    @Mock
    private TaskAssignmentRepository assignmentRepository;
    @Mock
    private EventRepository eventRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private TaskCategoryRepository categoryRepository;
    @Mock
    private UnitOfMeasureRepository unitRepository;
    @Mock
    private EventMemberRepository eventMemberRepository;
    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private TaskService taskService;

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

        User user = User.builder().userId(userId).firstName("Коля").build();

        // Уже забронировано 4 шт другим участником
        TaskAssignment existingAssignment = TaskAssignment.builder()
                .allocatedQuantity(new BigDecimal("4.00"))
                .status(AssignmentStatus.BOOKED)
                .build();

        stubTaskLock(task, eventId);
        stubAcceptedMember(eventId, userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(assignmentRepository.findByTaskTaskIdAndStatusNot(taskId, AssignmentStatus.CANCELLED))
                .thenReturn(List.of(existingAssignment));

        BookTaskRequestDto request = new BookTaskRequestDto();
        request.setAllocatedQuantity(new BigDecimal("3.00")); // Бронируем еще 3 шт (останется 3)

        // Act (Выполнение действия)
        taskService.bookTask(taskId, userId, request);

        // Assert (Проверка результата)
        ArgumentCaptor<TaskAssignment> captor = ArgumentCaptor.forClass(TaskAssignment.class);
        verify(assignmentRepository).save(captor.capture());

        TaskAssignment saved = captor.getValue();
        assertThat(saved.getAllocatedQuantity()).isEqualByComparingTo("3.00");
        assertThat(saved.getStatus()).isEqualTo(AssignmentStatus.BOOKED);
        assertThat(saved.getUser().getUserId()).isEqualTo(userId);
    }

    @Test
    @DisplayName("Защита от перебронирования: бронирование больше остатка выбрасывает ошибку 400 Bad Request")
    void bookTask_WhenExceedsRemainingQuantity_ShouldThrowAppException() {
        // Arrange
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

        // Act & Assert
        assertThatThrownBy(() -> taskService.bookTask(taskId, userId, request))
                .isInstanceOf(AppException.class)
                .hasMessageContaining("Превышен доступный объем для бронирования")
                .extracting(e -> ((AppException) e).getStatus())
                .isEqualTo(HttpStatus.BAD_REQUEST);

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

    @Test
    @DisplayName("Отмена бронирования: статус меняется на CANCELLED и срабатывает триггер оповещения")
    void cancelAssignment_WhenCalledByOwner_ShouldCancelAndTriggerNotification() {
        // Arrange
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

        // Act
        taskService.cancelAssignment(assignmentId, userId);

        // Assert
        assertThat(assignment.getStatus()).isEqualTo(AssignmentStatus.CANCELLED);
        verify(assignmentRepository).save(assignment);
        verify(notificationService).notifyAssignmentCancelled(assignment);
    }

    @Test
    @DisplayName("Выполненная бронь сохраняет расходы и объём при попытке отмены")
    void completedAssignmentCannotBeCancelled() {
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

        assertThatThrownBy(() -> taskService.cancelAssignment(assignment.getAssignmentId(), userId))
                .isInstanceOf(AppException.class)
                .hasMessage("Отменить можно только активную бронь");

        verify(assignmentRepository, never()).save(any());
        assertThat(assignment.getActualExpense()).isEqualByComparingTo("95.00");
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
        when(eventMemberRepository.findById(new EventMemberId(eventId, userId)))
                .thenReturn(Optional.of(EventMember.builder().invitationStatus(InvitationStatus.ACCEPTED).build()));
    }
}
