package ru.kafpin.eventplanner.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.kafpin.eventplanner.dto.vote.EventOptionResponseDto;
import ru.kafpin.eventplanner.dto.vote.FinalizeVotingRequestDto;
import ru.kafpin.eventplanner.entity.Event;
import ru.kafpin.eventplanner.entity.EventMember;
import ru.kafpin.eventplanner.entity.EventOption;
import ru.kafpin.eventplanner.entity.enums.EventMemberRole;
import ru.kafpin.eventplanner.entity.enums.EventStatus;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.entity.enums.OptionType;
import ru.kafpin.eventplanner.entity.key.EventMemberId;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.repository.EventMemberRepository;
import ru.kafpin.eventplanner.repository.EventOptionRepository;
import ru.kafpin.eventplanner.repository.EventRepository;
import ru.kafpin.eventplanner.repository.UserRepository;
import ru.kafpin.eventplanner.repository.VoteRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VotingServiceTest {
    private static final long EVENT_ID = 10L;
    private static final long USER_ID = 22L;
    private static final long DATE_ID = 1L;
    private static final long LOCATION_ID = 2L;

    @Mock private EventRepository eventRepository;
    @Mock private EventOptionRepository optionRepository;
    @Mock private VoteRepository voteRepository;
    @Mock private EventMemberRepository eventMemberRepository;
    @Mock private UserRepository userRepository;

    @InjectMocks
    private VotingService service;

    private Event event;

    @BeforeEach
    void createEvent() {
        event = Event.builder().eventId(EVENT_ID).status(EventStatus.PLANNING).build();
    }

    @Test
    void optionsShowAllOfTheUsersVotesAlongsideTheTotals() {
        stubMember(EventMemberRole.GUEST);
        EventOption date = option(event, DATE_ID, OptionType.DATE_TIME, "2026-12-20T15:00");
        EventOption location = option(event, LOCATION_ID, OptionType.LOCATION, "Парк");
        EventOption anotherLocation = option(event, 3L, OptionType.LOCATION, "Музей");
        when(optionRepository.findByEventEventId(EVENT_ID)).thenReturn(List.of(date, location, anotherLocation));
        when(voteRepository.findUserOptionIds(EVENT_ID, USER_ID)).thenReturn(List.of(LOCATION_ID, 3L));
        when(voteRepository.countByIdOptionId(DATE_ID)).thenReturn(2L);
        when(voteRepository.countByIdOptionId(LOCATION_ID)).thenReturn(4L);
        when(voteRepository.countByIdOptionId(3L)).thenReturn(1L);

        List<EventOptionResponseDto> options = service.getEventOptions(EVENT_ID, USER_ID);

        assertThat(options).extracting(EventOptionResponseDto::isVotedByMe).containsExactly(false, true, true);
        assertThat(options).extracting(EventOptionResponseDto::getVotesCount).containsExactly(2L, 4L, 1L);
    }

    @Test
    void organizerConfirmsTheExactDateAndLocation() {
        stubFinalize(option(event, DATE_ID, OptionType.DATE_TIME, "2026-12-20T15:00"));
        service.finalizeVoting(EVENT_ID, USER_ID, selection());

        assertThat(event.getFinalDate()).isEqualTo(LocalDateTime.of(2026, 12, 20, 15, 0));
        assertThat(event.getFinalLocation()).isEqualTo("Парк");
        assertThat(event.getStatus()).isEqualTo(EventStatus.CONFIRMED);
    }

    @Test
    void organizerCanFinalizeOnlyLocationWhenDateWasSetDirectly() {
        stubMember(EventMemberRole.ORGANIZER);
        when(eventRepository.findForUpdate(EVENT_ID)).thenReturn(Optional.of(event));
        when(optionRepository.findById(LOCATION_ID))
                .thenReturn(Optional.of(option(event, LOCATION_ID, OptionType.LOCATION, "Парк")));
        var existingDate = LocalDateTime.now().plusDays(1);
        event.setFinalDate(existingDate);
        var request = new FinalizeVotingRequestDto();
        request.setLocationOptionId(LOCATION_ID);

        service.finalizeVoting(EVENT_ID, USER_ID, request);

        assertThat(event.getFinalDate()).isEqualTo(existingDate);
        assertThat(event.getFinalLocation()).isEqualTo("Парк");
        assertThat(event.getStatus()).isEqualTo(EventStatus.CONFIRMED);
    }

    @Test
    void invalidDateLeavesTheEventUnconfirmed() {
        stubFinalize(option(event, DATE_ID, OptionType.DATE_TIME, "Некорректная дата"));

        assertThatThrownBy(() -> service.finalizeVoting(EVENT_ID, USER_ID, selection()))
                .isInstanceOf(AppException.class);
        assertThat(event.getFinalDate()).isNull();
        assertThat(event.getFinalLocation()).isNull();
        assertThat(event.getStatus()).isEqualTo(EventStatus.PLANNING);
    }

    @Test
    void organizerCannotSelectAnOptionFromAnotherEvent() {
        stubMember(EventMemberRole.ORGANIZER);
        when(eventRepository.findForUpdate(EVENT_ID)).thenReturn(Optional.of(event));
        Event otherEvent = Event.builder().eventId(11L).build();
        when(optionRepository.findById(DATE_ID))
                .thenReturn(Optional.of(option(otherEvent, DATE_ID, OptionType.DATE_TIME, "2026-12-20T15:00")));

        assertThatThrownBy(() -> service.finalizeVoting(EVENT_ID, USER_ID, selection()))
                .isInstanceOf(AppException.class);
        assertThat(event.getStatus()).isEqualTo(EventStatus.PLANNING);
    }

    private void stubMember(EventMemberRole role) {
        EventMember member = EventMember.builder().role(role).invitationStatus(InvitationStatus.ACCEPTED).build();
        when(eventMemberRepository.findById(new EventMemberId(EVENT_ID, USER_ID))).thenReturn(Optional.of(member));
    }

    private void stubFinalize(EventOption date) {
        stubMember(EventMemberRole.ORGANIZER);
        when(eventRepository.findForUpdate(EVENT_ID)).thenReturn(Optional.of(event));
        when(optionRepository.findById(DATE_ID)).thenReturn(Optional.of(date));
        when(optionRepository.findById(LOCATION_ID))
                .thenReturn(Optional.of(option(event, LOCATION_ID, OptionType.LOCATION, "Парк")));
    }

    private FinalizeVotingRequestDto selection() {
        var request = new FinalizeVotingRequestDto();
        request.setDateOptionId(DATE_ID);
        request.setLocationOptionId(LOCATION_ID);
        return request;
    }

    private EventOption option(Event owner, long id, OptionType type, String value) {
        return EventOption.builder().event(owner).optionId(id).optionType(type).optionValue(value).build();
    }
}
