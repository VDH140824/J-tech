package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import org.springframework.mail.SimpleMailMessage;
import static org.mockito.Mockito.*;

@DisplayName("Notification & Reminder — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class NotificationReminderIntegrationTest extends BaseIntegrationTest {

    @org.springframework.beans.factory.annotation.Autowired
    private com.jtech.service.DailyLearningReminderJob job;

    @BeforeEach
    void subscribe() {
        db.update("update user_account set reminder_enabled=true,reminder_time='00:00:00' where id=?", uid);
    }

    private long notices() {
        return number("select count(*) from notification where user_id=? and type='LEARNING_REMINDER'", uid);
    }

    @Nested
    @Order(1)
    @DisplayName("1. SEND REMINDER")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class SendReminder {
        @Test
        @Order(1)
        @DisplayName("TC_NRM_SR_001 — Two scheduler ticks send one reminder per student")
        void tc_nrm_sr_001() throws Exception {
            settings(false, true);
            job.sendReminders();
            job.sendReminders();
            assertEquals(1, notices());
            verify(mail).send(argThat((SimpleMailMessage m) -> Arrays.asList(m.getTo()).contains(student)));
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. REMINDER ELIGIBILITY")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class ReminderEligibility {
        @Test
        @Order(1)
        @DisplayName("TC_NRM_RE_001 — Global switch suppresses notifications")
        void tc_nrm_re_001() throws Exception {
            settings(false, false);
            job.sendReminders();
            assertEquals(0, notices());
            verifyNoInteractions(mail);
        }

        @Test
        @Order(2)
        @DisplayName("TC_NRM_RE_002 — Completed learning suppresses reminder")
        void tc_nrm_re_002() throws Exception {
            settings(false, true);
            send(student, "POST", "/progress/completions", Map.of("contentType", "KANJI", "contentId", character(lesson("KANJI"))));
            assertEquals(1, sessions());
            job.sendReminders();
            assertEquals(0, notices());
        }
    }
}
