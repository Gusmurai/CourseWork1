package ru.kafpin.eventplanner.dto.finance;

import java.util.List;

public record DisciplineReportDto(String eventTitle, List<Guest> guests) {
    public record Guest(String fullName, long taken, long completedOnTime, long cancelled, Double reliabilityIndex) {}
}
