package ru.kafpin.eventplanner.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import ru.kafpin.eventplanner.entity.Friendship;
import ru.kafpin.eventplanner.entity.enums.FriendshipStatus;
import ru.kafpin.eventplanner.entity.key.FriendshipId;

import java.util.List;
import java.util.Optional;

@Repository
public interface FriendshipRepository extends JpaRepository<Friendship, FriendshipId> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select friendship from Friendship friendship where friendship.id = :id")
    Optional<Friendship> findForUpdate(@Param("id") FriendshipId id);

    @Query("SELECT f FROM Friendship f WHERE (f.id.senderId = :userId OR f.id.receiverId = :userId) AND f.status = :status")
    List<Friendship> findAllUserFriendsByStatus(@Param("userId") Long userId, @Param("status") FriendshipStatus status);
}
