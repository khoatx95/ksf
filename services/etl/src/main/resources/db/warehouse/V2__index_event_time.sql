-- Events are deleted 30 days after they were received (PRD-023 FR-006), and a person's at once.
create index ix_event_event_time on raw.event (event_time);
