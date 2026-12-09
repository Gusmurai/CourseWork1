package ru.kafpin.eventplanner.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "units_of_measure")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UnitOfMeasure {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "unit_id")
    private Integer unitId;

    @Column(name = "short_name", nullable = false, unique = true, length = 10)
    private String shortName;

    @Column(name = "full_name", nullable = false, unique = true, length = 30)
    private String fullName;
}