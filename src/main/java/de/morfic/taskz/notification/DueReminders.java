package de.morfic.taskz.notification;

import de.morfic.taskz.board.Board;
import de.morfic.taskz.board.BoardMemberRepository;
import de.morfic.taskz.task.Task;
import de.morfic.taskz.task.TaskNote;
import de.morfic.taskz.task.TaskNoteRepository;
import de.morfic.taskz.task.TaskRepository;
import de.morfic.taskz.user.User;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Notifies (bell, and mail as each user chose) when a task is due soon and when a note reminder is
 * reached. Due dates and reminders are wall-clock times, read in each recipient's time zone. Tasks
 * remind everyone who can open the board, as early as each one chose; a note reminds its author.
 * Done (last column) and archived tasks don't remind.
 */
@Component
class DueReminders {

    // Reminders that were missed (server down, or set in the past) still come this long after their time.
    static final Duration GRACE = Duration.ofHours(1);
    // Wide enough for every zone (UTC-12 to UTC+14), the longest lead and the grace.
    private static final Duration SEARCH = Duration.ofDays(2);
    private static final DateTimeFormatter DUE = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.ENGLISH);

    private final TaskRepository tasks;
    private final TaskNoteRepository notes;
    private final BoardMemberRepository members;
    private final DueReminderSentRepository sent;
    private final NotificationService notifications;

    DueReminders(TaskRepository tasks, TaskNoteRepository notes, BoardMemberRepository members,
                 DueReminderSentRepository sent, NotificationService notifications) {
        this.tasks = tasks;
        this.notes = notes;
        this.members = members;
        this.sent = sent;
        this.notifications = notifications;
    }

    // Transactional here, where the scheduler calls in through the proxy: on remind(now), called from
    // inside, it had no effect, and what was reminded wasn't saved, so reminders came every minute.
    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    @Transactional
    public void remind() {
        remind(Instant.now());
    }

    // The time is passed in for tests.
    void remind(Instant now) {
        LocalDateTime utc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        LocalDateTime from = utc.minus(SEARCH);
        LocalDateTime to = utc.plus(SEARCH);
        remindOfTasks(tasks.findDueBetween(from, to), now);
        for (TaskNote note : notes.findRemindersBetween(from, to)) {
            if (!note.getRemindAt().equals(note.getRemindedFor()) && isTime(note.getUser(), note.getRemindAt(), Duration.ZERO, now)) {
                note.setRemindedFor(note.getRemindAt());
                notifications.notify(List.of(note.getUser()), "Reminder: " + note.getText(), null, note.getTask());
            }
        }
    }

    private void remindOfTasks(List<Task> due, Instant now) {
        if (due.isEmpty()) {
            return;
        }
        Map<String, DueReminderSent> done = sent.findByTaskIn(due).stream()
                .collect(Collectors.toMap(s -> key(s.getUser(), s.getTask()), Function.identity()));
        for (Task task : due) {
            List<User> recipients = new ArrayList<>();
            for (User user : peopleOn(task.getBoardColumn().getBoard())) {
                DueReminderSent before = done.get(key(user, task));
                if ((before == null || !before.getDueDate().equals(task.getDue_date()))
                        && user.getDueReminder().lead != null && isTime(user, task.getDue_date(), user.getDueReminder().lead, now)) {
                    if (before == null) {
                        sent.save(new DueReminderSent(user, task, task.getDue_date()));
                    } else {
                        before.sentFor(task.getDue_date());
                    }
                    recipients.add(user);
                }
            }
            if (!recipients.isEmpty()) {
                notifications.notify(recipients, "Due " + DUE.format(task.getDue_date()), null, task);
            }
        }
    }

    // From lead before the wall-clock time in the user's zone until GRACE after it. No zone, no reminder.
    static boolean isTime(User user, LocalDateTime at, Duration lead, Instant now) {
        if (user.getTimeZone() == null) {
            return false;
        }
        Instant when = at.atZone(ZoneId.of(user.getTimeZone())).toInstant();
        return !now.isBefore(when.minus(lead)) && !now.isAfter(when.plus(GRACE));
    }

    private List<User> peopleOn(Board board) {
        List<User> people = new ArrayList<>();
        people.add(board.getUser());
        members.findByBoardOrderByJoinedAscIdAsc(board).forEach(m -> people.add(m.getUser()));
        return people;
    }

    private static String key(User user, Task task) {
        return user.getId() + ":" + task.getId();
    }
}
