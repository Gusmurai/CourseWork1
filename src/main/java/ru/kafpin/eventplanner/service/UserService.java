package ru.kafpin.eventplanner.service;

import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CachePut;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import ru.kafpin.eventplanner.dto.profile.UpdateProfileRequestDto;
import ru.kafpin.eventplanner.dto.profile.UserProfileResponseDto;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.repository.TaskAssignmentRepository;
import ru.kafpin.eventplanner.repository.UserRepository;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final TaskAssignmentRepository assignmentRepository;
    private final JdbcTemplate jdbc;

    @Transactional
    @CachePut(value = "users", key = "#userId")
    public UserProfileResponseDto uploadAvatar(Long userId, MultipartFile upload) {
        if (upload.isEmpty() || upload.getSize() > 512 * 1024) {
            throw new AppException("Фото должно быть в формате JPEG и весить до 512 КБ", HttpStatus.BAD_REQUEST);
        }
        byte[] photo = normalizedPhoto(upload);
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException("Пользователь не найден", HttpStatus.NOT_FOUND));
        jdbc.update("""
                insert into user_avatars (user_id, photo) values (?, ?)
                on conflict (user_id) do update set photo = excluded.photo
                """, userId, photo);
        user.setAvatarUrl("/api/users/" + userId + "/avatar?v=" + UUID.randomUUID());
        return mapToDto(user);
    }

    public byte[] getAvatar(Long userId) {
        return jdbc.query("select photo from user_avatars where user_id = ?",
                        (row, index) -> row.getBytes("photo"), userId).stream().findFirst()
                .orElseThrow(() -> new AppException("Фото не найдено", HttpStatus.NOT_FOUND));
    }

    private byte[] normalizedPhoto(MultipartFile upload) {
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(upload.getBytes()));
             var output = new ByteArrayOutputStream()) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Unknown image format");
            var reader = readers.next();
            try {
                reader.setInput(input);
                if (!"JPEG".equalsIgnoreCase(reader.getFormatName()) || reader.getWidth(0) > 512 || reader.getHeight(0) > 512) {
                    throw new IOException("Unexpected image format or dimensions");
                }
                if (!ImageIO.write(reader.read(0), "jpeg", output)) throw new IOException("Image encoding failed");
                return output.toByteArray();
            } finally {
                reader.dispose();
            }
        } catch (IOException error) {
            throw new AppException("Не удалось прочитать фото JPEG", HttpStatus.BAD_REQUEST);
        }
    }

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
        if (user.getAvatarUrl() == null || !user.getAvatarUrl().startsWith("/api/users/" + userId + "/avatar?")) {
            user.setAvatarUrl(request.getAvatarUrl());
        }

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
