package ru.kafpin.eventplanner.entity;

import jakarta.persistence.*;
import lombok.*;
import ru.kafpin.eventplanner.entity.enums.AssignmentStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "task_assignments")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaskAssignment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "assignment_id")
    private Long assignmentId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "task_id", nullable = false)
    private Task task;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "allocated_quantity", nullable = false, precision = 10, scale = 2)
    private BigDecimal allocatedQuantity;

    @Column(name = "actual_expense", nullable = false, precision = 10, scale = 2)
    private BigDecimal actualExpense;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AssignmentStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @Column(name = "completed_on_time")
    private Boolean completedOnTime;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
        if (this.status == null) {
            this.status = AssignmentStatus.BOOKED;
        }
        if (this.actualExpense == null) {
            this.actualExpense = BigDecimal.ZERO;
        }
    }
}
