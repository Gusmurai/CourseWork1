package ru.kafpin.eventplanner.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationInboxService {
    private static final int PAGE_SIZE = 30;
    private final JdbcTemplate jdbc;

    public Page getPage(long userId, Long before) {
        var rows = jdbc.query("""
                SELECT notification_id, subject, body, created_at
                FROM notification_inbox
                WHERE user_id = ? AND notification_id < ?
                ORDER BY notification_id DESC
                LIMIT ?
                """, (rs, row) -> new Entry(rs.getLong("notification_id"), rs.getString("subject"),
                rs.getString("body"), rs.getObject("created_at", OffsetDateTime.class)),
                userId, before == null ? Long.MAX_VALUE : before, PAGE_SIZE + 1);
        if (rows.size() <= PAGE_SIZE) {
            return new Page(rows, null);
        }
        return new Page(rows.subList(0, PAGE_SIZE), rows.get(PAGE_SIZE - 1).id());
    }

    public PendingCounts getPendingCounts(long userId) {
        return jdbc.queryForObject("""
                SELECT (SELECT count(*) FROM friendships f
                        JOIN users u ON u.user_id = f.sender_id
                        WHERE f.receiver_id = ? AND f.status = 'PENDING' AND u.role = 'ROLE_USER') AS friends,
                       (SELECT count(*) FROM event_members m
                        JOIN events e ON e.event_id = m.event_id
                        WHERE m.user_id = ? AND m.invitation_status = 'INVITED'
                          AND e.status NOT IN ('COMPLETED', 'CANCELLED')) AS invitations
                """, (rs, row) -> new PendingCounts(rs.getInt("friends"), rs.getInt("invitations")),
                userId, userId);
    }

    public record Entry(long id, String subject, String body, OffsetDateTime createdAt) {}
    public record Page(List<Entry> items, Long nextBefore) {}
    public record PendingCounts(int friendRequests, int eventInvitations) {}
}
