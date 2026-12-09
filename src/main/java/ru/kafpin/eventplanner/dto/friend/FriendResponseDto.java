package ru.kafpin.eventplanner.dto.friend;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class FriendResponseDto {
    private Long userId;
    private String email;
    private String fullName;
    private String phone;
    private String avatarUrl;
    private String status; // PENDING, ACCEPTED
    private boolean isIncomingRequest; // true, если заявку прислали вам
}