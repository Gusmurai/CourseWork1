package ru.kafpin.eventplanner.dto.event;

import ru.kafpin.eventplanner.entity.enums.EventMemberRole;

public record EventMemberResponseDto(
        Long userId, String fullName, String email, EventMemberRole role, boolean removable, String avatarUrl
) {}
