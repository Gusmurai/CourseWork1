package ru.kafpin.eventplanner.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import ru.kafpin.eventplanner.entity.Event;
import ru.kafpin.eventplanner.entity.enums.EventStatus;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface EventRepository extends JpaRepository<Event, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select event from Event event where event.eventId = :eventId")
    Optional<Event> findForUpdate(Long eventId);

    List<Event> findByCreatorUserId(Long creatorId);

    @Query("""
            select event.eventId from Event event
            where event.status = :status and event.votingClosed = false and event.votingClosesAt <= :now
            order by event.eventId
            """)
    List<Long> findExpiredPolls(EventStatus status, LocalDateTime now);

    // Для фоновых напоминаний за 24 часа
    @EntityGraph(attributePaths = "creator")
    List<Event> findByStatusAndFinalDateBetween(EventStatus status, LocalDateTime start, LocalDateTime end);

    @Modifying
    @Transactional
    @Query("""
            update Event event set event.status = :newStatus
            where event.status = :expectedStatus and event.finalDate < :now
            """)
    int transitionPastEvents(EventStatus expectedStatus, EventStatus newStatus, LocalDateTime now);
}
