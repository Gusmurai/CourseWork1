package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.kafpin.eventplanner.config.security.SecurityUtils;
import ru.kafpin.eventplanner.dto.template.TemplateResponseDto;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.service.TemplateService;

import java.util.List;

@RestController
@RequestMapping("/api/templates")
@RequiredArgsConstructor
@Tag(name = "4. Шаблоны", description = "Доступ к системным и личным шаблонам мероприятий")
public class TemplateController {

    private final TemplateService templateService;

    @GetMapping
    @Operation(summary = "Получить доступные шаблоны (системные + свои)")
    public ResponseEntity<List<TemplateResponseDto>> getTemplates() {
        User currentUser = SecurityUtils.getCurrentUser();
        return ResponseEntity.ok(templateService.getAvailableTemplates(currentUser.getUserId()));
    }
}