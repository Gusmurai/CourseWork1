package ru.kafpin.eventplanner.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import ru.kafpin.eventplanner.entity.EventTemplate;

import java.util.List;

@Repository
public interface EventTemplateRepository extends JpaRepository<EventTemplate, Long> {
    List<EventTemplate> findByIsSystemTrueOrCreatorUserId(Long creatorId);
}