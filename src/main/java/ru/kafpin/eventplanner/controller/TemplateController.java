package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.kafpin.eventplanner.config.security.SecurityUtils;
import ru.kafpin.eventplanner.dto.template.TemplateResponseDto;
import ru.kafpin.eventplanner.dto.template.TemplateVisibility;
import ru.kafpin.eventplanner.dto.template.CreateTemplateRequestDto;
import ru.kafpin.eventplanner.dto.template.TemplateDraftDto;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.service.TemplateService;

import java.util.List;

@RestController
@RequestMapping("/api/templates")
@RequiredArgsConstructor
@Tag(name = "4. Шаблоны", description = "Доступ к системным, публичным и собственным шаблонам мероприятий")
public class TemplateController {

    private final TemplateService templateService;

    @PostMapping
    @Operation(summary = "Создать шаблон из мероприятия",
            description = "Организатор сохраняет мероприятие как шаблон. В шаблон копируются утвержденные задачи.")
    public TemplateResponseDto create(@Valid @RequestBody CreateTemplateRequestDto request) {
        return templateService.createFromEvent(SecurityUtils.getCurrentUser(), request);
    }

    @PostMapping("/drafts")
    @Operation(summary = "Создать шаблон вручную",
            description = "Передайте параметры шаблона, видимость и перечень задач.")
    public TemplateResponseDto createDraft(@Valid @RequestBody TemplateDraftDto request) {
        return templateService.createDraft(SecurityUtils.getCurrentUser(), request, false);
    }

    @PutMapping("/{id}/draft")
    @Operation(summary = "Обновить собственный шаблон",
            description = "Заменяет название, описание, тип мероприятия и перечень задач шаблона.")
    public TemplateResponseDto updateDraft(@PathVariable Long id, @Valid @RequestBody TemplateDraftDto request) {
        return templateService.updateDraft(id, SecurityUtils.getCurrentUser(), request, false);
    }

    @PutMapping("/{id}/saved")
    @Operation(summary = "Добавить доступный шаблон в сохраненные")
    @ApiResponse(responseCode = "204", description = "Запрос выполнен, тело ответа пустое", content = @Content)
    public ResponseEntity<Void> save(@PathVariable Long id) {
        templateService.setSaved(id, SecurityUtils.getCurrentUser().getUserId(), true);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}/saved")
    @Operation(summary = "Убрать шаблон из сохраненных")
    @ApiResponse(responseCode = "204", description = "Запрос выполнен, тело ответа пустое", content = @Content)
    public ResponseEntity<Void> unsave(@PathVariable Long id) {
        templateService.setSaved(id, SecurityUtils.getCurrentUser().getUserId(), false);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/visibility")
    @Operation(summary = "Изменить видимость собственного шаблона",
            description = "При выборе PRIVATE шаблон становится доступен только владельцу и убирается из сохраненных списков.")
    public TemplateResponseDto changeVisibility(@PathVariable Long id, @RequestParam TemplateVisibility visibility) {
        return templateService.updateVisibility(id, visibility, SecurityUtils.getCurrentUser());
    }

    @GetMapping
    @Operation(summary = "Получить доступные шаблоны мероприятий",
            description = "По умолчанию возвращает системные, публичные и собственные шаблоны. "
                    + "При usableOnly=true возвращает только собственные и сохраненные из доступных.")
    public ResponseEntity<List<TemplateResponseDto>> getTemplates(@RequestParam(defaultValue = "false") boolean usableOnly) {
        User currentUser = SecurityUtils.getCurrentUser();
        return ResponseEntity.ok(templateService.getAvailableTemplates(currentUser.getUserId(), usableOnly));
    }
}
