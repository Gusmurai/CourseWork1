package ru.kafpin.eventplanner.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import ru.kafpin.eventplanner.entity.Task;
import ru.kafpin.eventplanner.entity.enums.EventStatus;
import ru.kafpin.eventplanner.entity.enums.TaskStatus;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface TaskRepository extends JpaRepository<Task, Long> {
    @Query("select task.event.eventId from Task task where task.taskId = :taskId")
    Optional<Long> findEventId(Long taskId);

    @EntityGraph(attributePaths = {"author", "category", "unit"})
    List<Task> findByEventEventId(Long eventId);
    List<Task> findByEventEventIdAndStatus(Long eventId, TaskStatus status);

    long countByAuthorUserIdAndStatusAndEventStatusNotIn(
            Long userId, TaskStatus taskStatus, Collection<EventStatus> closedEventStatuses);
}
