package de.morfic.taskz;

import de.morfic.taskz.auth.jwt.TokenService;
import de.morfic.taskz.config.WebSecurityConfig;
import de.morfic.taskz.notification.NotificationPreference.Delivery;
import de.morfic.taskz.notification.NotificationPreferenceController;
import de.morfic.taskz.notification.NotificationPreferenceService;
import de.morfic.taskz.notification.NotificationPreferenceService.MailSettings;
import de.morfic.taskz.notification.NotificationPreferenceService.ReminderSettings;
import de.morfic.taskz.user.User.DueReminder;
import de.morfic.taskz.user.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithAnonymousUser;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(NotificationPreferenceController.class)
@Import({WebSecurityConfig.class, TestRsaKeys.class})
class NotificationPreferenceControllerTests {

    static final String ALICE = "alice@example.com";

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    NotificationPreferenceService service;
    @MockitoBean
    UserRepository userRepository;
    @MockitoBean
    TokenService tokenService;

    @Test
    @WithMockUser(username = ALICE)
    void readAndChangeTheMailSetting() throws Exception {
        when(service.mailSettings(ALICE)).thenReturn(new MailSettings(true, ALICE, Delivery.OFF));
        when(service.setMailDelivery(ALICE, "DAILY")).thenReturn(new MailSettings(true, ALICE, Delivery.DAILY));
        mockMvc.perform(get("/account/notifications/mail"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.delivery").value("OFF"));
        mockMvc.perform(put("/account/notifications/mail").contentType(MediaType.APPLICATION_JSON).content("{\"delivery\":\"DAILY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.delivery").value("DAILY"));
    }

    @Test
    @WithMockUser(username = ALICE)
    void readAndChangeTheReminderSettings() throws Exception {
        when(service.reminderSettings(ALICE)).thenReturn(new ReminderSettings(null, DueReminder.DAY_BEFORE));
        when(service.setReminderSettings(ALICE, "Europe/Berlin", "HOUR_BEFORE"))
                .thenReturn(new ReminderSettings("Europe/Berlin", DueReminder.HOUR_BEFORE));
        mockMvc.perform(get("/account/notifications/reminders"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dueReminder").value("DAY_BEFORE"));
        mockMvc.perform(put("/account/notifications/reminders").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"timeZone\":\"Europe/Berlin\",\"dueReminder\":\"HOUR_BEFORE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timeZone").value("Europe/Berlin"))
                .andExpect(jsonPath("$.dueReminder").value("HOUR_BEFORE"));
    }

    @Test
    @WithAnonymousUser
    void unsubscribingNeedsNoLoginTheSettingsDo() throws Exception {
        mockMvc.perform(post("/mail/unsubscribe/abc")).andExpect(status().isNoContent());
        verify(service).unsubscribe("abc");
        mockMvc.perform(get("/account/notifications/mail")).andExpect(status().isForbidden());
        mockMvc.perform(put("/account/notifications/mail").contentType(MediaType.APPLICATION_JSON).content("{\"delivery\":\"OFF\"}"))
                .andExpect(status().isForbidden());
    }
}
