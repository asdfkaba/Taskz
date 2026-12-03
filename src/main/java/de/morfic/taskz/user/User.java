package de.morfic.taskz.user;

import de.morfic.taskz.task.Task;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

@Entity
@Table(name="`user`")
@Data
@NoArgsConstructor
public class User {
    @Id
    @GeneratedValue(strategy= GenerationType.IDENTITY)
    private Integer id;
    private String name;
    // Accounts are matched by email at login, so one account per address (see V7).
    @Column(unique = true)
    private String email;
    // Opens /admin. Only set by hand in the database (see V20).
    private boolean admin;
    // null for accounts created before V20.
    @CreationTimestamp
    private Instant createdAt;
    // E.g. "Europe/Berlin": reminders read the wall-clock due dates in it. Set from the browser on the
    // first visit, changeable on the account page; null until then, and then no reminders come.
    @Column(length = 64)
    private String timeZone;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private DueReminder dueReminder = DueReminder.DAY_BEFORE;

    /** How long before a task's due date the user is reminded; null lead: not at all. */
    public enum DueReminder {
        OFF(null), AT_DUE(Duration.ZERO), HOUR_BEFORE(Duration.ofHours(1)), DAY_BEFORE(Duration.ofDays(1));

        public final Duration lead;

        DueReminder(Duration lead) {
            this.lead = lead;
        }
    }

    public User(String name, String email) {
        this.name = name;
        this.email = email;
    }

    @OneToMany(mappedBy = "user")
    @JsonIgnore
    private List<Task> tasks;

}
