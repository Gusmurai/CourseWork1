package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import ru.kafpin.eventplanner.dto.auth.AuthResponseDto;
import ru.kafpin.eventplanner.dto.auth.LoginRequestDto;
import ru.kafpin.eventplanner.dto.auth.RegisterRequestDto;
import ru.kafpin.eventplanner.exception.ErrorResponseDto;
import ru.kafpin.eventplanner.service.AuthService;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "1. Аутентификация", description = "Регистрация новых участников и вход по JWT")
public class AuthController {

    private final AuthService authService;

    @PostMapping("/register")
    @Operation(summary = "Регистрация нового пользователя")
    @SecurityRequirements
    @ApiResponse(responseCode = "201", description = "Учетная запись создана, JWT выдан", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Некорректные данные регистрации",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class)))
    @ApiResponse(responseCode = "409", description = "Пользователь с таким email уже существует",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class)))
    public ResponseEntity<AuthResponseDto> register(@Valid @RequestBody RegisterRequestDto request) {
        return new ResponseEntity<>(authService.register(request), HttpStatus.CREATED);
    }

    @PostMapping("/login")
    @Operation(summary = "Войти и получить JWT",
            description = "Публичная операция. Доступна активным учетным записям ROLE_USER и ROLE_ADMIN. "
                    + "Передавайте полученный токен в заголовке Authorization: Bearer <token>.",
            requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(required = true,
                    content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                            schema = @Schema(implementation = LoginRequestDto.class),
                            examples = @ExampleObject(name = "Вход по email и паролю", value = """
                                    {
                                      "email": "user@example.com",
                                      "password": "your-password"
                                    }
                                    """))))
    @SecurityRequirements
    @ApiResponse(responseCode = "200", description = "Вход выполнен, JWT выдан",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = AuthResponseDto.class),
                    examples = @ExampleObject(value = """
                            {
                              "token": "<JWT>",
                              "userId": 123,
                              "email": "user@example.com",
                              "fullName": "Имя Фамилия",
                              "role": "ROLE_USER"
                            }
                            """)))
    @ApiResponse(responseCode = "400", description = "Некорректный формат email или отсутствует обязательное поле",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class)))
    @ApiResponse(responseCode = "401", description = "Неверный email или пароль",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class),
                    examples = @ExampleObject(value = """
                            {
                              "timestamp": "2026-12-16T12:00:00",
                              "status": 401,
                              "error": "Unauthorized",
                              "message": "Неверный email или пароль",
                              "path": "/api/auth/login"
                            }
                            """)))
    @ApiResponse(responseCode = "403", description = "Учетная запись заблокирована", content = @Content)
    @ApiResponse(responseCode = "404", description = "Учетная запись удалена после проверки учетных данных",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class)))
    public ResponseEntity<AuthResponseDto> login(@Valid @RequestBody LoginRequestDto request) {
        return ResponseEntity.ok(authService.login(request));
    }
}
