package ru.kafpin.eventplanner.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import ru.kafpin.eventplanner.entity.TemplateItem;

import java.util.List;

@Repository
public interface TemplateItemRepository extends JpaRepository<TemplateItem, Long> {
    List<TemplateItem> findByTemplateTemplateId(Long templateId);
}