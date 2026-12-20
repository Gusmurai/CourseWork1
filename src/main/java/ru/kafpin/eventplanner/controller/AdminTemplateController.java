package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.kafpin.eventplanner.config.security.SecurityUtils;
import ru.kafpin.eventplanner.dto.template.TemplateDraftDto;
import ru.kafpin.eventplanner.dto.template.TemplateResponseDto;
import ru.kafpin.eventplanner.service.TemplateService;

import java.util.List;

@RestController
@RequestMapping("/api/admin/templates")
@RequiredArgsConstructor
@Tag(name = "Системные шаблоны (администратор)",
        description = "Просмотр, создание и редактирование системных шаблонов мероприятий")
public class AdminTemplateController {
    private final TemplateService templates;

    @GetMapping
    @Operation(summary = "Получить список системных шаблонов")
    public List<TemplateResponseDto> getSystemTemplates() {
        return templates.getSystemTemplates(SecurityUtils.getCurrentUser());
    }

    @PostMapping
    @Operation(summary = "Создать системный шаблон мероприятия")
    public TemplateResponseDto createSystemTemplate(@Valid @RequestBody TemplateDraftDto request) {
        return templates.createDraft(SecurityUtils.getCurrentUser(), request, true);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Обновить системный шаблон мероприятия")
    public TemplateResponseDto updateSystemTemplate(@PathVariable Long id, @Valid @RequestBody TemplateDraftDto request) {
        return templates.updateDraft(id, SecurityUtils.getCurrentUser(), request, true);
    }
}
