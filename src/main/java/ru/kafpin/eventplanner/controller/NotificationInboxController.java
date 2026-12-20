package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import ru.kafpin.eventplanner.config.security.SecurityUtils;
import ru.kafpin.eventplanner.service.NotificationInboxService;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/notifications")
@Tag(name = "Центр уведомлений", description = "История уведомлений и счетчики входящих заявок и приглашений")
public class NotificationInboxController {
    private final NotificationInboxService inbox;

    @GetMapping
    @Operation(summary = "Получить страницу истории уведомлений текущего пользователя")
    public NotificationInboxService.Page getPage(@RequestParam(required = false) Long before) {
        return inbox.getPage(SecurityUtils.getCurrentUser().getUserId(), before);
    }

    @GetMapping("/pending-counts")
    @Operation(summary = "Получить число заявок в друзья и приглашений, ожидающих ответа")
    public NotificationInboxService.PendingCounts getPendingCounts() {
        return inbox.getPendingCounts(SecurityUtils.getCurrentUser().getUserId());
    }
}
