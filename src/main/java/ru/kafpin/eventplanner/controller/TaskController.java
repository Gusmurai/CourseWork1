package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.kafpin.eventplanner.config.security.SecurityUtils;
import ru.kafpin.eventplanner.dto.task.*;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.service.TaskService;

import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Tag(name = "7. Задачи и Брони", description = "Управление чек-листом, модерацией и долевым бронированием")
public class TaskController {

    private final TaskService taskService;

    @PostMapping("/events/{eventId}/tasks")
    @Operation(summary = "Создать задачу (Орг/Помощник создает APPROVED, Гость предлагает PENDING)")
    public ResponseEntity<TaskResponseDto> createTask(
            @PathVariable Long eventId,
            @Valid @RequestBody CreateTaskRequestDto request) {
        User currentUser = SecurityUtils.getCurrentUser();
        return new ResponseEntity<>(taskService.createTask(eventId, currentUser.getUserId(), request), HttpStatus.CREATED);
    }

    @GetMapping("/events/{eventId}/tasks")
    @Operation(summary = "Получить доступные задачи мероприятия, остатки и сведения о бронировании")
    public ResponseEntity<List<TaskResponseDto>> getEventTasks(@PathVariable Long eventId) {
        return ResponseEntity.ok(taskService.getEventTasks(eventId, SecurityUtils.getCurrentUser().getUserId()));
    }

    @PutMapping("/tasks/{taskId}/moderation")
    @Operation(summary = "Модерировать предложенную задачу (approve=true/false)")
    public ResponseEntity<Void> moderateTask(
            @PathVariable Long taskId,
            @RequestParam boolean approve) {
        User currentUser = SecurityUtils.getCurrentUser();
        taskService.moderateTask(taskId, currentUser.getUserId(), approve);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/tasks/{taskId}/book")
    @Operation(summary = "Забронировать долю задачи (с проверкой доступного остатка)")
    public ResponseEntity<Void> bookTask(
            @PathVariable Long taskId,
            @Valid @RequestBody BookTaskRequestDto request) {
        User currentUser = SecurityUtils.getCurrentUser();
        taskService.bookTask(taskId, currentUser.getUserId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @DeleteMapping("/assignments/{assignmentId}")
    @Operation(summary = "Отменить свою бронь (вернуть объем в пул свободных)")
    public ResponseEntity<Void> cancelAssignment(@PathVariable Long assignmentId) {
        User currentUser = SecurityUtils.getCurrentUser();
        taskService.cancelAssignment(assignmentId, currentUser.getUserId());
        return ResponseEntity.ok().build();
    }

    @PutMapping("/assignments/{assignmentId}/complete")
    @Operation(summary = "Отметить задачу выполненной и внести фактические расходы (чек)")
    public ResponseEntity<Void> completeAssignment(
            @PathVariable Long assignmentId,
            @Valid @RequestBody CompleteTaskRequestDto request) {
        User currentUser = SecurityUtils.getCurrentUser();
        taskService.completeAssignment(assignmentId, currentUser.getUserId(), request);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/assignments/{assignmentId}/verify-onsite")
    @Operation(summary = "Подтвердить доставку/выполнение задачи на месте (Организатор / Помощник)")
    public ResponseEntity<Void> verifyOnSite(@PathVariable Long assignmentId) {
        User currentUser = SecurityUtils.getCurrentUser();
        taskService.verifyOnSite(assignmentId, currentUser.getUserId());
        return ResponseEntity.ok().build();
    }


}

