package ru.kafpin.eventplanner.service;

import ru.kafpin.eventplanner.entity.TaskAssignment;

import java.time.LocalDateTime;
import java.util.List;

/** Статистика надежности по истории броней участника. */
record AssignmentDiscipline(long completed, long cancelled, long verified, long booked) {
    static AssignmentDiscipline from(List<TaskAssignment> assignments) {
        long completed = 0;
        long cancelled = 0;
        long verified = 0;
        long booked = 0;
        for (TaskAssignment assignment : assignments) {
            switch (assignment.getStatus()) {
                case BOOKED -> booked++;
                case COMPLETED -> completed++;
                case CONFIRMED_ON_SITE -> {
                    completed++;
                    verified++;
                }
                case CANCELLED -> cancelled++;
            }
        }
        return new AssignmentDiscipline(completed, cancelled, verified, booked);
    }

    static boolean isOnTime(TaskAssignment assignment, LocalDateTime completedAt) {
        if (completedAt == null) return false;
        var task = assignment.getTask();
        var deadline = task.getDeadline() != null ? task.getDeadline() : task.getEvent().getFinalDate();
        return deadline == null || !completedAt.isAfter(deadline);
    }

    /** Доля выполненных среди завершившихся броней в процентах. */
    double rating() {
        long resolved = completed + cancelled;
        return resolved == 0 ? 100.0 : Math.round(completed * 1000.0 / resolved) / 10.0;
    }
}

