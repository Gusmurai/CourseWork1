package ru.kafpin.eventplanner.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.kafpin.eventplanner.dto.finance.FinanceSummaryResponseDto;
import ru.kafpin.eventplanner.entity.*;
import ru.kafpin.eventplanner.entity.enums.AssignmentStatus;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.repository.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Модульные тесты для финансового сервиса и алгоритма взаиморасчетов (Splitwise)")
class FinanceAndReportServiceTest {

    @Mock
    private EventRepository eventRepository;
    @Mock
    private EventMemberRepository eventMemberRepository;
    @Mock
    private TaskAssignmentRepository assignmentRepository;
    @Mock
    private TaskRepository taskRepository;

    @InjectMocks
    private FinanceAndReportService financeService;

    @Test
    @DisplayName("Сплитвайс-расчет: корректное вычисление общей суммы, равной доли и баланса участников")
    void calculateFinanceSummary_ShouldCalculateEqualSplitAndBalancesCorrectly() {
        // Arrange
        Long eventId = 1L;
        Event event = Event.builder().eventId(eventId).title("День рождения").build();

        User user1 = User.builder().userId(1L).firstName("Коля").lastName("Петров").build();
        User user2 = User.builder().userId(2L).firstName("Дима").lastName("Сидоров").build();
        User user3 = User.builder().userId(3L).firstName("Аня").lastName("Смирнова").build();

        // 3 подтвержденных участника
        EventMember m1 = EventMember.builder().user(user1).invitationStatus(InvitationStatus.ACCEPTED).build();
        EventMember m2 = EventMember.builder().user(user2).invitationStatus(InvitationStatus.ACCEPTED).build();
        EventMember m3 = EventMember.builder().user(user3).invitationStatus(InvitationStatus.ACCEPTED).build();

        // Чеки: Коля потратил 6000 руб, Дима 3000 руб, Аня 0 руб. Всего: 9000 руб.
        // Доля на человека: 9000 / 3 = 3000 руб.
        // Ожидаемый баланс: Коля (+3000, возврат), Дима (0, квит), Аня (-3000, должна внести)
        TaskAssignment a1 = TaskAssignment.builder()
                .user(user1)
                .actualExpense(new BigDecimal("6000.00"))
                .status(AssignmentStatus.COMPLETED)
                .build();
        TaskAssignment a2 = TaskAssignment.builder()
                .user(user2)
                .actualExpense(new BigDecimal("3000.00"))
                .status(AssignmentStatus.CONFIRMED_ON_SITE)
                .build();

        when(eventRepository.findById(eventId)).thenReturn(Optional.of(event));
        when(eventMemberRepository.findByIdEventId(eventId)).thenReturn(List.of(m1, m2, m3));
        when(assignmentRepository.findByTaskEventEventId(eventId)).thenReturn(List.of(a1, a2));

        // Act
        FinanceSummaryResponseDto result = financeService.calculateFinanceSummary(eventId);

        // Assert
        assertThat(result.getTotalSpent()).isEqualByComparingTo("9000.00");
        assertThat(result.getAcceptedMemberCount()).isEqualTo(3);
        assertThat(result.getSharePerPerson()).isEqualByComparingTo("3000.00");

        // Проверяем баланс Коли
        var balanceKolya = result.getBalances().stream()
                .filter(b -> b.getUserId().equals(1L))
                .findFirst().orElseThrow();
        assertThat(balanceKolya.getTotalPaid()).isEqualByComparingTo("6000.00");
        assertThat(balanceKolya.getBalance()).isEqualByComparingTo("3000.00"); // возврат 3000

        // Проверяем баланс Ани
        var balanceAnya = result.getBalances().stream()
                .filter(b -> b.getUserId().equals(3L))
                .findFirst().orElseThrow();
        assertThat(balanceAnya.getTotalPaid()).isEqualByComparingTo("0.00");
        assertThat(balanceAnya.getBalance()).isEqualByComparingTo("-3000.00"); // должна 3000
    }

    @Test
    @DisplayName("Рейтинг надежности: участник с 1 отменой и 1 выполнением получает рейтинг 50%")
    void calculateFinanceSummary_ShouldCalculateReliabilityRating() {
        // Arrange
        Long eventId = 1L;
        Event event = Event.builder().eventId(eventId).title("Поход").build();
        User user = User.builder().userId(1L).firstName("Вася").lastName("Пупкин").build();
        EventMember member = EventMember.builder().user(user).invitationStatus(InvitationStatus.ACCEPTED).build();

        TaskAssignment completed = TaskAssignment.builder()
                .user(user) // <-- Добавили привязку к пользователю
                .status(AssignmentStatus.COMPLETED)
                .actualExpense(BigDecimal.TEN)
                .build();
        TaskAssignment cancelled = TaskAssignment.builder().status(AssignmentStatus.CANCELLED).actualExpense(BigDecimal.ZERO).build();

        when(eventRepository.findById(eventId)).thenReturn(Optional.of(event));
        when(eventMemberRepository.findByIdEventId(eventId)).thenReturn(List.of(member));
        when(assignmentRepository.findByTaskEventEventId(eventId)).thenReturn(List.of(completed));
        when(assignmentRepository.findByUserUserId(1L)).thenReturn(List.of(completed, cancelled));

        // Act
        FinanceSummaryResponseDto result = financeService.calculateFinanceSummary(eventId);

        // Assert
        var balance = result.getBalances().get(0);
        // 1 выполнено из 2 (1 выполнено + 1 отменено) = 50.0%
        assertThat(balance.getReliabilityRating()).isEqualTo(50.0);
    }
}