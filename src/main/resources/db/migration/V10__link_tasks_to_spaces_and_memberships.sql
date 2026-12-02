ALTER TABLE task_statuses
    ADD CONSTRAINT fk_task_status_space
    FOREIGN KEY (space_id) REFERENCES spaces(id) ON DELETE CASCADE;

ALTER TABLE tasks
    ADD CONSTRAINT fk_task_space
    FOREIGN KEY (space_id) REFERENCES spaces(id) ON DELETE CASCADE,
    ADD CONSTRAINT fk_task_assignee_membership
    FOREIGN KEY (space_id, assignee_user_id)
    REFERENCES space_memberships(space_id, user_id);
