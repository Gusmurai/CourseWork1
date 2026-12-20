package ru.kafpin.eventplanner.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.kafpin.eventplanner.dto.friend.FriendResponseDto;
import ru.kafpin.eventplanner.entity.Friendship;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.entity.enums.FriendshipStatus;
import ru.kafpin.eventplanner.entity.enums.Role;
import ru.kafpin.eventplanner.entity.key.FriendshipId;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.repository.FriendshipRepository;
import ru.kafpin.eventplanner.repository.UserRepository;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class FriendshipService {

    private final FriendshipRepository friendshipRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;
    @Transactional
    public void sendFriendRequest(Long senderId, Long receiverId) {
        if (senderId.equals(receiverId)) {
            throw new AppException("Нельзя отправить заявку в друзья самому себе", HttpStatus.BAD_REQUEST);
        }

        // Берём блокировки в одном порядке, чтобы встречные заявки проверялись последовательно.
        List<User> users = userRepository.findForFriendRequest(List.of(senderId, receiverId));
        User sender = users.stream().filter(user -> user.getUserId().equals(senderId)).findFirst()
                .orElseThrow(() -> new AppException("Отправитель не найден", HttpStatus.NOT_FOUND));
        User receiver = users.stream().filter(user -> user.getUserId().equals(receiverId)).findFirst()
                .orElseThrow(() -> new AppException("Получатель не найден", HttpStatus.NOT_FOUND));
        if (sender.getRole() == Role.ROLE_ADMIN || receiver.getRole() == Role.ROLE_ADMIN) {
            throw new AppException("Для администратора заявки в друзья недоступны", HttpStatus.FORBIDDEN);
        }

        FriendshipId id1 = new FriendshipId(senderId, receiverId);
        FriendshipId id2 = new FriendshipId(receiverId, senderId);

        if (friendshipRepository.existsById(id1) || friendshipRepository.existsById(id2)) {
            throw new AppException("Заявка уже существует или пользователи уже друзья", HttpStatus.CONFLICT);
        }

        Friendship friendship = Friendship.builder()
                .id(id1)
                .sender(sender)
                .receiver(receiver)
                .status(FriendshipStatus.PENDING)
                .build();

        friendshipRepository.save(friendship);

        notificationService.notifyFriendRequest(sender, receiver);
    }

    @Transactional
    public void respondToFriendRequest(Long currentUserId, Long senderId, boolean accept) {
        FriendshipId id = new FriendshipId(senderId, currentUserId);
        Friendship friendship = friendshipRepository.findForUpdate(id)
                .orElseThrow(() -> new AppException("Заявка в друзья не найдена", HttpStatus.NOT_FOUND));

        if (!friendship.getReceiver().getUserId().equals(currentUserId)
                || friendship.getSender().getRole() == Role.ROLE_ADMIN) {
            throw new AppException("У вас нет прав на ответ по этой заявке", HttpStatus.FORBIDDEN);
        }
        if (friendship.getStatus() != FriendshipStatus.PENDING) {
            throw new AppException("На эту заявку уже ответили", HttpStatus.CONFLICT);
        }

        if (accept) {
            friendship.setStatus(FriendshipStatus.ACCEPTED);
            friendshipRepository.save(friendship);
        } else {
            friendshipRepository.delete(friendship);
        }
        notificationService.notifyFriendRequestResponse(friendship.getSender(), friendship.getReceiver(), accept);
    }

    @Transactional(readOnly = true)
    public List<FriendResponseDto> getFriendsList(Long userId, FriendshipStatus status) {
        List<Friendship> friendships = friendshipRepository.findAllUserFriendsByStatus(userId, status);

        return friendships.stream()
                .filter(f -> f.getSender().getRole() != Role.ROLE_ADMIN && f.getReceiver().getRole() != Role.ROLE_ADMIN)
                .map(f -> {
            boolean isSender = f.getSender().getUserId().equals(userId);
            User friend = isSender ? f.getReceiver() : f.getSender();

            return FriendResponseDto.builder()
                    .userId(friend.getUserId())
                    .email(friend.getEmail())
                    .fullName(friend.getFirstName() + " " + friend.getLastName())
                    .phone(friend.getPhone())
                    .avatarUrl(friend.getAvatarUrl())
                    .status(f.getStatus().name())
                    .isIncomingRequest(!isSender && f.getStatus() == FriendshipStatus.PENDING)
                    .build();
        }).collect(Collectors.toList());
    }

    @Transactional
    public void removeFriend(Long userId, Long friendId) {
        if (userId.equals(friendId)) return;
        userRepository.findForFriendRequest(List.of(userId, friendId));
        var outgoing = new FriendshipId(userId, friendId);
        var incoming = new FriendshipId(friendId, userId);
        for (var id : List.of(outgoing, incoming)) {
            friendshipRepository.findForUpdate(id)
                    .filter(friendship -> friendship.getStatus() == FriendshipStatus.ACCEPTED)
                    .ifPresent(friendshipRepository::delete);
        }
    }
}
