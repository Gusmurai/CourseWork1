package ru.kafpin.eventplanner.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import ru.kafpin.eventplanner.entity.User;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmail(String email);
    boolean existsByEmail(String email);

    @Query(value = "SELECT user_id FROM users WHERE user_id = :userId FOR NO KEY UPDATE", nativeQuery = true)
    Optional<Long> lockForTaskProposals(@Param("userId") Long userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from User u where u.userId in (:userIds) order by u.userId")
    List<User> findForFriendRequest(@Param("userIds") List<Long> userIds);

    @Query("SELECT u FROM User u WHERE (LOWER(u.firstName) LIKE LOWER(CONCAT('%', :q, '%')) " +
            "OR LOWER(u.lastName) LIKE LOWER(CONCAT('%', :q, '%')) " +
            "OR LOWER(u.email) LIKE LOWER(CONCAT('%', :q, '%'))) AND u.isActive = true " +
            "AND u.role = ru.kafpin.eventplanner.entity.enums.Role.ROLE_USER")
    List<User> searchActiveUsers(@Param("q") String query);
}
