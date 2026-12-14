package com.jtech.integration;

import com.jtech.integration.support.BaseIntegrationTest;
import com.jtech.repository.UserStreakRepository;
import com.jtech.service.StreakService;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("Learning Progress & Rewards — Integration Tests")
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
class LearningProgressRewardIntegrationTest extends BaseIntegrationTest {

    @Autowired private UserStreakRepository learningDays;

    private void recordQualifiedStudyYesterday(long vocabularyId) {
        var yesterday = LocalDate.now(StreakService.LEARNING_ZONE).minusDays(1);
        learningDays.saveCompletedSession(uid, "VOCABULARY", "vocabulary_id", vocabularyId, yesterday.atTime(12, 0));
    }

    private JsonNode complete(String type, long id) throws Exception {
        return send(student, "POST", "/progress/completions", Map.of("contentType", type, "contentId", id));
    }

    @Nested
    @Order(1)
    @DisplayName("1. RECORD PROGRESS")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class RecordProgress {
        @Test
        @Order(1)
        @DisplayName("TC_LPR_PR_001 — Vocabulary completion on consecutive days starts a two-day streak")
        void tc_lpr_pr_001() throws Exception {
            long vocabularyId = word(lesson("VOCABULARY"));
            recordQualifiedStudyYesterday(vocabularyId);

            var result = complete("VOCABULARY", vocabularyId);
            assertTrue(result.required("learningDayAdded").asBoolean());
            assertEquals(2, result.required("currentStreak").asInt());
            assertEquals(2, read(student, "/users/me").required("currentStreak").asInt());
        }

        @Test
        @Order(2)
        @DisplayName("TC_LPR_PR_002 — Repeat completion retains one study session")
        void tc_lpr_pr_002() throws Exception {
            long id = character(lesson("KANJI"));
            complete("KANJI", id);
            assertFalse(complete("KANJI", id).required("learningDayAdded").asBoolean());
            assertEquals(1, sessions());
        }

        @Test
        @Order(3)
        @DisplayName("TC_LPR_PR_003 — Unpublished material earns no progress")
        void tc_lpr_pr_003() throws Exception {
            long id = grammar(lesson("GRAMMAR"));
            db.update("update grammar set status='DRAFT' where id=?", id);
            perform(student, body("POST", "/progress/completions", Map.of("contentType", "GRAMMAR", "contentId", id)))
                .andExpect(status().isNotFound());
            assertEquals(0, sessions());
        }
    }

    @Nested
    @Order(2)
    @DisplayName("2. STREAK MILESTONE")
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class StreakMilestone {
        @Test
        @Order(1)
        @DisplayName("TC_LPR_ST_001 — Two-day streak awards the milestone once across multiple activities")
        void tc_lpr_st_001() throws Exception {
            recordQualifiedStudyYesterday(word(lesson("VOCABULARY")));
            db.update("""
                INSERT INTO streak_milestone(target_days,coin_amount,enabled) VALUES(2,15,TRUE)
                ON DUPLICATE KEY UPDATE coin_amount=15,enabled=TRUE
                """);

            var first = complete("GRAMMAR", grammar(lesson("GRAMMAR")));
            assertTrue(first.required("learningDayAdded").asBoolean());
            assertEquals(2, first.required("currentStreak").asInt());
            assertEquals(15, balance());
            assertEquals(1, transactions());

            var second = complete("KANJI", character(lesson("KANJI")));
            assertFalse(second.required("learningDayAdded").asBoolean());
            assertEquals(15, balance());
            assertEquals(1, transactions());
        }
    }
}
