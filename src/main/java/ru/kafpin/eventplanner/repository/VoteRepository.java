package ru.kafpin.eventplanner.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;
import ru.kafpin.eventplanner.entity.Vote;
import ru.kafpin.eventplanner.entity.key.VoteId;

import java.util.List;

@Repository
public interface VoteRepository extends JpaRepository<Vote, VoteId> {
    long countByIdOptionId(Long optionId);
    List<Vote> findByIdOptionId(Long optionId);

    @Query("""
            select vote.id.optionId from Vote vote
            where vote.id.userId = :userId and vote.option.event.eventId = :eventId
            """)
    List<Long> findUserOptionIds(Long eventId, Long userId);
}
