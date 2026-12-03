package de.morfic.taskz.notification;

import de.morfic.taskz.board.Board;
import de.morfic.taskz.board.BoardColumn;
import de.morfic.taskz.board.BoardColumnRepository;
import de.morfic.taskz.board.BoardService;
import de.morfic.taskz.task.RuleEngine;
import de.morfic.taskz.task.Task;
import de.morfic.taskz.task.TaskHistoryService;
import de.morfic.taskz.task.TaskNoteService;
import de.morfic.taskz.task.TaskRepository;
import de.morfic.taskz.user.User;
import de.morfic.taskz.user.User.DueReminder;
import de.morfic.taskz.user.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest
@Import({DueReminders.class, NotificationService.class, BoardService.class, RuleEngine.class, TaskHistoryService.class,
        TaskNoteService.class})
class DueRemindersTests {

    static final String ALICE = "alice@example.com";
    static final String BOB = "bob@example.com";
    // 12:00 in Berlin (UTC+1 in December), 06:00 in New York.
    static final Instant NOW = Instant.parse("2026-12-04T11:00:00Z");
    static final LocalDateTime BERLIN_NOW = LocalDateTime.of(2026, 12, 4, 12, 0);

    @Autowired
    DueReminders reminders;
    @Autowired
    BoardService boardService;
    @Autowired
    TaskNoteService noteService;
    @Autowired
    UserRepository userRepository;
    @Autowired
    BoardColumnRepository columnRepository;
    @Autowired
    TaskRepository taskRepository;
    @Autowired
    NotificationRepository notificationRepository;
    @Autowired
    EntityManager em;

    User alice;
    User bob;
    Board board;

    @BeforeEach
    void setUp() {
        alice = userRepository.save(new User("Alice", ALICE));
        alice.setTimeZone("Europe/Berlin");
        bob = userRepository.save(new User("Bob", BOB));
        bob.setTimeZone("Europe/Berlin");
        board = boardService.createDefaultBoard(alice);
        em.createNativeQuery("insert into board_member (board_id, user_id, joined) values (?, ?, now())")
                .setParameter(1, board.getId()).setParameter(2, bob.getId()).executeUpdate();
    }

    private Task addTask(int column, LocalDateTime due) {
        List<BoardColumn> columns = columnRepository.findByBoardOrderByPosition(board);
        Task task = new Task("Pay rent", due, null, null);
        task.setBoardColumn(columns.get(column < 0 ? columns.size() + column : column));
        return taskRepository.save(task);
    }

    private List<String> texts(User user) {
        em.flush();
        return notificationRepository.findTop50ByUserOrderByCreatedDescIdDesc(user).stream().map(Notification::getText).toList();
    }

    @Test
    void remindsEveryoneOnTheBoardOnceADayBefore() {
        addTask(0, BERLIN_NOW.plusHours(23));
        addTask(0, BERLIN_NOW.plusHours(25)); // not yet

        reminders.remind(NOW);
        reminders.remind(NOW.plusSeconds(60));

        assertThat(texts(alice)).containsExactly("Due Dec 5, 11:00");
        assertThat(texts(bob)).containsExactly("Due Dec 5, 11:00");
    }

    @Test
    void eachAsEarlyAsTheyChoseAndInTheirOwnZone() {
        bob.setDueReminder(DueReminder.HOUR_BEFORE);
        alice.setDueReminder(DueReminder.HOUR_BEFORE);
        alice.setTimeZone("America/New_York");
        addTask(0, BERLIN_NOW.plusMinutes(30));

        reminders.remind(NOW);

        assertThat(texts(bob)).hasSize(1);
        // 12:30 in New York is still 6.5 hours away there.
        assertThat(texts(alice)).isEmpty();
    }

    @Test
    void notWhenOffWithoutAZoneDoneOrLongOverdue() {
        alice.setDueReminder(DueReminder.OFF);
        bob.setTimeZone(null);
        addTask(0, BERLIN_NOW.plusHours(1));
        reminders.remind(NOW);
        assertThat(texts(alice)).isEmpty();
        assertThat(texts(bob)).isEmpty();

        alice.setDueReminder(DueReminder.AT_DUE);
        addTask(-1, BERLIN_NOW); // last column: done
        addTask(0, BERLIN_NOW.minus(DueReminders.GRACE).minusMinutes(1));
        reminders.remind(NOW);
        assertThat(texts(alice)).isEmpty();
    }

    @Test
    void aChangedDueDateRemindsAgain() {
        Task task = addTask(0, BERLIN_NOW.plusHours(2));
        reminders.remind(NOW);
        task.setDue_date(BERLIN_NOW.plusHours(3));
        reminders.remind(NOW);

        assertThat(texts(alice)).containsExactly("Due Dec 4, 15:00", "Due Dec 4, 14:00");
    }

    @Test
    void noteRemindersRemindTheirAuthorAtTheirTime() {
        Task task = addTask(0, null);
        noteService.addNote(task.getId(), BOB, "Call the landlord", BERLIN_NOW.plusMinutes(1));
        noteService.addNote(task.getId(), BOB, "Later", BERLIN_NOW.plusHours(1));

        reminders.remind(NOW);
        assertThat(texts(bob)).isEmpty();
        reminders.remind(NOW.plusSeconds(60));
        reminders.remind(NOW.plusSeconds(120));

        assertThat(texts(bob)).containsExactly("Reminder: Call the landlord");
        assertThat(texts(alice)).isEmpty();
    }

    @Test
    void onlyRegionZonesAreAccepted() {
        assertThat(NotificationPreferenceService.isZone("Europe/Berlin")).isTrue();
        assertThat(NotificationPreferenceService.isZone("+02:00")).isFalse();
        assertThat(NotificationPreferenceService.isZone("Mars/Olympus")).isFalse();
        assertThat(NotificationPreferenceService.isZone(null)).isFalse();
    }

    @Test
    void theScheduledRunIsOneTransaction() throws NoSuchMethodException {
        // Tests run inside a transaction anyway; without one, the "already reminded" marks are lost.
        assertThat(DueReminders.class.getMethod("remind").isAnnotationPresent(Transactional.class)).isTrue();
    }
}
