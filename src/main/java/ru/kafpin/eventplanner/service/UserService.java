package ru.kafpin.eventplanner.service;

import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.kafpin.eventplanner.dto.profile.UpdateProfileRequestDto;
import ru.kafpin.eventplanner.dto.profile.UserProfileResponseDto;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.repository.TaskAssignmentRepository;
import ru.kafpin.eventplanner.repository.UserRepository;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final TaskAssignmentRepository assignmentRepository;

    // 1. @Cacheable: Результат сохраняется в кэш "users" с ключом = ID пользователя.
    // При повторном запросе метод даже не выполняется, данные берутся из памяти!
    @Cacheable(value = "users", key = "#userId")
    public UserProfileResponseDto getProfile(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException("Пользователь не найден", HttpStatus.NOT_FOUND));
        return mapToDto(user);
    }

    // 2. @CachePut: Метод выполняется, обновляет БД и АВТОМАТИЧЕСКИ кладет свежий DTO
    // в кэш "users" по тому же ключу #userId, заменяя устаревший!
    @CachePut(value = "users", key = "#userId")
    @Transactional
    public UserProfileResponseDto updateProfile(Long userId, UpdateProfileRequestDto request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException("Пользователь не найден", HttpStatus.NOT_FOUND));

        user.setFirstName(request.getFirstName().trim());
        user.setLastName(request.getLastName().trim());
        user.setPhone(request.getPhone());
        user.setAvatarUrl(request.getAvatarUrl());

        userRepository.save(user);
        return mapToDto(user);
    }

    public List<UserProfileResponseDto> searchUsers(String query, Long currentUserId) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        return userRepository.searchActiveUsers(query).stream()
                .filter(u -> !u.getUserId().equals(currentUserId))
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    private UserProfileResponseDto mapToDto(User user) {
        var discipline = AssignmentDiscipline.from(assignmentRepository.findByUserUserId(user.getUserId()));

        return UserProfileResponseDto.builder()
                .userId(user.getUserId())
                .email(user.getEmail())
                .firstName(user.getFirstName())
                .lastName(user.getLastName())
                .phone(user.getPhone())
                .role(user.getRole())
                .avatarUrl(user.getAvatarUrl())
                .reliabilityRating(discipline.rating())
                .createdAt(user.getCreatedAt())
                .build();
    }
}