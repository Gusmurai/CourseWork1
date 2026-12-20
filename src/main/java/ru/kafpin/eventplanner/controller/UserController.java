package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import ru.kafpin.eventplanner.config.security.SecurityUtils;
import ru.kafpin.eventplanner.dto.friend.FriendResponseDto;
import ru.kafpin.eventplanner.dto.profile.UpdateProfileRequestDto;
import ru.kafpin.eventplanner.dto.profile.UserProfileResponseDto;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.entity.enums.FriendshipStatus;
import ru.kafpin.eventplanner.exception.ErrorResponseDto;
import ru.kafpin.eventplanner.service.FriendshipService;
import ru.kafpin.eventplanner.service.UserService;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
@Tag(name = "3. Профиль и Друзья", description = "Управление профилем и социальными контактами")
public class UserController {

    private final UserService userService;
    private final FriendshipService friendshipService;

    @PutMapping(path = "/me/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Загрузить аватар текущего пользователя",
            description = "Передайте файл в поле photo формы multipart/form-data. Допустим JPEG размером до 512 КБ "
                    + "и до 512 пикселей по ширине и высоте.")
    @ApiResponse(responseCode = "200", description = "Обновленный профиль с адресом аватара", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "400", description = "Фото отсутствует, не читается или не соответствует ограничениям",
            content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ErrorResponseDto.class)))
    public UserProfileResponseDto uploadAvatar(@RequestParam("photo") MultipartFile photo) {
        return userService.uploadAvatar(SecurityUtils.getCurrentUser().getUserId(), photo);
    }

    @GetMapping(path = "/{id}/avatar", produces = MediaType.IMAGE_JPEG_VALUE)
    @Operation(summary = "Получить аватар пользователя в формате JPEG")
    @ApiResponse(responseCode = "200", description = "Изображение аватара",
            content = @Content(mediaType = MediaType.IMAGE_JPEG_VALUE,
                    schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "404", description = "Аватар пользователя не найден", content = @Content)
    public ResponseEntity<byte[]> getAvatar(@PathVariable Long id) {
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG)
                .header("X-Content-Type-Options", "nosniff")
                .body(userService.getAvatar(id));
    }

    @GetMapping("/me")
    @Operation(summary = "Получить профиль текущего авторизованного пользователя")
    public ResponseEntity<UserProfileResponseDto> getMyProfile() {
        User currentUser = SecurityUtils.getCurrentUser();
        return ResponseEntity.ok(userService.getProfile(currentUser.getUserId()));
    }

    @PutMapping("/me")
    @Operation(summary = "Обновить свой профиль")
    public ResponseEntity<UserProfileResponseDto> updateMyProfile(@Valid @RequestBody UpdateProfileRequestDto request) {
        User currentUser = SecurityUtils.getCurrentUser();
        return ResponseEntity.ok(userService.updateProfile(currentUser.getUserId(), request));
    }

    // ИСПРАВЛЕННЫЙ REST-ПОДХОД (по аналогии с вашей лабой):
    @GetMapping
    @Operation(summary = "Найти активных пользователей по имени, фамилии или email",
            description = "Параметр query задает строку поиска. Если он пустой или не задан, возвращается пустой список. "
                    + "Текущий пользователь исключается из результатов.")
    public ResponseEntity<List<UserProfileResponseDto>> getUsers(
            @RequestParam(required = false) String query) {
        User currentUser = SecurityUtils.getCurrentUser();

        if (query != null && !query.trim().isEmpty()) {
            return ResponseEntity.ok(userService.searchUsers(query, currentUser.getUserId()));
        } else {
            // Если параметр не передан, можно вернуть пустой список или всех пользователей (кроме себя)
            return ResponseEntity.ok(userService.searchUsers("", currentUser.getUserId()));
        }
    }

    @PostMapping("/friends/{receiverId}")
    @Operation(summary = "Отправить заявку в друзья")
    @ApiResponse(responseCode = "201", description = "Запрос обработан, тело ответа пустое", content = @Content)
    public ResponseEntity<Void> sendFriendRequest(@PathVariable Long receiverId) {
        User currentUser = SecurityUtils.getCurrentUser();
        friendshipService.sendFriendRequest(currentUser.getUserId(), receiverId);
        return ResponseEntity.status(201).build();
    }

    @PutMapping("/friends/{senderId}/response")
    @Operation(summary = "Принять или отклонить заявку в друзья (accept=true/false)")
    public ResponseEntity<Void> respondToFriendRequest(@PathVariable Long senderId, @RequestParam boolean accept) {
        User currentUser = SecurityUtils.getCurrentUser();
        friendshipService.respondToFriendRequest(currentUser.getUserId(), senderId, accept);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/friends")
    @Operation(summary = "Получить список друзей (фильтр по status = ACCEPTED или PENDING)")
    public ResponseEntity<List<FriendResponseDto>> getFriends(@RequestParam FriendshipStatus status) {
        User currentUser = SecurityUtils.getCurrentUser();
        return ResponseEntity.ok(friendshipService.getFriendsList(currentUser.getUserId(), status));
    }

    @DeleteMapping("/friends/{friendId}")
    @Operation(summary = "Удалить пользователя из списка друзей")
    @ApiResponse(responseCode = "204", description = "Связь удалена или уже отсутствует", content = @Content)
    public ResponseEntity<Void> removeFriend(@PathVariable Long friendId) {
        friendshipService.removeFriend(SecurityUtils.getCurrentUser().getUserId(), friendId);
        return ResponseEntity.noContent().build();
    }
}
