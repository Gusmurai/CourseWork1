package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.kafpin.eventplanner.entity.*;
import ru.kafpin.eventplanner.repository.*;

import java.util.List;

@RestController
@RequestMapping("/api/references")
@RequiredArgsConstructor
@Tag(name = "2. Справочники", description = "Получение общесистемных классификаторов")
public class ReferenceController {

    private final EventTypeRepository eventTypeRepository;
    private final TaskCategoryRepository taskCategoryRepository;
    private final UnitOfMeasureRepository unitOfMeasureRepository;

    @GetMapping("/event-types")
    @Cacheable("eventTypes")
    @Operation(summary = "Получить список типов мероприятий (кэшируется в RAM)")
    public ResponseEntity<List<EventType>> getEventTypes() {
        return ResponseEntity.ok(eventTypeRepository.findAll());
    }

    @GetMapping("/task-categories")
    @Cacheable("taskCategories")
    @Operation(summary = "Получить список категорий задач (кэшируется в RAM)")
    public ResponseEntity<List<TaskCategory>> getTaskCategories() {
        return ResponseEntity.ok(taskCategoryRepository.findAll());
    }

    @GetMapping("/units-of-measure")
    @Cacheable("unitsOfMeasure")
    @Operation(summary = "Получить список единиц измерения (кэшируется в RAM)")
    public ResponseEntity<List<UnitOfMeasure>> getUnitsOfMeasure() {
        return ResponseEntity.ok(unitOfMeasureRepository.findAll());
    }
}