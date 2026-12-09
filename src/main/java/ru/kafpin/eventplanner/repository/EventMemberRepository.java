package ru.kafpin.eventplanner.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import ru.kafpin.eventplanner.entity.EventMember;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.entity.key.EventMemberId;

import java.util.List;
import java.util.Optional;

@Repository
public interface EventMemberRepository extends JpaRepository<EventMember, EventMemberId> {
    @EntityGraph(attributePaths = "user")
    List<EventMember> findByIdEventId(Long eventId);

    @EntityGraph(attributePaths = {"event.creator", "event.type"})
    List<EventMember> findByIdUserIdAndInvitationStatus(Long userId, InvitationStatus status);
    Optional<EventMember> findByIdEventIdAndIdUserId(Long eventId, Long userId);
}
