package ru.kafpin.eventplanner.entity.key;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.*;

import java.io.Serializable;

@Embeddable
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class VoteId implements Serializable {

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "option_id")
    private Long optionId;
}
