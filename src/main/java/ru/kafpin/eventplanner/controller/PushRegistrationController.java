package ru.kafpin.eventplanner.controller;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import ru.kafpin.eventplanner.config.security.SecurityUtils;

/** Привязывает токен Firebase устройства к пользователю из JWT. */
@RestController
@RequestMapping("/api/users/me/push-tokens")
@RequiredArgsConstructor
public class PushRegistrationController {
    private final JdbcTemplate jdbc;

    @PutMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void register(@Valid @RequestBody PushToken request) {
        jdbc.update("""
                INSERT INTO push_registrations(token, user_id) VALUES (?, ?)
                ON CONFLICT (token) DO UPDATE SET user_id = excluded.user_id
                """, request.token(), SecurityUtils.getCurrentUser().getUserId());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unregister(@Valid @RequestBody PushToken request) {
        jdbc.update("DELETE FROM push_registrations WHERE token = ? AND user_id = ?",
                request.token(), SecurityUtils.getCurrentUser().getUserId());
    }

    public record PushToken(@NotBlank @Size(max = 1024) String token) {}
}

