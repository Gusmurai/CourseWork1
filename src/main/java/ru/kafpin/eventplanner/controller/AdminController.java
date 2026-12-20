package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import ru.kafpin.eventplanner.config.security.SecurityUtils;
import ru.kafpin.eventplanner.dto.admin.AdminUserResponseDto;
import ru.kafpin.eventplanner.dto.admin.CreateNamedReferenceDto;
import ru.kafpin.eventplanner.dto.admin.CreateUnitRequestDto;
import ru.kafpin.eventplanner.dto.admin.UpdateAdminUserRequestDto;
import ru.kafpin.eventplanner.entity.EventType;
import ru.kafpin.eventplanner.entity.TaskCategory;
import ru.kafpin.eventplanner.entity.UnitOfMeasure;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.service.AdminService;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ROLE_ADMIN')") // Доступ только с ролью ROLE_ADMIN
@Tag(name = "10. Панель Администратора", description = "Управление пользователями и ведение справочников")
public class AdminController {

    private final AdminService adminService;

    @GetMapping("/users")
    @Operation(summary = "Получить список пользователей")
    public List<AdminUserResponseDto> getUsers() {
        return adminService.getUsers();
    }

    @PutMapping("/users/{userId}")
    @Operation(summary = "Изменить имя, фамилию и телефон пользователя")
    public AdminUserResponseDto updateUser(@PathVariable Long userId, @Valid @RequestBody UpdateAdminUserRequestDto dto) {
        return adminService.updateUser(userId, dto);
    }

    @PutMapping("/users/{userId}/status")
    @Operation(summary = "Заблокировать или активировать пользователя (active=true/false)")
    public ResponseEntity<Void> setUserActiveStatus(@PathVariable Long userId, @RequestParam boolean active) {
        if (!active && userId.equals(SecurityUtils.getCurrentUser().getUserId())) {
            throw new AppException("Нельзя заблокировать свой аккаунт", HttpStatus.CONFLICT);
        }
        adminService.setUserActiveStatus(userId, active);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/references/event-types")
    @Operation(summary = "Добавить новый тип мероприятия")
    @ApiResponse(responseCode = "201", description = "Тип мероприятия создан", useReturnTypeSchema = true)
    public ResponseEntity<EventType> createEventType(@Valid @RequestBody CreateNamedReferenceDto dto) {
        return new ResponseEntity<>(adminService.createEventType(dto), HttpStatus.CREATED);
    }

    @PutMapping("/references/event-types/{id}")
    @Operation(summary = "Изменить наименование типа мероприятия")
    public EventType updateEventType(@PathVariable Integer id, @Valid @RequestBody CreateNamedReferenceDto dto) {
        return adminService.updateEventType(id, dto);
    }

    @DeleteMapping("/references/event-types/{id}")
    @Operation(summary = "Удалить тип мероприятия (защищено ON DELETE RESTRICT)")
    public ResponseEntity<Void> deleteEventType(@PathVariable Integer id) {
        adminService.deleteEventType(id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/references/task-categories")
    @Operation(summary = "Добавить новую категорию задач")
    @ApiResponse(responseCode = "201", description = "Категория задач создана", useReturnTypeSchema = true)
    public ResponseEntity<TaskCategory> createTaskCategory(@Valid @RequestBody CreateNamedReferenceDto dto) {
        return new ResponseEntity<>(adminService.createTaskCategory(dto), HttpStatus.CREATED);
    }

    @PutMapping("/references/task-categories/{id}")
    @Operation(summary = "Изменить наименование категории задач")
    public TaskCategory updateTaskCategory(@PathVariable Integer id, @Valid @RequestBody CreateNamedReferenceDto dto) {
        return adminService.updateTaskCategory(id, dto);
    }

    @DeleteMapping("/references/task-categories/{id}")
    @Operation(summary = "Удалить категорию задач (защищено ON DELETE RESTRICT)")
    public ResponseEntity<Void> deleteTaskCategory(@PathVariable Integer id) {
        adminService.deleteTaskCategory(id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/references/units-of-measure")
    @Operation(summary = "Добавить единицу измерения")
    @ApiResponse(responseCode = "201", description = "Единица измерения создана", useReturnTypeSchema = true)
    public ResponseEntity<UnitOfMeasure> createUnitOfMeasure(@Valid @RequestBody CreateUnitRequestDto dto) {
        return new ResponseEntity<>(adminService.createUnitOfMeasure(dto), HttpStatus.CREATED);
    }

    @PutMapping("/references/units-of-measure/{id}")
    @Operation(summary = "Изменить наименование и сокращение единицы измерения")
    public UnitOfMeasure updateUnitOfMeasure(@PathVariable Integer id, @Valid @RequestBody CreateUnitRequestDto dto) {
        return adminService.updateUnitOfMeasure(id, dto);
    }

    @DeleteMapping("/references/units-of-measure/{id}")
    @Operation(summary = "Удалить единицу измерения (защищено ON DELETE RESTRICT)")
    public ResponseEntity<Void> deleteUnitOfMeasure(@PathVariable Integer id) {
        adminService.deleteUnitOfMeasure(id);
        return ResponseEntity.ok().build();
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> handleReferenceConflict() {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("message", "Запись с таким наименованием или сокращением уже существует"));
    }
}
