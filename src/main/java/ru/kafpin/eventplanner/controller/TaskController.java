package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.kafpin.eventplanner.config.security.SecurityUtils;
import ru.kafpin.eventplanner.dto.task.*;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.exception.ErrorResponseDto;
import ru.kafpin.eventplanner.service.TaskService;

import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Tag(name = "7. Задачи и Брони", description = "Управление чек-листом, модерацией и долевым бронированием")
public class TaskController {

    private static final String PARTICIPANT_ACCESS = "Требуется JWT учетной записи ROLE_USER и подтвержденное "
            + "участие в мероприятии (ACCEPTED). Подходит любая роль в мероприятии: организатор, помощник или гость.";
    private static final String PARTICIPANT_FORBIDDEN = "Нет действующего JWT, роли ROLE_USER "
            + "или подтвержденного участия в мероприятии";

    private final TaskService taskService;

    @PostMapping("/events/{eventId}/tasks")
    @Operation(summary = "Создать задачу (Орг/Помощник создает APPROVED, Гость предлагает PENDING)")
    @ApiResponse(responseCode = "201", description = "Задача создана или предложена на модерацию", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "409",
            description = "Достигнут лимит в 5 предложений на модерации в открытых мероприятиях либо мероприятие закрыто",
            content = @Content(schema = @Schema(implementation = ErrorResponseDto.class)))
    public ResponseEntity<TaskResponseDto> createTask(
            @PathVariable Long eventId,
            @Valid @RequestBody CreateTaskRequestDto request) {
        User currentUser = SecurityUtils.getCurrentUser();
        return new ResponseEntity<>(taskService.createTask(eventId, currentUser.getUserId(), request), HttpStatus.CREATED);
    }

    @GetMapping("/events/{eventId}/tasks")
    @Operation(summary = "Получить задачи мероприятия и остатки по ним",
            description = PARTICIPANT_ACCESS + " Поле remainingQuantity показывает свободный объем. "
                    + "В списке assignments поле mine отмечает собственные брони.")
    @ApiResponse(responseCode = "200", description = "Список доступных задач",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    array = @ArraySchema(schema = @Schema(implementation = TaskResponseDto.class)),
                    examples = @ExampleObject(name = "Свободно 4 литра", value = """
                            [
                              {
                                "taskId": 2,
                                "title": "Питьевая вода",
                                "unitShortName": "л",
                                "requiredQuantity": 10,
                                "bookedQuantity": 6,
                                "remainingQuantity": 4,
                                "status": "APPROVED",
                                "assignments": [
                                  {"assignmentId": 4, "participantName": "Николай Волков",
                                   "quantity": 6, "status": "BOOKED", "mine": false}
                                ]
                              }
                            ]
                            """)))
    @ApiResponse(responseCode = "403", description = PARTICIPANT_FORBIDDEN, content = @Content)
    public ResponseEntity<List<TaskResponseDto>> getEventTasks(@PathVariable Long eventId) {
        return ResponseEntity.ok(taskService.getEventTasks(eventId, SecurityUtils.getCurrentUser().getUserId()));
    }

    @PutMapping("/tasks/{taskId}")
    @Operation(summary = "Изменить параметры задачи чек-листа",
            description = "Доступно организатору и помощнику, а для предложения в статусе PENDING также его автору.")
    public TaskResponseDto updateTask(@PathVariable Long taskId, @Valid @RequestBody CreateTaskRequestDto request) {
        return taskService.updateTask(taskId, SecurityUtils.getCurrentUser().getUserId(), request);
    }

    @DeleteMapping("/tasks/{taskId}")
    @Operation(summary = "Убрать задачу из чек-листа",
            description = "Доступно организатору и помощнику, а для предложения в статусе PENDING также его автору. "
                    + "Задачи с выполнением или внесенными расходами удалить нельзя.")
    @ApiResponse(responseCode = "204", description = "Задача переведена в статус CANCELLED", content = @Content)
    public ResponseEntity<Void> deleteTask(@PathVariable Long taskId) {
        taskService.deleteTask(taskId, SecurityUtils.getCurrentUser().getUserId());
        return ResponseEntity.noContent().build();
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
    @Operation(summary = "Забронировать часть утвержденной задачи",
            description = PARTICIPANT_ACCESS + " Задача должна иметь статус APPROVED. "
                    + "Для штучных единиц укажите целое количество. Остаток можно проверить повторным запросом списка задач.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = BookTaskRequestDto.class),
                            examples = @ExampleObject(name = "Забронировать 2 литра", value = """
                                    {"allocatedQuantity": 2}
                                    """))))
    @ApiResponse(responseCode = "201", description = "Бронь создана, тело ответа пустое", content = @Content)
    @ApiResponse(responseCode = "400",
            description = "Недопустимый объем, превышен свободный остаток или задача не утверждена",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class),
                    examples = @ExampleObject(name = "Превышен свободный остаток", value = """
                            {
                              "timestamp": "2026-12-16T12:00:00",
                              "status": 400,
                              "error": "Bad Request",
                              "message": "Превышен доступный объем для бронирования. Доступно для брони: 2.00",
                              "path": "/api/tasks/2/book"
                            }
                            """)))
    @ApiResponse(responseCode = "403", description = PARTICIPANT_FORBIDDEN, content = @Content)
    @ApiResponse(responseCode = "404", description = "Задача или мероприятие не найдены",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class)))
    @ApiResponse(responseCode = "409", description = "Мероприятие закрыто для изменений",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class)))
    public ResponseEntity<Void> bookTask(
            @PathVariable Long taskId,
            @Valid @RequestBody BookTaskRequestDto request) {
        User currentUser = SecurityUtils.getCurrentUser();
        taskService.bookTask(taskId, currentUser.getUserId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @PostMapping("/tasks/{taskId}/assign")
    @Operation(summary = "Назначить участнику долю задачи (организатор / помощник)")
    @ApiResponse(responseCode = "201", description = "Доля задачи назначена, тело ответа пустое", content = @Content)
    public ResponseEntity<Void> assignTask(
            @PathVariable Long taskId,
            @Valid @RequestBody AssignTaskRequestDto request) {
        taskService.assignTask(taskId, SecurityUtils.getCurrentUser().getUserId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @DeleteMapping("/assignments/{assignmentId}")
    @Operation(summary = "Отменить свою бронь и освободить объем",
            description = PARTICIPANT_ACCESS + " Операция доступна владельцу брони. "
                    + "Повторная отмена той же брони в открытом мероприятии также возвращает 200.")
    @ApiResponse(responseCode = "200", description = "Бронь отменена, тело ответа пустое", content = @Content)
    @ApiResponse(responseCode = "403", description = PARTICIPANT_FORBIDDEN + " либо бронь принадлежит другому участнику",
            content = @Content)
    @ApiResponse(responseCode = "404", description = "Бронь или мероприятие не найдены",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class)))
    @ApiResponse(responseCode = "409", description = "Мероприятие закрыто или бронь уже выполнена",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class)))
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
    @Operation(summary = "Подтвердить на месте выполненную бронь или активную бронь другого участника (организатор / помощник)")
    public ResponseEntity<Void> verifyOnSite(@PathVariable Long assignmentId) {
        User currentUser = SecurityUtils.getCurrentUser();
        taskService.verifyOnSite(assignmentId, currentUser.getUserId());
        return ResponseEntity.ok().build();
    }


}

