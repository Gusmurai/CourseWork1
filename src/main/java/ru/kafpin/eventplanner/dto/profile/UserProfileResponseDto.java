package ru.kafpin.eventplanner.dto.profile;

import lombok.Builder;
import lombok.Data;
import ru.kafpin.eventplanner.entity.enums.Role;

import java.time.LocalDateTime;

@Data
@Builder
public class UserProfileResponseDto {
    private Long userId;
    private String email;
    private String firstName;
    private String lastName;
    private String phone;
    private Role role;
    private String avatarUrl;
    private LocalDateTime createdAt;
    private Double reliabilityRating;
}