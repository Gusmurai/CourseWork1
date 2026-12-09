package ru.kafpin.eventplanner.dto.finance;

import lombok.Builder;
import lombok.Data;
import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
public class FinanceSummaryResponseDto {
    private BigDecimal totalPlanned;
    private BigDecimal totalSpent;       // Общая сумма фактических трат
    private int acceptedMemberCount;     // Количество участников с подтвержденным статусом
    private BigDecimal sharePerPerson;   // Доля на одного человека
    private List<MemberBalanceDto> balances; // Баланс по каждому участнику
    private List<TransferDto> transfers;

    @Data
    @Builder
    public static class MemberBalanceDto {
        private Long userId;
        private String fullName;
        private BigDecimal totalPaid;     // Сколько реально потратил участник
        private BigDecimal share;
        private BigDecimal balance;       // > 0 (ему должны вернуть), < 0 (он должен доплатить)
        private Double reliabilityRating;
        private long completedAssignments;
        private long cancelledAssignments;
        private long verifiedAssignments;
        private long activeAssignments;
    }

    public record TransferDto(Long fromUserId, String fromName, Long toUserId, String toName, BigDecimal amount) {}
}
