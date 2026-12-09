package ru.kafpin.eventplanner.entity.enums;

public enum EventStatus {
    PLANNING,
    VOTING,
    CONFIRMED,
    COMPLETED,
    CANCELLED;

    public boolean isClosed() {
        return this == COMPLETED || this == CANCELLED;
    }
}
