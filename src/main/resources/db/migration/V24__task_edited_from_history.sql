-- Renumbering a column used to set edited on every task in it (see Task.onUpdate). Where edited
-- is later than the task's last edit in its history, it goes back to that edit; to null if the
-- history has no edit after the creation. Tasks without history (older than it) stay as they are.
-- The minute covers edited being set a moment after the event was written.
UPDATE task t
SET edited = h.last_edit
FROM (SELECT task_id,
             max(at) FILTER (WHERE type IN ('UPDATED', 'MOVED', 'CHECKED', 'UNCHECKED', 'ARCHIVED', 'RESTORED')) AS last_edit,
             bool_or(type = 'CREATED') AS created
      FROM task_event
      GROUP BY task_id) h
WHERE h.task_id = t.id
  AND t.edited IS NOT NULL
  AND (h.last_edit IS NULL AND h.created OR t.edited > h.last_edit + interval '1 minute');
