package de.morfic.taskz.notification;

import de.morfic.taskz.task.Task;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

interface DueReminderSentRepository extends JpaRepository<DueReminderSent, Integer> {

    List<DueReminderSent> findByTaskIn(Collection<Task> tasks);
}
