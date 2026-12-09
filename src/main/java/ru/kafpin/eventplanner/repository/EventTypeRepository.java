package ru.kafpin.eventplanner.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import ru.kafpin.eventplanner.entity.EventType;

@Repository
public interface EventTypeRepository extends JpaRepository<EventType, Integer> {
}
