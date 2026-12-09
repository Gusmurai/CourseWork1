package ru.kafpin.eventplanner.entity;

import jakarta.persistence.*;
import lombok.*;
import ru.kafpin.eventplanner.entity.enums.EventMemberRole;
import ru.kafpin.eventplanner.entity.enums.InvitationStatus;
import ru.kafpin.eventplanner.entity.key.EventMemberId;

import java.time.LocalDateTime;

@Entity
@Table(name = "event_members")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EventMember {

    @EmbeddedId
    private EventMemberId id;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("eventId")
    @JoinColumn(name = "event_id")
    private Event event;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("userId")
    @JoinColumn(name = "user_id")
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 20)
    private EventMemberRole role;

    @Enumerated(EnumType.STRING)
    @Column(name = "invitation_status", nullable = false, length = 20)
    private InvitationStatus invitationStatus;

    @Column(name = "invited_at", nullable = false, updatable = false)
    private LocalDateTime invitedAt;

    @PrePersist
    protected void onCreate() {
        if (this.invitedAt == null) {
            this.invitedAt = LocalDateTime.now();
        }
        if (this.role == null) {
            this.role = EventMemberRole.GUEST;
        }
        if (this.invitationStatus == null) {
            this.invitationStatus = InvitationStatus.INVITED;
        }
    }
}
