package ru.kafpin.eventplanner.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import ru.kafpin.eventplanner.config.security.SecurityUtils;
import ru.kafpin.eventplanner.dto.vote.CreateOptionRequestDto;
import ru.kafpin.eventplanner.dto.vote.EventOptionResponseDto;
import ru.kafpin.eventplanner.dto.vote.FinalizeVotingRequestDto;
import ru.kafpin.eventplanner.entity.User;
import ru.kafpin.eventplanner.service.VotingService;

import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Tag(name = "6. Голосование", description = "Управление опросами за даты/локации и фиксация выбора")
public class VotingController {

    private final VotingService votingService;

    @PostMapping("/events/{eventId}/options")
    @Operation(summary = "Добавить вариант для голосования (дата или локация)")
    public ResponseEntity<EventOptionResponseDto> addOption(
            @PathVariable Long eventId,
            @Valid @RequestBody CreateOptionRequestDto request) {
        User currentUser = SecurityUtils.getCurrentUser();
        return new ResponseEntity<>(votingService.addOption(eventId, currentUser.getUserId(), request), HttpStatus.CREATED);
    }

    @GetMapping("/events/{eventId}/options")
    @Operation(summary = "Получить все варианты голосования и текущее число голосов")
    public ResponseEntity<List<EventOptionResponseDto>> getOptions(@PathVariable Long eventId) {
        User currentUser = SecurityUtils.getCurrentUser();
        return ResponseEntity.ok(votingService.getEventOptions(eventId, currentUser.getUserId()));
    }

    @PostMapping("/options/{optionId}/vote")
    @Operation(summary = "Проголосовать за вариант")
    public ResponseEntity<Void> vote(@PathVariable Long optionId) {
        User currentUser = SecurityUtils.getCurrentUser();
        votingService.vote(optionId, currentUser.getUserId());
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @DeleteMapping("/options/{optionId}/vote")
    @Operation(summary = "Отозвать свой голос за вариант")
    public ResponseEntity<Void> removeVote(@PathVariable Long optionId) {
        User currentUser = SecurityUtils.getCurrentUser();
        votingService.removeVote(optionId, currentUser.getUserId());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/events/{eventId}/finalize-voting")
    @Operation(summary = "Утвердить финальные дату и место организатором (переводит статус в CONFIRMED)")
    public ResponseEntity<Void> finalizeVoting(
            @PathVariable Long eventId,
            @Valid @RequestBody FinalizeVotingRequestDto request) {
        User currentUser = SecurityUtils.getCurrentUser();
        votingService.finalizeVoting(eventId, currentUser.getUserId(), request);
        return ResponseEntity.ok().build();
    }
}
