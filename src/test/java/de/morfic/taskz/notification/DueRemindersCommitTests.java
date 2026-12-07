package de.morfic.taskz.notification;

import de.morfic.taskz.board.Board;
import de.morfic.taskz.board.BoardColumnRepository;
import de.morfic.taskz.board.BoardRepository;
import de.morfic.taskz.board.BoardService;
import de.morfic.taskz.task.RuleEngine;
import de.morfic.taskz.task.Task;
import de.morfic.taskz.task.TaskHistoryService;
import de.morfic.taskz.task.TaskNoteService;
import de.morfic.taskz.task.TaskRepository;
import de.morfic.taskz.user.User;
import de.morfic.taskz.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

// Like the scheduler: no test transaction around the job, so only what the job itself commits counts.
@DataJpaTest
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({DueReminders.class, NotificationService.class, BoardService.class, RuleEngine.class, TaskHistoryService.class,
        TaskNoteService.class})
class DueRemindersCommitTests {

    @Autowired
    DueReminders reminders;
    @Autowired
    BoardService boardService;
    @Autowired
    UserRepository userRepository;
    @Autowired
    BoardColumnRepository columnRepository;
    @Autowired
    TaskRepository taskRepository;
    @Autowired
    NotificationRepository notificationRepository;
    @Autowired
    PlatformTransactionManager transactions;

    @Test
    void aMovedDueDateRemindsOnceOutsideATestTransaction() {
        TransactionTemplate tx = new TransactionTemplate(transactions);
        LocalDateTime berlinNow = LocalDateTime.now(ZoneId.of("Europe/Berlin")).truncatedTo(ChronoUnit.MINUTES);
        Integer[] ids = tx.execute(s -> {
            User user = new User("Carol", "carol-commit@example.com");
            user.setTimeZone("Europe/Berlin");
            user = userRepository.save(user);
            Board board = boardService.createDefaultBoard(user);
            Task task = new Task("Commit test", berlinNow.plusHours(2), null, null);
            task.setBoardColumn(columnRepository.findByBoardOrderByPosition(board).get(0));
            return new Integer[]{user.getId(), taskRepository.save(task).getId()};
        });

        reminders.remind();
        tx.executeWithoutResult(s -> taskRepository.findById(ids[1]).orElseThrow().setDue_date(berlinNow.plusHours(3)));
        reminders.remind();
        reminders.remind();
        reminders.remind();

        long count = tx.execute(s -> (long) notificationRepository.findTop50ByUserOrderByCreatedDescIdDesc(
                userRepository.findById(ids[0]).orElseThrow()).size());
        // Nothing rolls back here; the user is the only one with this address, so the rows stay out of other tests' way.
        assertThat(count).isEqualTo(2);
    }
}
