package de.morfic.taskz.notification;

import de.morfic.taskz.task.Task;
import de.morfic.taskz.user.User;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;

/** That a user was reminded of a task, and for which due date (table due_reminder_sent, see V23). */
@Entity
@Table(name = "due_reminder_sent",
        uniqueConstraints = @UniqueConstraint(name = "due_reminder_sent_unique", columnNames = {"user_id", "task_id"}),
        indexes = @Index(name = "due_reminder_sent_task_id", columnList = "task_id"))
@Getter
@NoArgsConstructor
class DueReminderSent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Task task;

    @Column(name = "due_date", nullable = false)
    private LocalDateTime dueDate;

    DueReminderSent(User user, Task task, LocalDateTime dueDate) {
        this.user = user;
        this.task = task;
        this.dueDate = dueDate;
    }

    void sentFor(LocalDateTime dueDate) {
        this.dueDate = dueDate;
    }
}
