-- Use Unicode case conversion even when the database locale is C.
CREATE UNIQUE INDEX uq_event_types_name_ci
    ON event_types (lower(name COLLATE pg_catalog."und-x-icu"));

CREATE UNIQUE INDEX uq_task_categories_name_ci
    ON task_categories (lower(name COLLATE pg_catalog."und-x-icu"));

CREATE UNIQUE INDEX uq_units_of_measure_short_name_ci
    ON units_of_measure (lower(short_name COLLATE pg_catalog."und-x-icu"));

CREATE UNIQUE INDEX uq_units_of_measure_full_name_ci
    ON units_of_measure (lower(full_name COLLATE pg_catalog."und-x-icu"));
