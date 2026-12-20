package ru.kafpin.eventplanner.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ru.kafpin.eventplanner.entity.User;

import java.time.LocalDateTime;

@Slf4j
@Service
@RequiredArgsConstructor
class NotificationOutbox {
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transactions;
    private final EmailService email;
    private final FirebasePushService push;

    record Timer(String key, Long eventId, LocalDateTime date) {}

    /** Сохраняет задание на доставку в той же транзакции, что и бизнес-операцию. */
    void enqueue(User user, String subject, String body, boolean sendEmail, Timer timer) {
        String key = timer == null ? null : timer.key();
        Long eventId = timer == null ? null : timer.eventId();
        LocalDateTime date = timer == null ? null : timer.date();
        jdbc.update("""
                INSERT INTO notification_inbox(user_id, subject, body, timer_key)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id, timer_key) DO NOTHING
                """, user.getUserId(), subject, body, key);
        jdbc.update("""
                INSERT INTO notification_deliveries(channel, user_id, destination, subject, body,
                                                    timer_key, timer_event_id, timer_event_date)
                SELECT 'PUSH', user_id, token, ?, ?, ?, ?, ? FROM push_registrations WHERE user_id = ?
                ON CONFLICT (timer_key, channel, destination) DO NOTHING
                """, subject, body, key, eventId, date, user.getUserId());
        if (sendEmail) {
            jdbc.update("""
                    INSERT INTO notification_deliveries(channel, user_id, destination, subject, body,
                                                        timer_key, timer_event_id, timer_event_date)
                    VALUES ('EMAIL', ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (timer_key, channel, destination) DO NOTHING
                    """, user.getUserId(), user.getEmail(), subject, body, key, eventId, date);
        }
    }

    /** Забирает записи по одной. Блокировка строки исключает одновременную отправку двумя экземплярами. */
    @Scheduled(fixedDelayString = "${application.notifications.delivery-delay-ms:2000}")
    public void deliverPending() {
        if (!email.isEnabled() && !push.isEnabled()) {
            return;
        }
        for (int i = 0; i < 30; i++) {
            if (!Boolean.TRUE.equals(transactions.execute(status -> deliverNext()))) {
                break;
            }
        }
    }

    private boolean deliverNext() {
        var pending = jdbc.query("""
                SELECT delivery_id, channel, user_id, destination, subject, body, attempts,
                       timer_event_id, timer_event_date, timer_key
                FROM notification_deliveries
                WHERE delivered_at IS NULL AND failed_at IS NULL AND next_attempt_at <= now()
                  AND ((channel = 'EMAIL' AND ?) OR (channel = 'PUSH' AND ?))
                ORDER BY next_attempt_at, delivery_id
                LIMIT 1 FOR UPDATE SKIP LOCKED
                """, (rs, row) -> new Delivery(rs.getLong("delivery_id"), rs.getString("channel"),
                rs.getLong("user_id"), rs.getString("destination"), rs.getString("subject"), rs.getString("body"),
                rs.getInt("attempts"), rs.getObject("timer_event_id", Long.class),
                rs.getObject("timer_event_date", LocalDateTime.class), rs.getString("timer_key")),
                email.isEnabled(), push.isEnabled());
        if (pending.isEmpty()) {
            return false;
        }
        Delivery delivery = pending.get(0);
        if (!timerStillRelevant(delivery)) {
            stop(delivery.id());
            return true;
        }

        try {
            if ("EMAIL".equals(delivery.channel())) {
                email.sendEmail(delivery.destination(), delivery.subject(), delivery.body());
            } else {
                if (!pushRegistrationExists(delivery)) {
                    stop(delivery.id());
                    return true;
                }
                if (!push.send(delivery.destination(), delivery.subject(), delivery.body())) {
                    jdbc.update("DELETE FROM push_registrations WHERE token = ? AND user_id = ?",
                            delivery.destination(), delivery.userId());
                    stop(delivery.id());
                    return true;
                }
            }
        } catch (Exception error) {
            int attempt = delivery.attempts() + 1;
            log.warn("Доставка {} по каналу {}: попытка {}, ошибка {}",
                    delivery.id(), delivery.channel(), attempt, error.getClass().getSimpleName());
            jdbc.update("""
                    UPDATE notification_deliveries SET attempts = ?,
                        next_attempt_at = now() + (? * interval '1 minute'),
                        failed_at = CASE WHEN ? >= 6 THEN now() END
                    WHERE delivery_id = ?
                    """, attempt, 1 << (attempt - 1), attempt, delivery.id());
            if (error instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            return true;
        }
        jdbc.update("""
                UPDATE notification_deliveries
                SET delivered_at = now(), attempts = attempts + 1 WHERE delivery_id = ?
                """, delivery.id());
        return true;
    }

    private boolean timerStillRelevant(Delivery delivery) {
        if (delivery.eventId() == null) {
            return true;
        }
        boolean zeroGuests = delivery.timerKey().startsWith("7:");
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM events e
                   JOIN event_members m ON m.event_id = e.event_id AND m.user_id = ?
                   WHERE e.event_id = ? AND e.status = 'CONFIRMED' AND e.final_date = ?
                     AND e.final_date > localtimestamp AND m.invitation_status = 'ACCEPTED'
                     AND (NOT ? OR NOT EXISTS (
                         SELECT 1 FROM event_members g WHERE g.event_id = e.event_id
                           AND g.invitation_status = 'ACCEPTED' AND g.role <> 'ORGANIZER')))
                """, Boolean.class, delivery.userId(), delivery.eventId(), delivery.eventDate(), zeroGuests));
    }

    private boolean pushRegistrationExists(Delivery d) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM push_registrations WHERE token = ? AND user_id = ?)
                """, Boolean.class, d.destination(), d.userId()));
    }

    private void stop(long id) {
        jdbc.update("UPDATE notification_deliveries SET failed_at = now() WHERE delivery_id = ?", id);
    }

    private record Delivery(long id, String channel, long userId, String destination, String subject,
                            String body, int attempts, Long eventId, LocalDateTime eventDate, String timerKey) {}
}

