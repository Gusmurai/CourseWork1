package ru.kafpin.eventplanner.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ru.kafpin.eventplanner.dto.vote.CreateOptionRequestDto;
import ru.kafpin.eventplanner.dto.vote.EventOptionResponseDto;
import ru.kafpin.eventplanner.dto.vote.FinalizeVotingRequestDto;
import ru.kafpin.eventplanner.entity.*;
import ru.kafpin.eventplanner.entity.enums.EventMemberRole;
import ru.kafpin.eventplanner.entity.enums.EventStatus;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.entity.enums.OptionType;
import ru.kafpin.eventplanner.entity.key.EventMemberId;
import ru.kafpin.eventplanner.entity.key.VoteId;
import ru.kafpin.eventplanner.exception.AppException;
import ru.kafpin.eventplanner.repository.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;

@Service
@RequiredArgsConstructor
public class VotingService {
    private final EventRepository eventRepository;
    private final EventOptionRepository optionRepository;
    private final VoteRepository voteRepository;
    private final EventMemberRepository eventMemberRepository;
    private final UserRepository userRepository;

    @Transactional
    public EventOptionResponseDto addOption(Long eventId, Long userId, CreateOptionRequestDto request) {
        if (requireParticipant(eventId, userId).getRole() == EventMemberRole.GUEST) {
            throw new AppException("Добавлять варианты могут организатор и помощник", HttpStatus.FORBIDDEN);
        }
        Event event = lockOpenVoting(eventId);

        String value = request.getOptionValue().trim();
        if (request.getOptionType() == OptionType.DATE_TIME) {
            parseDate(value);
        }
        boolean exists = optionRepository.findByEventEventId(eventId).stream()
                .anyMatch(option -> option.getOptionType() == request.getOptionType()
                        && option.getOptionValue().equalsIgnoreCase(value));
        if (exists) {
            throw new AppException("Такой вариант уже существует в данном опросе", HttpStatus.CONFLICT);
        }

        EventOption option = optionRepository.save(EventOption.builder()
                .event(event)
                .optionType(request.getOptionType())
                .optionValue(value)
                .build());
        event.setStatus(EventStatus.VOTING);
        return toResponse(option, 0, false);
    }

    @Transactional(readOnly = true)
    public List<EventOptionResponseDto> getEventOptions(Long eventId, Long userId) {
        requireParticipant(eventId, userId);
        var votedOptions = new HashSet<>(voteRepository.findUserOptionIds(eventId, userId));
        return optionRepository.findByEventEventId(eventId).stream()
                .map(option -> toResponse(option, voteRepository.countByIdOptionId(option.getOptionId()),
                        votedOptions.contains(option.getOptionId())))
                .toList();
    }

    @Transactional
    public void vote(Long optionId, Long userId) {
        EventOption option = findOption(optionId);
        Long eventId = option.getEvent().getEventId();
        requireParticipant(eventId, userId);
        lockOpenVoting(eventId);

        VoteId voteId = new VoteId(userId, optionId);
        if (voteRepository.existsById(voteId)) {
            throw new AppException("Вы уже проголосовали за этот вариант", HttpStatus.CONFLICT);
        }

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException("Пользователь не найден", HttpStatus.NOT_FOUND));
        voteRepository.save(Vote.builder().id(voteId).user(user).option(option).build());
    }

    @Transactional
    public void removeVote(Long optionId, Long userId) {
        Long eventId = findOption(optionId).getEvent().getEventId();
        requireParticipant(eventId, userId);
        lockOpenVoting(eventId);

        VoteId voteId = new VoteId(userId, optionId);
        if (!voteRepository.existsById(voteId)) {
            throw new AppException("Ваш голос за данный вариант не найден", HttpStatus.NOT_FOUND);
        }
        voteRepository.deleteById(voteId);
    }

    @Transactional
    public void finalizeVoting(Long eventId, Long userId, FinalizeVotingRequestDto request) {
        if (requireParticipant(eventId, userId).getRole() != EventMemberRole.ORGANIZER) {
            throw new AppException("Только организатор может утверждать дату и место", HttpStatus.FORBIDDEN);
        }
        Event event = lockOpenVoting(eventId);

        EventOption date = requireOption(eventId, request.getDateOptionId(), OptionType.DATE_TIME);
        EventOption location = requireOption(eventId, request.getLocationOptionId(), OptionType.LOCATION);
        LocalDateTime selectedDate = parseDate(date.getOptionValue());
        if (!selectedDate.isAfter(LocalDateTime.now())) {
            throw new AppException("Дата мероприятия должна быть в будущем", HttpStatus.BAD_REQUEST);
        }
        event.setFinalDate(selectedDate);
        event.setFinalLocation(location.getOptionValue());
        event.setStatus(EventStatus.CONFIRMED);
    }

    private Event lockOpenVoting(Long eventId) {
        Event event = eventRepository.findForUpdate(eventId)
                .orElseThrow(() -> new AppException("Мероприятие не найдено", HttpStatus.NOT_FOUND));
        if (event.getStatus() != EventStatus.PLANNING && event.getStatus() != EventStatus.VOTING) {
            throw new AppException("Голосование по мероприятию закрыто", HttpStatus.CONFLICT);
        }
        return event;
    }

    private EventMember requireParticipant(Long eventId, Long userId) {
        return eventMemberRepository.findById(new EventMemberId(eventId, userId))
                .filter(member -> member.getInvitationStatus() == InvitationStatus.ACCEPTED)
                .orElseThrow(() -> new AppException("Вы не участник мероприятия", HttpStatus.FORBIDDEN));
    }

    private EventOption findOption(Long optionId) {
        return optionRepository.findById(optionId)
                .orElseThrow(() -> new AppException("Вариант голосования не найден", HttpStatus.NOT_FOUND));
    }

    private EventOption requireOption(Long eventId, Long optionId, OptionType type) {
        EventOption option = findOption(optionId);
        if (!eventId.equals(option.getEvent().getEventId()) || option.getOptionType() != type) {
            throw new AppException("Выберите дату и место из вариантов этого мероприятия", HttpStatus.BAD_REQUEST);
        }
        return option;
    }

    private LocalDateTime parseDate(String value) {
        try {
            return value.length() == 10 ? LocalDate.parse(value).atStartOfDay()
                    : LocalDateTime.parse(value, DateTimeFormatter.ISO_DATE_TIME);
        } catch (DateTimeParseException error) {
            throw new AppException("Укажите дату в формате ISO, например 2026-12-20T15:00", HttpStatus.BAD_REQUEST);
        }
    }

    private EventOptionResponseDto toResponse(EventOption option, long votes, boolean votedByMe) {
        return EventOptionResponseDto.builder()
                .optionId(option.getOptionId())
                .optionType(option.getOptionType())
                .optionValue(option.getOptionValue())
                .votesCount(votes)
                .votedByMe(votedByMe)
                .build();
    }
}
