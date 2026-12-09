package ru.kafpin.eventplanner.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import ru.kafpin.eventplanner.entity.EventOption;

import java.util.List;

@Repository
public interface EventOptionRepository extends JpaRepository<EventOption, Long> {
    List<EventOption> findByEventEventId(Long eventId);
}