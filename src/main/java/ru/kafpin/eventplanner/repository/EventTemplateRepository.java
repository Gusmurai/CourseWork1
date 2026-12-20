package ru.kafpin.eventplanner.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import ru.kafpin.eventplanner.entity.EventTemplate;

import java.util.List;
import java.util.Optional;

@Repository
public interface EventTemplateRepository extends JpaRepository<EventTemplate, Long> {
    @EntityGraph(attributePaths = {"creator", "type", "items", "items.unit"})
    List<EventTemplate> findByIsSystemTrueOrIsPublicTrueOrCreatorUserIdOrderByTitleAsc(Long creatorId);

    @EntityGraph(attributePaths = {"creator", "type", "items", "items.unit"})
    List<EventTemplate> findByIsSystemTrueOrderByTitleAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from EventTemplate t where t.templateId = :id")
    Optional<EventTemplate> findForUpdate(@Param("id") Long id);
}
