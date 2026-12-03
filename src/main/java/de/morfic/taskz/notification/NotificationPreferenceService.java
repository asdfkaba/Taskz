package de.morfic.taskz.notification;

import de.morfic.taskz.notification.NotificationPreference.Delivery;
import de.morfic.taskz.user.User;
import de.morfic.taskz.user.User.DueReminder;
import de.morfic.taskz.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.ZoneId;

/** The user's choices for channels besides the bell (for now mail) and for reminders. */
@Service
public class NotificationPreferenceService {

    private final NotificationPreferenceRepository repository;
    private final UserRepository userRepository;
    private final NotificationMail mail;

    NotificationPreferenceService(NotificationPreferenceRepository repository, UserRepository userRepository,
                                  NotificationMail mail) {
        this.repository = repository;
        this.userRepository = userRepository;
        this.mail = mail;
    }

    /** available: mail is set up on this server; address: where mails go (the login's address). */
    public record MailSettings(boolean available, String address, Delivery delivery) {
    }

    @Transactional(readOnly = true)
    public MailSettings mailSettings(String email) {
        User user = findUser(email);
        Delivery delivery = repository.findByUserIdAndChannel(user.getId(), NotificationPreference.MAIL)
                .map(NotificationPreference::getDelivery).orElse(Delivery.OFF);
        return new MailSettings(mail.available(), user.getEmail(), delivery);
    }

    @Transactional
    public MailSettings setMailDelivery(String email, String delivery) {
        Delivery chosen;
        try {
            chosen = Delivery.valueOf(String.valueOf(delivery));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "delivery must be one of OFF, IMMEDIATE, DAILY, WEEKLY");
        }
        User user = findUser(email);
        if (chosen != Delivery.OFF && !mail.available()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Mail is not set up on this server");
        }
        NotificationPreference preference = repository.findByUserIdAndChannel(user.getId(), NotificationPreference.MAIL)
                .orElseGet(() -> repository.save(new NotificationPreference(user, NotificationPreference.MAIL)));
        preference.setDelivery(chosen);
        return new MailSettings(mail.available(), user.getEmail(), chosen);
    }

    /** timeZone: null until the browser told it (see {@link #adoptTimeZone}). */
    public record ReminderSettings(String timeZone, DueReminder dueReminder) {
    }

    @Transactional(readOnly = true)
    public ReminderSettings reminderSettings(String email) {
        User user = findUser(email);
        return new ReminderSettings(user.getTimeZone(), user.getDueReminder());
    }

    @Transactional
    public ReminderSettings setReminderSettings(String email, String timeZone, String dueReminder) {
        if (!isZone(timeZone)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "timeZone must be a time zone like Europe/Berlin");
        }
        DueReminder chosen;
        try {
            chosen = DueReminder.valueOf(String.valueOf(dueReminder));
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "dueReminder must be one of OFF, AT_DUE, HOUR_BEFORE, DAY_BEFORE");
        }
        User user = findUser(email);
        user.setTimeZone(timeZone);
        user.setDueReminder(chosen);
        return new ReminderSettings(timeZone, chosen);
    }

    /** The browser's zone becomes the user's, if they have none yet. Unknown zones are ignored. */
    @Transactional
    public void adoptTimeZone(String email, String timeZone) {
        if (isZone(timeZone)) {
            userRepository.findByEmail(email).filter(u -> u.getTimeZone() == null).ifPresent(u -> u.setTimeZone(timeZone));
        }
    }

    // Region names only: ZoneId.of would also take offsets like "+02:00", which miss daylight saving time.
    static boolean isZone(String zone) {
        return zone != null && ZoneId.getAvailableZoneIds().contains(zone);
    }

    /** From the link in a mail, without a login. Unknown tokens are "not found". */
    @Transactional
    public void unsubscribe(String token) {
        repository.findByUnsubscribeToken(token)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown link"))
                .setDelivery(Delivery.OFF);
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }
}
