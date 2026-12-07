package de.morfic.taskz.task;

import de.morfic.taskz.board.Board;
import de.morfic.taskz.board.BoardColumn;
import de.morfic.taskz.board.BoardLabel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface TaskRepository extends JpaRepository<Task, Integer> {

    // Archived tasks are left out unless a query says otherwise: they are not on the board.

    @Query("select t from Task t where t.boardColumn = :column and t.archivedAt is null order by t.position, t.id")
    List<Task> findByBoardColumnOrderByPosition(BoardColumn column);

    @Query("select count(t) from Task t where t.boardColumn = :column and t.archivedAt is null")
    int countByBoardColumn(BoardColumn column);

    List<Task> findByBoardColumnAndArchivedAtIsNotNull(BoardColumn column);

    // Tasks that entered the column after the first and not after the second time, in the column's order.
    @Query("""
            select t from Task t where t.boardColumn = :column and t.archivedAt is null
              and t.columnEntered > :after and t.columnEntered <= :until
            order by t.position, t.id""")
    List<Task> findEnteredBetween(BoardColumn column, Instant after, Instant until);

    // With the archived ones, for deleting the board.
    List<Task> findByBoardColumnBoard(Board board);

    long countByBoardColumnBoardAndArchivedAtIsNotNull(Board board);

    // The board's archive, last archived first.
    @Query("select t from Task t where t.boardColumn.board = :board and t.archivedAt is not null order by t.archivedAt desc, t.id desc")
    List<Task> findArchived(Board board);

    // With the archived ones: a deleted label goes off them too.
    List<Task> findByLabelsContaining(BoardLabel label);

    @Query("""
            select t from Task t where t.boardColumn.board = :board and t.archivedAt is null
            order by t.boardColumn.position, t.position, t.id""")
    List<Task> findByBoardInOrder(Board board);

    // Tasks with a due date, soonest first. The last column of a board counts as done, unless it is the only one.
    @Query("""
            select t from Task t join fetch t.boardColumn c join fetch c.board b
            where b in :boards and t.due_date is not null and t.archivedAt is null
              and (c.position < (select max(c2.position) from BoardColumn c2 where c2.board = b)
                   or (select count(c3) from BoardColumn c3 where c3.board = b) = 1)
            order by t.due_date, t.id""")
    List<Task> findDue(Collection<Board> boards);

    // Like findDue, on all boards, with a due date in the range; for the reminders.
    @Query("""
            select t from Task t join fetch t.boardColumn c join fetch c.board b join fetch b.user
            where t.due_date between :from and :to and t.archivedAt is null
              and (c.position < (select max(c2.position) from BoardColumn c2 where c2.board = b)
                   or (select count(c3) from BoardColumn c3 where c3.board = b) = 1)""")
    List<Task> findDueBetween(LocalDateTime from, LocalDateTime to);
}
