package ru.kafpin.eventplanner.dto.vote;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDateTime;

public record VotingDeadlineDto(@NotNull @Future LocalDateTime closesAt) {}
