package de.morfic.taskz.notification;

import de.morfic.taskz.notification.NotificationPreferenceService.MailSettings;
import de.morfic.taskz.notification.NotificationPreferenceService.ReminderSettings;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

@RestController
public class NotificationPreferenceController {

    public record DeliveryRequest(String delivery) {
    }

    public record ReminderRequest(String timeZone, String dueReminder) {
    }

    private final NotificationPreferenceService service;

    public NotificationPreferenceController(NotificationPreferenceService service) {
        this.service = service;
    }

    @GetMapping("/account/notifications/mail")
    public MailSettings mailSettings() {
        return service.mailSettings(currentUserEmail());
    }

    @PutMapping("/account/notifications/mail")
    public MailSettings setMailDelivery(@RequestBody DeliveryRequest request) {
        return service.setMailDelivery(currentUserEmail(), request.delivery());
    }

    @GetMapping("/account/notifications/reminders")
    public ReminderSettings reminderSettings() {
        return service.reminderSettings(currentUserEmail());
    }

    @PutMapping("/account/notifications/reminders")
    public ReminderSettings setReminderSettings(@RequestBody ReminderRequest request) {
        return service.setReminderSettings(currentUserEmail(), request.timeZone(), request.dueReminder());
    }

    // Without a login: the link in every mail (see WebSecurityConfig). POST, so mail scanners that
    // open links don't unsubscribe anyone; the page behind the link asks first.
    @PostMapping("/mail/unsubscribe/{token}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsubscribe(@PathVariable("token") String token) {
        service.unsubscribe(token);
    }

    private static String currentUserEmail() {
        return SecurityContextHolder.getContext().getAuthentication().getName();
    }
}
