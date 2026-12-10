package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Feedback Management — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class FeedbackManagementIntegrationTest extends BaseIntegrationTest {

    private long submit() throws Exception {
        return upload(student, "/feedback", "feedback", Map.of("feedbackType", "TECHNICAL",
            "category", "SYSTEM", "title", key, "content", "Cannot open lesson")).required("id").asLong();
    }

    private Map<String, Object> resolution(long version) {
        return Map.of("status", "RESOLVED", "resolutionNote", "Fixed", "expectedVersion", version);
    }

    @Nested
    @Order(1)
    @DisplayName("1. SUBMIT FEEDBACK")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class SubmitFeedback {
        @Test
        @Order(1)
        @DisplayName("TC_FBM_SF_001 — Technical feedback reaches admin queue")
        void tc_fbm_sf_001() throws Exception {
            long id = submit();
            assertEquals(key, read(admin, "/admin/feedback/" + id).required("title").asText());
        }

        @Test
        @Order(2)
        @DisplayName("TC_FBM_SF_002 — Content feedback reaches moderator")
        void tc_fbm_sf_002() throws Exception {
            var ticket = upload(student, "/feedback", "feedback", Map.of("feedbackType", "CONTENT", "category", "LESSON",
                "lessonId", lesson("GRAMMAR"), "title", key, "content", "Please review this lesson"));
            assertEquals(key, read(moderator, "/moderator/feedback/" + ticket.required("id")).required("title").asText());
        }

        @Test
        @Order(3)
        @DisplayName("TC_FBM_SF_003 — Feedback is private to its owner")
        void tc_fbm_sf_003() throws Exception {
            perform(other, get("/feedback/" + submit())).andExpect(status().isNotFound());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. RESOLVE FEEDBACK")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class ResolveFeedback {
        @Test
        @Order(1)
        @DisplayName("TC_FBM_RF_001 — Resolution updates history and notifies the owner")
        void tc_fbm_rf_001() throws Exception {
            long id = submit();
            String path = "/admin/feedback/" + id;
            send(admin, "PATCH", path, resolution(read(admin, path).required("version").asLong()));
            assertEquals("RESOLVED", read(student, "/feedback/" + id).required("status").asText());
            assertEquals(1, number("select count(*) from feedback_handling_history where feedback_id=?", id));
            var notice = read(student, "/feedback/notifications").get(0);
            ok(student, patch("/feedback/notifications/" + notice.required("id") + "/read"));
            assertEquals(1, number("select count(*) from notification where user_id=? and is_read=true", uid));
        }

        @Test
        @Order(2)
        @DisplayName("TC_FBM_RF_002 — Stale version cannot create a second resolution")
        void tc_fbm_rf_002() throws Exception {
            String path = "/admin/feedback/" + submit();
            var request = resolution(read(admin, path).required("version").asLong());
            send(admin, "PATCH", path, request);
            perform(admin, body("PATCH", path, request)).andExpect(status().isConflict());
            assertEquals(1, read(student, "/feedback/notifications").size());
        }
    }
}
