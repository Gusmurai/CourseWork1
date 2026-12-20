CREATE TABLE saved_event_templates (
    user_id BIGINT NOT NULL REFERENCES users(user_id) ON DELETE CASCADE,
    template_id BIGINT NOT NULL REFERENCES event_templates(template_id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, template_id)
);

CREATE INDEX saved_event_templates_template_idx ON saved_event_templates(template_id);

