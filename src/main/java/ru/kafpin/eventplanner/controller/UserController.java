package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.kafpin.eventplanner.config.security.SecurityUtils;
import ru.kafpin.eventplanner.dto.friend.FriendResponseDto;
import ru.kafpin.eventplanner.dto.profile.UpdateProfileRequestDto;
import ru.kafpin.eventplanner.dto.profile.UserProfileResponseDto;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.entity.enums.FriendshipStatus;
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
    @Operation(summary = "Поиск пользователей по query (или получение всех активных)")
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
}