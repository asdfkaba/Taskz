package de.morfic.taskz.migration;

import de.morfic.taskz.task.RuleEngine;
import de.morfic.taskz.notification.NotificationService;
import de.morfic.taskz.auth.jwt.TokenService;
import de.morfic.taskz.board.Board;
import de.morfic.taskz.board.BoardService;
import de.morfic.taskz.board.RulePayload;
import de.morfic.taskz.task.TaskHistoryService;
import de.morfic.taskz.user.User;
import de.morfic.taskz.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * An empty database (local, CI): Flyway runs all migrations, and Hibernate's validation
 * accepts the result. Fails if an entity changes without a matching migration.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({BoardService.class, RuleEngine.class, NotificationService.class, TaskHistoryService.class})
@Testcontainers(disabledWithoutDocker = true)
class FreshDatabaseMigrationTests {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        PostgresTestDatabase.register("fresh", registry);
    }

    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    UserRepository userRepository;
    @Autowired
    BoardService boardService;

    @Test
    void allMigrationsRunFromScratch() {
        List<String> applied = jdbc.queryForList(
                "select version from flyway_schema_history where success order by installed_rank", String.class);
        assertThat(applied).startsWith("1", "2", "3");
        assertThat(jdbc.queryForObject(
                "select count(*) from flyway_schema_history where type = 'BASELINE'", Integer.class)).isZero();
    }

    @Test
    void entitiesCanBeStored() {
        Board board = boardService.createDefaultBoard(userRepository.save(new User("Alice", "alice@example.com")));
        assertThat(board.getId()).isNotNull();
        assertThat(boardService.getBoard(board.getId(), "alice@example.com").columns()).hasSize(3);
    }

    // V12 turns SET_DUE_IN rules into note reminders; its UPDATE is run again on such a rule.
    @Test
    void oldDueDateRulesBecomeNoteReminders() throws Exception {
        Board board = boardService.createDefaultBoard(userRepository.save(new User("Alice", "alice@example.com")));
        Integer column = jdbc.queryForObject("select min(id) from board_column where board_id = ?", Integer.class, board.getId());
        jdbc.update("insert into board_rule (column_id, trigger, action, payload, enabled) values (?, 'ENTERED_COLUMN', 'SET_DUE_IN', '{\"days\":14}', true)", column);

        String migration = new String(new ClassPathResource("db/migration/V12__note_reminders.sql").getInputStream().readAllBytes());
        jdbc.update(migration.substring(migration.indexOf("UPDATE board_rule")));

        Map<String, Object> rule = jdbc.queryForMap("select action, payload from board_rule where column_id = ?", column);
        assertThat(rule.get("action")).isEqualTo("ADD_NOTE_REMINDER");
        RulePayload payload = RulePayload.parse((String) rule.get("payload"));
        assertThat(payload.text()).isEqualTo("Follow up");
        assertThat(payload.days()).isEqualTo(14);
    }

    // V3 and V6 delete notes and attachments in the database when their task is deleted; checked on
    // PostgreSQL itself.
    @Test
    void deletingATaskDeletesItsNotesAndAttachmentsInTheDatabase() {
        Board board = boardService.createDefaultBoard(userRepository.save(new User("Bob", "bob@example.com")));
        Integer column = jdbc.queryForObject("select min(id) from board_column where board_id = ?", Integer.class, board.getId());
        Integer task = jdbc.queryForObject(
                "insert into task (title, position, board_column_id) values ('T', 0, ?) returning id", Integer.class, column);
        jdbc.update("insert into task_note (task_id, text, created) values (?, 'note', now())", task);
        jdbc.update("insert into task_attachment (task_id, file_name, content_type, size, storage_key, created) "
                + "values (?, 'cv.pdf', 'application/pdf', 3, gen_random_uuid()::text, now())", task);

        jdbc.update("delete from task where id = ?", task);

        assertThat(jdbc.queryForObject("select count(*) from task_note", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from task_attachment", Integer.class)).isZero();
    }

    // V13: a notification outlives its task (pointing at the board), not its board or user.
    @Test
    void notificationsFollowTheirBoardAndUserButNotTheTask() {
        User bob = userRepository.save(new User("Bob", "bob@example.com"));
        Board board = boardService.createDefaultBoard(bob);
        Integer column = jdbc.queryForObject("select min(id) from board_column where board_id = ?", Integer.class, board.getId());
        Integer task = jdbc.queryForObject(
                "insert into task (title, position, board_column_id) values ('T', 0, ?) returning id", Integer.class, column);
        String insert = "insert into notification (user_id, board_id, task_id, text, created) values (?, ?, ?, 'Hi', now())";
        jdbc.update(insert, bob.getId(), board.getId(), task);
        jdbc.update(insert, bob.getId(), null, null);

        jdbc.update("delete from task where id = ?", task);
        assertThat(jdbc.queryForList("select board_id, task_id from notification where board_id is not null"))
                .singleElement().satisfies(row -> assertThat(row.get("task_id")).isNull());

        // Columns first, as BoardService.deleteBoard does; they have no cascade.
        jdbc.update("delete from board_column where board_id = ?", board.getId());
        jdbc.update("delete from board where id = ?", board.getId());
        assertThat(jdbc.queryForObject("select count(*) from notification", Integer.class)).isEqualTo(1);
        jdbc.update("delete from \"user\" where id = ?", bob.getId());
        assertThat(jdbc.queryForObject("select count(*) from notification", Integer.class)).isZero();
    }

    // V16 turns read/write tokens into the scopes they covered; run on a database stopped at V15.
    @Test
    void oldApiTokensKeepWhatTheyCouldDo() {
        PostgresTestDatabase.execute(PostgresTestDatabase.urlOf("fresh"), "CREATE DATABASE tokens_v15");
        String url = PostgresTestDatabase.urlOf("tokens_v15");
        PostgresTestDatabase.flyway(url, "15").migrate();
        JdbcTemplate old = PostgresTestDatabase.jdbc(url);
        old.update("insert into \"user\" (id, name, email) values (1, 'A', 'a@example.com')");
        old.update("insert into board (id, name, user_id, slug) values (1, 'B', 1, 'b')");
        String insert = "insert into api_token (user_id, board_id, name, token_hash, can_read, can_write, created) values (1, 1, ?, ?, ?, ?, now())";
        old.update(insert, "read", "h1", true, false);
        old.update(insert, "write", "h2", false, true);
        old.update(insert, "both", "h3", true, true);

        PostgresTestDatabase.flyway(url, null).migrate();

        assertThat(old.queryForMap("select scopes from api_token where name = 'read'").get("scopes")).isEqualTo("tasks:read");
        assertThat(old.queryForMap("select scopes from api_token where name = 'write'").get("scopes"))
                .isEqualTo("tasks:create,tasks:update,tasks:move,checklist:check");
        assertThat(old.queryForMap("select scopes from api_token where name = 'both'").get("scopes"))
                .isEqualTo("tasks:read,tasks:create,tasks:update,tasks:move,checklist:check");
        assertThat(old.queryForObject("select count(*) from api_token where expires_at is null and last_used_at is null", Integer.class))
                .isEqualTo(3);
    }

    // V24 and V25 take back edited times that came from renumbering a column; run on a database stopped at V23.
    @Test
    void editedGoesBackToTheLastEditInTheHistory() {
        PostgresTestDatabase.execute(PostgresTestDatabase.urlOf("fresh"), "CREATE DATABASE edited_v23");
        String url = PostgresTestDatabase.urlOf("edited_v23");
        PostgresTestDatabase.flyway(url, "23").migrate();
        JdbcTemplate old = PostgresTestDatabase.jdbc(url);
        old.update("insert into \"user\" (id, name, email) values (1, 'A', 'a@example.com')");
        old.update("insert into board (id, name, user_id, slug) values (1, 'B', 1, 'b')");
        old.update("insert into board_column (id, board_id, name, position) values (1, 1, 'C', 0)");
        String task = "insert into task (id, title, position, board_column_id, edited) values (?, ?, ?, 1, ?::timestamptz)";
        old.update(task, 1, "bumped", 0, "2026-12-07T22:30:00Z");
        old.update(task, 2, "never edited", 1, "2026-12-07T22:30:00Z");
        old.update(task, 3, "really edited", 2, "2026-12-01T10:00:20Z");
        old.update(task, 4, "older than history, bumped", 3, "2026-12-07T22:30:00Z");
        old.update(task, 5, "no edited", 4, null);
        old.update(task, 6, "edited before the history", 5, "2026-10-15T09:00:00Z");
        String event = "insert into task_event (task_id, board_id, type, at, changes) values (?, 1, ?, ?::timestamptz, '{}')";
        old.update(event, 1, "CREATED", "2026-11-01T09:00:00Z");
        old.update(event, 1, "UPDATED", "2026-11-02T09:00:00Z");
        old.update(event, 1, "ATTACHED", "2026-11-03T09:00:00Z");
        old.update(event, 2, "CREATED", "2026-11-01T09:00:00Z");
        old.update(event, 3, "CREATED", "2026-11-01T09:00:00Z");
        old.update(event, 3, "CHECKED", "2026-12-01T10:00:00Z");
        old.update(event, 5, "CREATED", "2026-11-01T09:00:00Z");

        PostgresTestDatabase.flyway(url, null).migrate();

        assertThat(old.queryForList("select id, to_char(edited at time zone 'UTC', 'YYYY-MM-DD HH24:MI:SS') as edited from task order by id"))
                .extracting(row -> row.get("edited"))
                .containsExactly("2026-11-02 09:00:00", null, "2026-12-01 10:00:20", null, null, "2026-10-15 09:00:00");
    }

    // V7: one account per email, as logins find accounts by it. Several without an email stay possible.
    @Test
    void emailsAreUnique() {
        jdbc.update("insert into \"user\" (name, email) values ('C', null)");
        jdbc.update("insert into \"user\" (name, email) values ('D', null)");
        jdbc.update("insert into \"user\" (name, email) values ('A', 'same@example.com')");
        // Last: the failed insert aborts the test's transaction.
        assertThatThrownBy(() -> jdbc.update("insert into \"user\" (name, email) values ('B', 'same@example.com')"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    // V8 hashes stored refresh tokens in SQL; that must match TokenService.hash, or logins break.
    @Test
    void refreshTokensAreHashedLikeTheApp() {
        String sql = jdbc.queryForObject("select encode(sha256(convert_to(?, 'UTF8')), 'hex')", String.class, "a-token");
        assertThat(sql).isEqualTo(TokenService.hash("a-token"));
    }
}
