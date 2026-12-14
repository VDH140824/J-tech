package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("System Administration — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class SystemAdministrationIntegrationTest extends BaseIntegrationTest {


    @Nested
    @Order(1)
    @DisplayName("1. PUBLISH ANNOUNCEMENT")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class PublishAnnouncement {
        @Test
        @Order(1)
        @DisplayName("TC_SYS_AN_001 — Students see the published announcement")
        void tc_sys_an_001() throws Exception {
            settings(true, true);
            assertEquals(key, read(student, "/system/announcement").required("title").asText());
        }

        @Test
        @Order(2)
        @DisplayName("TC_SYS_AN_002 — Disabled announcement hides saved text")
        void tc_sys_an_002() throws Exception {
            settings(false, true);
            assertEquals(key, read(admin, "/admin/settings").at("/settings/announcementTitle").asText());
            assertEquals("", read(student, "/system/announcement").required("title").asText());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. DASHBOARD AND LOGS")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class DashboardAndLogs {
        @Test
        @Order(3)
        @DisplayName("TC_SYS_LOG_002 — Moderator activity appears in admin audit list and detail")
        void tc_sys_log_002() throws Exception {
            var card = upload(moderator, "/lessons/" + lesson("KANJI") + "/kanji", "request",
                Map.of("characterText", "木", "meaningVi", "Cây", "status", "DRAFT"));
            long id = number("select id from audit_log where entity_id=? and action='KANJI_CREATE'",
                card.required("id").asLong());
            var entries = read(admin, "/admin/system-logs?search=" + moderator).required("content");
            assertTrue(entries.findValues("id").stream().anyMatch(v -> v.asLong() == id));
            assertEquals("KANJI_CREATE", read(admin, "/admin/system-logs/" + id).required("action").asText());
        }

        @Test
        @Order(1)
        @DisplayName("TC_SYS_DB_001 — Administrator can load dashboard statistics")
        void tc_sys_db_001() throws Exception {
            assertFalse(read(admin, "/admin/stats/dashboard").isEmpty());
        }

        @Test
        @Order(2)
        @DisplayName("TC_SYS_LOG_001 — Students cannot access administrative logs")
        void tc_sys_log_001() throws Exception {
            perform(student, get("/admin/system-logs")).andExpect(status().isForbidden());
        }
    }
}
