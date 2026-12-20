package ru.kafpin.eventplanner.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import ru.kafpin.eventplanner.entity.TaskAssignment;
import ru.kafpin.eventplanner.entity.enums.AssignmentStatus;
import ru.kafpin.eventplanner.entity.enums.TaskStatus;

import java.util.List;
import java.util.Optional;

@Repository
public interface TaskAssignmentRepository extends JpaRepository<TaskAssignment, Long> {
    @Query("select assignment.task.event.eventId from TaskAssignment assignment where assignment.assignmentId = :assignmentId")
    Optional<Long> findEventId(Long assignmentId);

    boolean existsByTaskEventEventIdAndUserUserIdAndStatusNotAndTaskStatusNot(
            Long eventId, Long userId, AssignmentStatus status, TaskStatus taskStatus);

    List<TaskAssignment> findByTaskTaskId(Long taskId);

    // Выборка только активных броней (без отмененных) для расчета остатков
    List<TaskAssignment> findByTaskTaskIdAndStatusNot(Long taskId, AssignmentStatus status);
    @Query("""
            select a from TaskAssignment a where a.user.userId = :userId
            and (a.status <> ru.kafpin.eventplanner.entity.enums.AssignmentStatus.BOOKED
                or a.task.status <> ru.kafpin.eventplanner.entity.enums.TaskStatus.CANCELLED)
            """)
    List<TaskAssignment> findByUserUserId(Long userId);

    @EntityGraph(attributePaths = {"user", "task", "task.event"})
    List<TaskAssignment> findByTaskEventEventId(Long eventId);
}
