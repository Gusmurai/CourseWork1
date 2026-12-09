package ru.kafpin.eventplanner.dto.admin;

import ru.kafpin.eventplanner.entity.enums.Role;

public record AdminUserResponseDto(
        Long userId, String email, String firstName, String lastName, String phone, Role role, boolean active
) {
}
