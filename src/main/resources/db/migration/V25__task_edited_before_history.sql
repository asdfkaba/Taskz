-- Completes V24 for tasks it left alone: since the history began, every real edit is in it, so an
-- edited later than that start and than the task's last edit there came from renumbering too. It
-- goes back to that edit, or to null if the history has none (the task then shows its creation; an
-- edit from before the history can't be told any more). Tasks V24 already fixed are not touched.
-- The minute covers edited being set a moment after the event was written.
UPDATE task t
SET edited = (SELECT max(e.at) FROM task_event e
              WHERE e.task_id = t.id AND e.type IN ('UPDATED', 'MOVED', 'CHECKED', 'UNCHECKED', 'ARCHIVED', 'RESTORED'))
WHERE t.edited > (SELECT min(at) FROM task_event)
  AND t.edited > coalesce((SELECT max(e.at) FROM task_event e
                           WHERE e.task_id = t.id AND e.type IN ('UPDATED', 'MOVED', 'CHECKED', 'UNCHECKED', 'ARCHIVED', 'RESTORED')),
                          '-infinity'::timestamptz) + interval '1 minute';
