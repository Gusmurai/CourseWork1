package ru.kafpin.eventplanner.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import ru.kafpin.eventplanner.entity.Event;
import ru.kafpin.eventplanner.entity.EventMember;
import ru.kafpin.eventplanner.entity.Task;
import ru.kafpin.eventplanner.entity.TaskAssignment;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.entity.enums.EventMemberRole;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.repository.EventMemberRepository;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;

/** Матрица триггеров из таблицы 1 отчёта практической работы. */
@Service
@RequiredArgsConstructor
public class NotificationService {
    private final NotificationOutbox outbox;
    private final EventMemberRepository members;

    public void notifyNewTaskAdded(Task task) {
        for (EventMember member : members.findByIdEventId(task.getEvent().getEventId())) {
            if (member.getInvitationStatus() == InvitationStatus.ACCEPTED
                    && !Objects.equals(member.getUser().getUserId(), task.getAuthor().getUserId())) {
                send(member.getUser(), task.getEvent().getTitle(), "Новая задача: " + task.getTitle(), false);
            }
        }
    }

    public void notifyEventRescheduled(String eventTitle, LocalDateTime date, String location, User recipient) {
        String formatted = date.format(DateTimeFormatter.ofPattern("d MMMM uuuu, HH:mm", Locale.forLanguageTag("ru")));
        send(recipient, "Перенос мероприятия: " + eventTitle,
                "Дата и время: " + formatted + ". Место: " + location + ".", true);
    }

    public void notifyEventCancelled(Event event, User recipient) {
        send(recipient, "Отмена мероприятия: " + event.getTitle(), "Организатор отменил мероприятие.", true);
    }

    public void notifyTaskConfirmedOnSite(TaskAssignment assignment) {
        send(assignment.getUser(), assignment.getTask().getEvent().getTitle(),
                "Ваша задача «" + assignment.getTask().getTitle() + "» подтверждена на месте.", false);
    }

    public void notifyTaskCompleted(TaskAssignment assignment) {
        sendToStaff(assignment.getTask().getEvent(),
                assignment.getUser().getFirstName() + " выполнил(а) задачу «" + assignment.getTask().getTitle() + "».", false);
    }

    public void notifyAssignmentCancelled(TaskAssignment assignment) {
        sendToStaff(assignment.getTask().getEvent(),
                assignment.getUser().getFirstName() + " отменил(а) бронь задачи «" + assignment.getTask().getTitle() + "».", false);
    }

    public void notifyEventReminder24h(Event event, User recipient) {
        outbox.enqueue(recipient, "Завтра мероприятие: " + event.getTitle(), "Проверьте список задач.", true, timer(6, event));
    }

    public void notifyZeroGuestsWarning(Event event, long daysLeft) {
        outbox.enqueue(event.getCreator(), "Пока нет гостей: " + event.getTitle(),
                "До мероприятия осталось " + daysLeft + " дн. Никто ещё не подтвердил участие.", true, timer(7, event));
    }

    public void notifyAllTasksBooked(Event event) {
        sendToStaff(event, "Все задачи и ресурсы мероприятия полностью разобраны.", true);
    }

    public void notifyTaskProposed(Task task) {
        sendToStaff(task.getEvent(), "Задача «" + task.getTitle() + "» ожидает модерации.", false);
    }

    public void notifyTaskModerated(Task task, boolean approved) {
        send(task.getAuthor(), task.getEvent().getTitle(),
                "Ваша задача «" + task.getTitle() + "» " + (approved ? "одобрена." : "отклонена."), false);
    }

    public void notifyEventInvitation(Event event, User invitee) {
        send(invitee, "Приглашение: " + event.getTitle(), "Откройте приложение, чтобы ответить на приглашение.", true);
    }

    public void notifyInvitationResponse(Event event, User member, boolean accepted) {
        sendToStaff(event, member.getFirstName() + (accepted ? " принял(а)" : " отклонил(а)") + " приглашение.", false);
    }

    public void notifyFriendRequest(User sender, User receiver) {
        send(receiver, "Новая заявка в друзья",
                sender.getFirstName() + " " + sender.getLastName() + " отправил(а) вам заявку.", true);
    }

    public void notifyFriendRequestResponse(User sender, User receiver, boolean accepted) {
        send(sender, "Ответ на заявку в друзья",
                receiver.getFirstName() + (accepted ? " принял(а)" : " отклонил(а)") + " вашу заявку.", false);
    }

    private void sendToStaff(Event event, String body, boolean email) {
        for (EventMember member : members.findByIdEventId(event.getEventId())) {
            if (member.getInvitationStatus() == InvitationStatus.ACCEPTED && member.getRole() != EventMemberRole.GUEST) {
                send(member.getUser(), event.getTitle(), body, email);
            }
        }
    }

    private void send(User recipient, String subject, String body, boolean email) {
        outbox.enqueue(recipient, subject, body, email, null);
    }

    private NotificationOutbox.Timer timer(int trigger, Event event) {
        return new NotificationOutbox.Timer(trigger + ":" + event.getEventId() + ":" + event.getFinalDate(),
                event.getEventId(), event.getFinalDate());
    }
}

