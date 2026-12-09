package ru.kafpin.eventplanner.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.stereotype.Service;
import ru.kafpin.eventplanner.entity.Event;
import ru.kafpin.eventplanner.entity.EventMember;
import ru.kafpin.eventplanner.entity.enums.EventMemberRole;
import ru.kafpin.eventplanner.entity.enums.EventStatus;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.repository.EventMemberRepository;
import ru.kafpin.eventplanner.repository.EventRepository;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationSchedulerService {

    private final EventRepository eventRepository;
    private final EventMemberRepository eventMemberRepository;
    private final NotificationService notificationService; // Централизованный сервис оповещений

    @Value("${application.notifications.zero-guests-days:3}")
    private int zeroGuestsDays;

    /** Обрабатывает календарные окна напоминаний и переводит прошедшие события в архив. */
    @Scheduled(cron = "${application.notifications.reminder-cron:0 * * * * *}")
    @Transactional
    public void checkEventRemindersAndDeadlines() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime tomorrowStart = now.plusDays(1).toLocalDate().atStartOfDay();
        LocalDateTime tomorrowEnd = tomorrowStart.plusDays(1).minusNanos(1000);

        // ТРИГГЕР №6: Напоминание за 1 день до события (Push + Email)
        List<Event> upcomingEvents = eventRepository.findByStatusAndFinalDateBetween(
                EventStatus.CONFIRMED, tomorrowStart, tomorrowEnd
        );

        for (Event event : upcomingEvents) {
            List<EventMember> acceptedMembers = eventMemberRepository.findByIdEventId(event.getEventId()).stream()
                    .filter(m -> m.getInvitationStatus() == InvitationStatus.ACCEPTED)
                    .toList();

            for (EventMember member : acceptedMembers) {
                notificationService.notifyEventReminder24h(event, member.getUser());
            }
        }

        // ТРИГГЕР №7: До события осталось 3 дня при 0 подтвержденных участников (кроме организатора)
        LocalDateTime threeDaysStart = now.plusDays(zeroGuestsDays).toLocalDate().atStartOfDay();
        LocalDateTime threeDaysEnd = threeDaysStart.plusDays(1).minusNanos(1000);

        List<Event> eventsInThreeDays = eventRepository.findByStatusAndFinalDateBetween(
                EventStatus.CONFIRMED, threeDaysStart, threeDaysEnd
        );

        for (Event event : eventsInThreeDays) {
            long acceptedGuestsCount = eventMemberRepository.findByIdEventId(event.getEventId()).stream()
                    .filter(m -> m.getRole() != EventMemberRole.ORGANIZER && m.getInvitationStatus() == InvitationStatus.ACCEPTED)
                    .count();

            if (acceptedGuestsCount == 0) {
                notificationService.notifyZeroGuestsWarning(event, zeroGuestsDays);
            }
        }

        // Авто-завершение прошедших мероприятий
        int completed = eventRepository.transitionPastEvents(EventStatus.CONFIRMED, EventStatus.COMPLETED, now);
        if (completed > 0) {
            log.info("Автоматически завершено мероприятий: {}", completed);
        }
    }
}
