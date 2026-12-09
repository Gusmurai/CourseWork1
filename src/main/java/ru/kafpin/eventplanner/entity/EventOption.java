package ru.kafpin.eventplanner.entity;

import jakarta.persistence.*;
import lombok.*;
import ru.kafpin.eventplanner.entity.enums.OptionType;

@Entity
@Table(name = "event_options")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EventOption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "option_id")
    private Long optionId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    @Enumerated(EnumType.STRING)
    @Column(name = "option_type", nullable = false, length = 20)
    private OptionType optionType;

    @Column(name = "option_value", nullable = false)
    private String optionValue;
}
