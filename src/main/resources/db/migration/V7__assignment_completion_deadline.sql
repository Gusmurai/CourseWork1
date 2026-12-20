ALTER TABLE task_assignments ADD COLUMN completed_on_time BOOLEAN;

UPDATE task_assignments AS a
SET completed_on_time = COALESCE(t.deadline, e.final_date) IS NULL
    OR a.completed_at <= COALESCE(t.deadline, e.final_date)
FROM tasks AS t
JOIN events AS e ON e.event_id = t.event_id
WHERE a.task_id = t.task_id AND a.completed_at IS NOT NULL
    AND a.status IN ('COMPLETED', 'CONFIRMED_ON_SITE');
