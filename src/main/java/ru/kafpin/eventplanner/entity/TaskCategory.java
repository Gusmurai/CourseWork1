package ru.kafpin.eventplanner.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "task_categories")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class TaskCategory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "category_id")
    private Integer categoryId;

    @Column(name = "name", nullable = false, unique = true, length = 50)
    private String name;
}
